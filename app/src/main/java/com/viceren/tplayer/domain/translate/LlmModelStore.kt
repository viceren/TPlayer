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
        const val DEFAULT_FILE_NAME = "Hy-MT2-1.8B-Q4_K_M.gguf"
        private const val MIN_VALID_BYTES = 100L * 1024 * 1024

        private const val REPO_18B = "tencent/Hy-MT2-1.8B-GGUF"
        private const val REPO_7B = "tencent/Hy-MT2-7B-GGUF"
        // 魔塔社区上的 Hy-MT2 仓库属于 Tencent-Hunyuan 组织
        private const val MS_REPO_18B = "Tencent-Hunyuan/Hy-MT2-1.8B-GGUF"
        private const val MS_REPO_7B = "Tencent-Hunyuan/Hy-MT2-7B-GGUF"

        /** 候选下载地址：魔塔社区优先，其次 hf-mirror，最后 huggingface.co。 */
        private fun urls(msRepo: String, repo: String, fileName: String): List<String> = listOf(
            "https://www.modelscope.cn/models/$msRepo/resolve/master/$fileName",
            "https://hf-mirror.com/$repo/resolve/main/$fileName",
            "https://huggingface.co/$repo/resolve/main/$fileName",
        )

        val PRESETS: List<Preset> = listOf(
            Preset(
                id = "hy-mt2-1.8b",
                fileName = DEFAULT_FILE_NAME,
                displayName = "Hy-MT2-1.8B Q4_K_M",
                approxBytes = 1_130_000_000L,
                minValidBytes = 1_000_000_000L,
                urls = urls(MS_REPO_18B, REPO_18B, DEFAULT_FILE_NAME),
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
                    if (part.length() < preset.minValidBytes) {
                        throw IOException("Downloaded file is incomplete (${part.length()} bytes)")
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
