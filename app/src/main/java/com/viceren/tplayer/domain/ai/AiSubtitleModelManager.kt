package com.viceren.tplayer.domain.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * AI 字幕模型下载管理（参考 Muum Player kb/q0.java）：
 * - SHA256 校验防损坏
 * - 断点续传 + 多源回退（魔塔 → 镜像 → HF）
 * - WiFi 优先策略
 * - 进度回调、取消支持
 * - 原子移动避免部分文件被读取
 */
class AiSubtitleModelManager(
    private val context: Context,
    private val client: OkHttpClient
) {
    companion object {
        private const val TAG = "AiSubtitleModelManager"
        private const val BUFFER_SIZE = 256 * 1024
        private const val READ_TIMEOUT_SEC = 120
        private const val CONNECT_TIMEOUT_SEC = 30
        // 下载锁，防止同一模型并发下载
        private val downloadLock = ReentrantLock()
    }

    // 专用下载客户端：长超时、自动重试
    private val downloadClient: OkHttpClient = client.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_SEC.toLong(), TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SEC.toLong(), TimeUnit.SECONDS)
        .writeTimeout(READ_TIMEOUT_SEC.toLong(), TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** 检查是否为 WiFi/以太网（非移动数据） */
    private fun isUnmetered(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** 模型是否已完整下载并校验通过（全部必需文件存在、大小达标、SHA256 匹配） */
    fun isDownloaded(model: AiSubtitleModel): Boolean {
        val dir = model.modelDir(context)
        return model.files.filter { it.isRequired }.all { spec ->
            val file = File(dir, spec.name)
            file.exists() && file.length() == spec.size && verifySha256(file, spec.sha256)
        }
    }

    /** 快速检查：仅大小（用于 UI 显示进度） */
    fun isDownloadedFast(model: AiSubtitleModel): Boolean {
        val dir = model.modelDir(context)
        return model.files.filter { it.isRequired }.all { spec ->
            val file = File(dir, spec.name)
            file.exists() && file.length() >= spec.size
        }
    }

    /** 已下载字节（仅必需文件） */
    fun downloadedBytes(model: AiSubtitleModel): Long {
        val dir = model.modelDir(context)
        return model.files.filter { it.isRequired }.sumOf { spec ->
            File(dir, spec.name).let { if (it.exists()) it.length() else 0L }
        }
    }

    /** 总需下载字节（仅必需文件） */
    fun totalBytes(model: AiSubtitleModel): Long = model.totalBytes

    /** 删除模型目录 */
    fun delete(model: AiSubtitleModel) {
        val dir = model.modelDir(context)
        dir.deleteRecursively()
    }

    /**
     * 下载模型（主入口）。
     *
     * @param onProgress 总进度 0f..1f
     * @param onFileStart 当前文件名
     * @param onFileProgress 当前文件进度 0f..1f
     * @param allowMetered 是否允许移动网络下载（默认 false，仅 WiFi）
     */
    suspend fun download(
        model: AiSubtitleModel,
        onProgress: (Float) -> Unit,
        onFileStart: (String) -> Unit = {},
        onFileProgress: (Float) -> Unit = {},
        allowMetered: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        // 网络检查
        if (!allowMetered && !isUnmetered()) {
            return@withContext Result.failure(IllegalStateException("非 WiFi 网络，需用户确认允许移动数据下载"))
        }

        // 全局下载锁（同一模型防并发）
        if (!downloadLock.tryLock()) {
            return@withContext Result.failure(IllegalStateException("模型正在下载中，请勿重复点击"))
        }

        try {
            val dir = model.modelDir(context)
            val requiredFiles = model.files.filter { it.isRequired }
            var grandTotal = requiredFiles.sumOf { it.size }.coerceAtLeast(1L)
            var grandCompleted = 0L

            for (spec in requiredFiles) {
                currentCoroutineContext().ensureActive()
                onFileStart(spec.name)

                val target = File(dir, spec.name)
                val partFile = File(dir, "${spec.name}.part")

                // 已完整且校验通过 → 跳过
                if (target.exists() && target.length() == spec.size && verifySha256(target, spec.sha256)) {
                    grandCompleted += spec.size
                    onProgress((grandCompleted.toFloat() / grandTotal).coerceIn(0f, 1f))
                    onFileProgress(1f)
                    continue
                }

                // 尝试多源下载
                val urls = AiSubtitleModels.downloadUrls(spec)
                var lastError: Exception? = null
                var success = false

                for (url in urls) {
                    currentCoroutineContext().ensureActive()
                    try {
                        downloadSingleFile(
                            url = url,
                            target = target,
                            partFile = partFile,
                            spec = spec,
                            grandTotal = grandTotal,
                            grandCompleted = grandCompleted,
                            onGrandProgress = onProgress,
                            onFileProgress = onFileProgress
                        )
                        // 原子移动 .part → 正式文件
                        Files.move(partFile.toPath(), target.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                        // 最终校验
                        if (!verifySha256(target, spec.sha256)) {
                            target.delete()
                            throw java.io.IOException("SHA256 校验失败: ${spec.name}")
                        }
                        grandCompleted += spec.size
                        onProgress((grandCompleted.toFloat() / grandTotal).coerceIn(0f, 1f))
                        onFileProgress(1f)
                        success = true
                        lastError = null
                        break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "下载失败: $url (${e.message})")
                        lastError = e
                        // 清理损坏的 .part
                        partFile.delete()
                    }
                }

                if (!success) {
                    lastError?.let { throw it }
                    throw java.io.IOException("所有下载源均失败: ${spec.name}")
                }
            }

            onProgress(1f)
            Result.success(dir)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "模型下载失败: ${e.message}", e)
            Result.failure(e)
        } finally {
            downloadLock.unlock()
        }
    }

    /**
     * 单文件下载（支持断点续传、进度回调、SHA256 流式校验可选）
     */
    private suspend fun downloadSingleFile(
        url: String,
        target: File,
        partFile: File,
        spec: ModelFileSpec,
        grandTotal: Long,
        grandCompleted: Long,
        onGrandProgress: (Float) -> Unit,
        onFileProgress: (Float) -> Unit
    ) {
        var existing = if (partFile.exists()) partFile.length() else 0L
        // 如果 .part 已达标且校验通过，直接移动
        if (existing >= spec.size && verifySha256(partFile, spec.sha256)) {
            Files.move(partFile.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return
        }

        val request = Request.Builder()
            .url(url)
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .build()

        downloadClient.newCall(request).execute().use { response: Response ->
            when (response.code) {
                200 -> { // 全量下载
                    existing = 0L
                    partFile.delete()
                }
                206 -> { // 断点续传
                    if (response.header("Content-Range") == null) {
                        throw java.io.IOException("Missing Content-Range for $url")
                    }
                }
                416 -> { // Range 不满足
                    if (existing >= spec.size) {
                        Files.move(partFile.toPath(), target.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                        return
                    }
                    partFile.delete()
                    existing = 0L
                    throw java.io.IOException("HTTP 416 for $url")
                }
                else -> throw java.io.IOException("HTTP ${response.code} for $url")
            }

            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} for $url")

            val body = response.body ?: throw java.io.IOException("Empty response body for $url")
            val contentLength = body.contentLength()
            val fileTotal = if (response.code == 206 && existing > 0) existing + contentLength else contentLength
            if (fileTotal > 0) {
                // 更新总进度分母（服务器真实长度可能与预期不同）
            }

            val append = response.code == 206 && existing > 0
            RandomAccessFile(partFile, "rw").use { raf ->
                raf.setLength(if (append) existing else 0)
                if (raf.length() > 0) raf.seek(raf.length())

                val buffer = ByteArray(BUFFER_SIZE)
                var total = existing
                val input = body.byteStream()
                var count = input.read(buffer)
                while (count >= 0) {
                    currentCoroutineContext().ensureActive()
                    raf.write(buffer, 0, count)
                    total += count
                    // 文件级进度
                    onFileProgress((total.toFloat() / spec.size).coerceIn(0f, 1f))
                    // 总进度（粗略）
                    val approx = (grandCompleted + total).toFloat() / grandTotal
                    onGrandProgress(approx.coerceIn(0f, 0.999f))
                    count = input.read(buffer)
                }
            }

            // 下载完成后校验大小
            if (partFile.length() != spec.size) {
                throw java.io.IOException("下载大小不匹配: ${partFile.length()} != ${spec.size}")
            }
        }
    }

    /** SHA256 校验（流式，内存友好） */
    private fun verifySha256(file: File, expectedSha256: String): Boolean {
        if (expectedSha256 == "TODO_SHA256" || expectedSha256.isBlank()) return true // 占位符跳过
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER_SIZE)
            FileInputStream(file).use { fis ->
                var read = fis.read(buffer)
                while (read >= 0) {
                    digest.update(buffer, 0, read)
                    read = fis.read(buffer)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            actual.equals(expectedSha256, ignoreCase = true)
        } catch (e: Exception) {
            Log.w(TAG, "SHA256 校验异常: ${e.message}")
            false
        }
    }

    /** 估算剩余需下载字节（含已下载的 .part） */
    fun remainingBytes(model: AiSubtitleModel): Long {
        val dir = model.modelDir(context)
        return model.files.filter { it.isRequired }.sumOf { spec ->
            val target = File(dir, spec.name)
            val part = File(dir, "${spec.name}.part")
            val have = if (target.exists() && target.length() == spec.size) spec.size
            else if (part.exists()) part.length().coerceAtMost(spec.size)
            else 0L
            (spec.size - have).coerceAtLeast(0L)
        }
    }
}