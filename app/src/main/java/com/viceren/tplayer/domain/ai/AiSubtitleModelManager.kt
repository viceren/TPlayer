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

    /** 已下载总字节（用于显示部分下载状态） */
    fun downloadedBytes(model: AiSubtitleModel): Long {
        val dir = AiSubtitleModels.modelDir(context, model)
        return model.files.sumOf { f -> File(dir, f.name).let { if (it.exists()) it.length() else 0L } }
    }

    fun totalBytes(model: AiSubtitleModel): Long = model.files.sumOf { it.minSize }

    fun delete(model: AiSubtitleModel) {
        val dir = AiSubtitleModels.modelDir(context, model)
        dir.deleteRecursively()
    }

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
                    if (other.name == f.name) 0L else File(dir, other.name).length()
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
        var existing = if (target.exists()) target.length() else 0L
        if (existing >= expectedSize && expectedSize > 0) {
            onWritten(existing)
            return
        }

        val request = Request.Builder()
            .url(url)
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (response.code == 416) {
                // Range 不满足：本地文件可能已完整；不完整则删旧文件重新下载
                if (existing >= expectedSize) {
                    onWritten(existing)
                    return
                }
                target.delete()
                existing = 0L
                throw java.io.IOException("HTTP 416 for $url")
            }
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} for $url")
            val body = response.body
            val append = response.code == 206 && existing > 0
            // 206 时 Content-Length 是剩余字节，需要加上已有长度
            val contentLength = body.contentLength()
            if (contentLength > 0) {
                onTotalBytes(if (append) existing + contentLength else contentLength)
            }
            if (append && response.header("Content-Range") == null) {
                // 个别 CDN 返回 206 但缺少 Content-Range，不能安全追加
                throw java.io.IOException("Missing Content-Range for $url")
            }
            RandomAccessFile(target, "rw").use { raf ->
                raf.setLength(if (append) existing else 0)
                if (raf.length() > 0) raf.seek(raf.length())
                val buffer = ByteArray(256 * 1024)
                var total = if (append) existing else 0L
                val input = body.byteStream()
                var count = input.read(buffer)
                while (count >= 0) {
                    currentCoroutineContext().ensureActive()
                    raf.write(buffer, 0, count)
                    total += count
                    onWritten(total)
                    count = input.read(buffer)
                }
            }
        }
        if (expectedSize > 0 && target.length() < expectedSize) {
            throw java.io.IOException("Incomplete download: ${target.length()} < $expectedSize")
        }
    }
}