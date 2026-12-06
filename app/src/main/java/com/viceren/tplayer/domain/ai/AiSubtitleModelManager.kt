package com.viceren.tplayer.domain.ai

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * AI 字幕模型下载管理：按文件逐个下载（多源回退）、进度回调、可取消。
 */
class AiSubtitleModelManager(
    private val context: Context,
    private val client: OkHttpClient
) {
    companion object {
        private const val TAG = "AiSubtitleModelManager"
    }

    // 模型文件较大，弱网下可能长时间没有数据；不要沿用全局 30 秒读超时
    private val downloadClient: OkHttpClient = client.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** 模型是否已完整下载（全部文件存在且大小达标） */
    fun isDownloaded(model: AiSubtitleModel): Boolean {
        val dir = AiSubtitleModels.modelDir(context, model)
        return model.files.all { f ->
            val file = File(dir, f.name)
            file.exists() && file.length() >= f.minSize
        }
    }

    /** 已下载总字节（包含尚未完成的 .part，用于显示下载进度） */
    fun downloadedBytes(model: AiSubtitleModel): Long {
        val dir = AiSubtitleModels.modelDir(context, model)
        return model.files.sumOf { f ->
            val target = File(dir, f.name)
            if (target.exists() && target.length() >= f.minSize) {
                target.length()
            } else {
                target.length() + partFile(target).length()
            }
        }
    }

    fun totalBytes(model: AiSubtitleModel): Long = model.files.sumOf { it.minSize }

    fun delete(model: AiSubtitleModel) {
        val dir = AiSubtitleModels.modelDir(context, model)
        dir.deleteRecursively()
    }

    private fun partFile(target: File): File = File(target.parentFile, "${target.name}.part")

    /**
     * 计算文件 SHA-256（小写十六进制）。
     *
     * 对齐 Muum Player 的模型校验：声明了哈希值的文件必须逐字节一致，
     * 否则删除重下，避免镜像缓存的不同版本模型造成识别异常。
     */
    private fun verifySha256(file: File, expected: String): Boolean {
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
        return actual.equals(expected.lowercase(), ignoreCase = true)
    }

    /** 断点续传元数据：记录来源和完整长度，防止跨镜像/跨版本错误追加。 */
    private data class ResumeState(val url: String, val totalSize: Long)

    private fun readResumeState(target: File): ResumeState? {
        val meta = File(target.parentFile, "${target.name}.part.meta")
        return runCatching {
            val lines = meta.readLines()
            val url = lines.getOrNull(0) ?: return null
            val size = lines.getOrNull(1)?.toLongOrNull() ?: return null
            ResumeState(url, size)
        }.getOrNull()
    }

    private fun writeResumeState(target: File, state: ResumeState) {
        val meta = File(target.parentFile, "${target.name}.part.meta")
        meta.writeText("${state.url}\n${state.totalSize}")
    }

    private fun clearResumeState(target: File) {
        File(target.parentFile, "${target.name}.part.meta").delete()
    }

    private fun File.lengthOrZero(): Long = if (isFile) length() else 0L

    /**
     * 下载模型。
     * @param onProgress (已完成文件数, 总文件数, 已下载字节 / 总字节) — 0f..1f 由 total 换算
     * @param onFileStart 当前文件名（用于通知）
     */
    suspend fun download(
        model: AiSubtitleModel,
        onProgress: (Float) -> Unit,
        onFileStart: (String) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val dir = AiSubtitleModels.modelDir(context, model)
            // 以各文件下限作为初始总字节；服务器返回真实长度后动态修正，避免进度 >100%
            var total = totalBytes(model).coerceAtLeast(1L)
            model.files.forEach { f ->
                onFileStart(f.name)
                val target = File(dir, f.name)
                // 断点续传：已达标则跳过
                if (target.exists() && target.length() >= f.minSize) {
                    return@forEach
                }
                // 顺序下载，其他文件均已完成；进度只统计“其他文件 + 当前文件落盘长度”
                val otherBytes = model.files.sumOf { other ->
                    if (other.name == f.name) {
                        0L
                    } else {
                        File(dir, other.name).length() + partFile(File(dir, other.name)).lengthOrZero()
                    }
                }
                var lastError: Exception? = null
                for (url in AiSubtitleModels.downloadUrls(f)) {
                    try {
                        currentCoroutineContext().ensureActive()
                        downloadFile(url, target, f.minSize,
                            onTotalBytes = { fileTotal ->
                                if (fileTotal > 0) total = (otherBytes + fileTotal).coerceAtLeast(1L)
                            },
                            onWritten = { written ->
                                onProgress(((otherBytes + written).toFloat() / total).coerceIn(0f, 0.999f))
                            }
                        )
                        // 强校验只对锁定 commit 的 HuggingFace 源生效：
                        // 国内镜像（ModelScope 等）为重传文件，字节未必与上游一致，
                        // 对镜像仅做大小校验，避免下完 240MB 才被判失败。
                        val strict = f.hfRevision.isNotBlank() && url.contains(f.hfRevision)
                        if (strict && f.sha256.isNotBlank() && !verifySha256(target, f.sha256)) {
                            target.delete()
                            throw java.io.IOException("SHA-256 mismatch for ${f.name} from $url")
                        }
                        lastError = null
                        break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "download failed: $url (${e.message})")
                        lastError = e
                    }
                }
                lastError?.let { throw it }
            }
            onProgress(1f)
            Result.success(dir)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "model download failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    private suspend fun downloadFile(
        url: String,
        target: File,
        expectedSize: Long,
        onTotalBytes: (Long) -> Unit = {},
        onWritten: (Long) -> Unit = {}
    ) {
        target.parentFile?.mkdirs()
        val part = partFile(target)
        var existing = part.lengthOrZero()
        val resume = readResumeState(target)
        // 只有同一 URL、同一完整长度的断点才允许追加；否则可能把不同版本拼在一起。
        if (existing > 0 && (resume == null || resume.url != url)) {
            existing = 0L
            part.delete()
            clearResumeState(target)
        }

        val request = Request.Builder()
            .url(url)
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (response.code == 416) {
                // 本地断点已超出服务端文件长度，删除后由下一候选源/重试重新下载。
                part.delete()
                clearResumeState(target)
                throw java.io.IOException("HTTP 416 for $url")
            }
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} for $url")

            val body = response.body
            val contentLength = body.contentLength()
            val append = response.code == 206 && existing > 0
            val declaredTotal = if (response.code == 206) {
                val range = HttpContentRangeParser.parse(response.header("Content-Range"))
                    ?: throw java.io.IOException("Invalid Content-Range for $url")
                if (append && range.start != existing) {
                    throw java.io.IOException("Content-Range offset ${range.start} != $existing")
                }
                range.total
            } else {
                contentLength.takeIf { it > 0 }
            }
            if (response.code == 200 && existing > 0) {
                // 服务器忽略 Range：必须从头覆盖，不能继续追加。
                existing = 0L
            }
            if (append && resume != null && declaredTotal != null && resume.totalSize > 0 &&
                declaredTotal != resume.totalSize
            ) {
                throw java.io.IOException("Remote file changed; restarting download: $url")
            }
            if (declaredTotal != null && declaredTotal < expectedSize) {
                throw java.io.IOException("Remote size $declaredTotal is smaller than expected $expectedSize")
            }
            if (append && declaredTotal != null && existing > declaredTotal) {
                throw java.io.IOException("Local resume offset exceeds remote file size")
            }
            if (declaredTotal != null) onTotalBytes(declaredTotal)
            writeResumeState(target, ResumeState(url, declaredTotal ?: 0L))

            RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(if (append) existing else 0)
                raf.seek(raf.length())
                val buffer = ByteArray(256 * 1024)
                var total = if (append) existing else 0L
                val input = body.byteStream()
                var count = input.read(buffer)
                while (count >= 0) {
                    currentCoroutineContext().ensureActive()
                    raf.write(buffer, 0, count)
                    total += count
                    if (declaredTotal != null && total > declaredTotal) {
                        throw java.io.IOException("Downloaded bytes exceed declared file size: $total > $declaredTotal")
                    }
                    onWritten(total)
                    count = input.read(buffer)
                }
                if (declaredTotal != null && total != declaredTotal) {
                    throw java.io.IOException("Incomplete download: $total != $declaredTotal")
                }
            }
        }

        // 完整写入并核对长度后才发布正式文件，损坏的 .part 不会被识别为已下载。
        if (part.length() < expectedSize) {
            throw java.io.IOException("Incomplete model: ${part.length()} < $expectedSize")
        }
        if (target.exists() && !target.delete()) {
            throw java.io.IOException("Cannot replace old model: ${target.name}")
        }
        if (!part.renameTo(target)) {
            throw java.io.IOException("Cannot publish downloaded model: ${target.name}")
        }
        clearResumeState(target)
        onWritten(target.length())
    }
}