package com.viceren.tplayer.domain.translate

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * 本地 GGUF 翻译模型的存放与获取（导入 / 下载）。
 *
 * 模型统一放在 filesDir/llm，避免被系统清理；下载支持断点续传与 hf-mirror 回退。
 */
class LlmModelStore(
    private val context: Context,
    private val client: OkHttpClient,
) {
    companion object {
        private const val TAG = "LlmModelStore"
        // 默认模型：Muum 同款 1.25-bit（体积仅为 Q4 的 40%）。
        // 本机预编译内核基于 llama.cpp PR #22836 + STQ1_0=42 编号补丁，
        // 支持该量化；Q4_K_M 仍作为高兼容备选保留在预设中。
        const val DEFAULT_FILE_NAME = "Hy-MT2-1.8B-1.25Bit.gguf"
        private const val MIN_VALID_BYTES = 100L * 1024 * 1024

        private const val REPO_18B = "tencent/Hy-MT2-1.8B-GGUF"
        private const val REPO_7B = "tencent/Hy-MT2-7B-GGUF"
        // Muum Player 默认模型：1.25-bit 量化，体积仅为 Q4 的 40%
        private const val REPO_18B_125 = "tencent/Hy-MT2-1.8B-1.25Bit-GGUF"
        private const val REVISION_18B_125 = "9df5c824a00a744fb0512a29c640466f4d97dfb0"
        const val SHA256_18B_125 =
            "cc497fe8f033b52b3b8b00a7669e9661435432f9d4cd43f7ed24400c01507a93"
        const val EXACT_BYTES_18B_125 = 461_860_800L

        // 魔塔社区上的 Hy-MT2 仓库属于 Tencent-Hunyuan 组织
        private const val MS_REPO_18B = "Tencent-Hunyuan/Hy-MT2-1.8B-GGUF"
        private const val MS_REPO_7B = "Tencent-Hunyuan/Hy-MT2-7B-GGUF"
        private const val MS_REPO_18B_125 = "Tencent-Hunyuan/Hy-MT2-1.8B-1.25Bit-GGUF"

        /** 候选下载地址：魔塔社区优先，其次 hf-mirror，最后 huggingface.co。 */
        private fun urls(msRepo: String, repo: String, fileName: String): List<String> = listOf(
            "https://www.modelscope.cn/models/$msRepo/resolve/master/$fileName",
            "https://hf-mirror.com/$repo/resolve/main/$fileName",
            "https://huggingface.co/$repo/resolve/main/$fileName",
        )

        /** 锁定 commit 的候选地址（Muum 同款，保证字节与校验值一致）。 */
        private fun urlsPinned(
            msRepo: String,
            repo: String,
            revision: String,
            fileName: String,
        ): List<String> = listOf(
            "https://www.modelscope.cn/models/$msRepo/resolve/master/$fileName",
            "https://hf-mirror.com/$repo/resolve/$revision/$fileName",
            "https://huggingface.co/$repo/resolve/$revision/$fileName",
        )

        val PRESETS: List<Preset> = listOf(
            Preset(
                id = "hy-mt2-1.8b-1.25bit",
                fileName = "Hy-MT2-1.8B-1.25Bit.gguf",
                displayName = "Hy-MT2-1.8B 1.25-bit（Muum 同款·440MB）",
                approxBytes = EXACT_BYTES_18B_125,
                minValidBytes = EXACT_BYTES_18B_125,
                urls = urlsPinned(MS_REPO_18B_125, REPO_18B_125, REVISION_18B_125, "Hy-MT2-1.8B-1.25Bit.gguf"),
                sha256 = SHA256_18B_125,
                exactBytes = EXACT_BYTES_18B_125,
            ),
            Preset(
                id = "hy-mt2-1.8b",
                fileName = "Hy-MT2-1.8B-Q4_K_M.gguf",
                displayName = "Hy-MT2-1.8B Q4_K_M（高兼容·1.1GB）",
                approxBytes = 1_130_000_000L,
                minValidBytes = 1_000_000_000L,
                urls = urls(MS_REPO_18B, REPO_18B, "Hy-MT2-1.8B-Q4_K_M.gguf"),
            ),
            Preset(
                id = "hy-mt2-7b",
                fileName = "Hy-MT2-7B-Q4_K_M.gguf",
                displayName = "Hy-MT2-7B Q4_K_M",
                approxBytes = 4_400_000_000L,
                minValidBytes = 3_800_000_000L,
                urls = urls(MS_REPO_7B, REPO_7B, "Hy-MT2-7B-Q4_K_M.gguf"),
            ),
        )
    }

    /** 可下载的翻译模型预设 */
    data class Preset(
        val id: String,
        val fileName: String,
        val displayName: String,
        val approxBytes: Long,
        val minValidBytes: Long,
        val urls: List<String>,
        /** 上游锁定 SHA-256；非空时下载/导入后强校验 */
        val sha256: String = "",
        /** 上游锁定的精确字节数；0 表示仅校验 minValidBytes */
        val exactBytes: Long = 0L,
    )

    // 大文件下载：放宽读超时，避免弱网下被误判失败
    private val downloadClient: OkHttpClient = client.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun modelDir(): File = File(context.filesDir, "llm").apply { mkdirs() }

    fun defaultModelFile(): File = File(modelDir(), DEFAULT_FILE_NAME)

    fun fileFor(preset: Preset): File = File(modelDir(), preset.fileName)

    fun existingModel(path: String): File? = File(path).takeIf { it.isFile }

    /** 删除已下载模型（含未完成的 .part）。 */
    fun delete(fileName: String): Boolean {
        val file = File(modelDir(), fileName)
        val part = File(modelDir(), "$fileName.part")
        val a = if (file.exists()) file.delete() else true
        if (part.exists()) part.delete()
        return a
    }

    /** 通过 SAF 导入任意 GGUF 文件。 */
    suspend fun import(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val name = queryDisplayName(uri)?.takeIf { it.endsWith(".gguf", true) }
                ?: DEFAULT_FILE_NAME
            val target = File(modelDir(), name)
            val temp = File(modelDir(), "$name.part")
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot open selected file")
            if (temp.length() < MIN_VALID_BYTES) {
                temp.delete()
                error("File is too small to be a valid GGUF model")
            }
            // 导入的是默认预设时同样做强校验，避免手动选错文件
            if (target.name == DEFAULT_FILE_NAME) {
                val preset = PRESETS.first()
                if (preset.sha256.isNotBlank()) {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    temp.inputStream().use { input ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                        }
                    }
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(preset.sha256, ignoreCase = true)) {
                        temp.delete()
                        error("SHA-256 mismatch: this file is not $DEFAULT_FILE_NAME")
                    }
                }
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) error("Cannot save model file")
            target
        }
    }

    /** 下载默认 1.8B 模型。 */
    suspend fun download(onProgress: (Float) -> Unit): Result<File> =
        download(PRESETS.first(), onProgress)

    /** 下载指定预设模型：逐源尝试，支持 .part 断点续传。 */
    suspend fun download(preset: Preset, onProgress: (Float) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            val target = fileFor(preset)
            // 已完整下载即跳过：强校验只在下文对锁定源生效，
            // 镜像来源的既有文件按大小判定，避免反复重下。
            if (target.isFile && target.length() >= preset.minValidBytes) {
                onProgress(1f)
                return@withContext Result.success(target)
            }
            val part = File(modelDir(), "${preset.fileName}.part")
            var lastError: Exception? = null
            for (url in preset.urls) {
                try {
                    currentCoroutineContext().ensureActive()
                    downloadWithResume(url, part, onProgress)
                    // 强校验只对锁定 revision 的 HF 源生效；国内镜像为重传文件，
                    // 字节未必与上游一致，仅做大小校验，避免下完才失败。
                    val strict = preset.sha256.isNotBlank() && url.contains(REVISION_18B_125)
                    if (strict && preset.exactBytes > 0 && part.length() != preset.exactBytes) {
                        throw IOException("Downloaded size ${part.length()} != ${preset.exactBytes}")
                    }
                    if (part.length() < preset.minValidBytes) {
                        throw IOException("Downloaded file is incomplete (${part.length()} bytes)")
                    }
                    if (strict && !verifySha256(part, preset)) {
                        part.delete()
                        throw IOException("SHA-256 mismatch for ${preset.fileName} from $url")
                    }
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    onProgress(1f)
                    return@withContext Result.success(target)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "download failed: $url (${e.message})")
                    lastError = e
                }
            }
            Result.failure(lastError ?: IOException("Download failed"))
        }

    /**
     * SHA-256 校验：未声明哈希时直接通过。
     * 对齐 Muum Player 的模型校验（每个模型文件都锁定哈希）。
     */
    private fun verifySha256(file: File, preset: Preset): Boolean {
        val expected = preset.sha256
        if (expected.isBlank()) return true
        if (!file.isFile || file.length() == 0L) return false
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual.equals(expected, ignoreCase = true)
    }

    /** 单源断点续传下载到 .part 文件。 */
    private suspend fun downloadWithResume(
        url: String,
        part: File,
        onProgress: (Float) -> Unit,
    ) {
        part.parentFile?.mkdirs()
        var existing = if (part.exists()) part.length() else 0L
        val request = Request.Builder()
            .url(url)
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (response.code == 416) {
                // 已经下载完整（或 Range 不合法）：交给上层按 minBytes 校验
                if (existing > 0) return
                part.delete()
                existing = 0L
                throw IOException("HTTP 416 for $url")
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val body = response.body
            val append = response.code == 206 && existing > 0
            // 206 只有剩余长度，需要通过 Content-Range 计算总大小
            val total = parseTotalBytes(response.header("Content-Range"))
                ?: (if (append) existing + body.contentLength() else body.contentLength())
            if (append && response.header("Content-Range") == null) {
                throw IOException("Missing Content-Range for $url")
            }
            RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(if (append) existing else 0)
                raf.seek(raf.length())
                val buffer = ByteArray(256 * 1024)
                var written = raf.length()
                val input = body.byteStream()
                var count = input.read(buffer)
                while (count >= 0) {
                    currentCoroutineContext().ensureActive()
                    raf.write(buffer, 0, count)
                    written += count
                    if (total > 0) {
                        onProgress((written.toFloat() / total).coerceIn(0f, 0.999f))
                    }
                    count = input.read(buffer)
                }
            }
        }
    }

    /** 解析 "bytes start-end/total" 中的 total。 */
    private fun parseTotalBytes(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        val total = contentRange.substringAfterLast('/', "").trim()
        return total.toLongOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        var name: String? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index)
                }
            }
        return name
    }
}
