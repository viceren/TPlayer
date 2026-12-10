// 注意：本类的 package 必须保持 live.alist.mpv.repository.ai。
// 预编译的 libavaudioext.so 导出的 JNI 符号固定为
// Java_live_alist_mpv_repository_ai_LibavAudioExtractor_native*，
// 修改包名会导致 JNI 找不到符号。文件已迁移到新目录，但包名不能改，
// 除非重新编译 native 库。
package live.alist.mpv.repository.ai

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File

/**
 * libav 音频提取器（JNI）。
 *
 * 移植自 NeoPlayer live.alist.mpv.repository.ai.LibavAudioExtractor，
 * 包名/类名/方法名必须与 libavaudioext.so 导出的 JNI 符号一致：
 * Java_live_alist_mpv_repository_ai_LibavAudioExtractor_native*。
 *
 * 通过 content:// URI 打开媒体，按时间窗读取 16kHz 单声道 float PCM，
 * 供 sherpa-onnx 离线语音识别使用。
 */
class LibavAudioExtractor(private val context: Context?) {

    companion object {
        private const val TAG = "LibavAudioExtractor"

        @Volatile
        private var available: Boolean? = null

        /** 最近一次不可用的具体原因（原生错误原文），供界面展示排查 */
        @Volatile
        private var unavailableReason: String? = null

        /** 不可用时返回带原因的完整提示，便于用户/日志定位 */
        fun unavailableMessage(): String =
            "libavaudioext not available" + (unavailableReason?.let { ": $it" } ?: "")

        /**
         * 预加载 ffmpeg 依赖库。
         *
         * APK 使用 useLegacyPackaging = false，.so 只存在于 APK 内部、不释放到 lib 目录，
         * 而 libavaudioext.so 内部是用 dlopen("libavformat.so") 按裸名查找的，
         * 裸名不会搜索 APK，必须先 System.loadLibrary 载入，dlopen 才会复用已加载实例。
         *
         * @return 全部成功返回 null，否则返回失败摘要
         */
        private fun preloadFfmpeg(): String? {
            val failures = mutableListOf<String>()
            listOf("avutil", "swresample", "swscale", "avcodec", "avformat").forEach { name ->
                runCatching { System.loadLibrary(name) }
                    .onFailure {
                        Log.w(TAG, "preload lib$name failed: ${it.message}")
                        failures.add("lib$name: ${it.message}")
                    }
            }
            return failures.takeIf { it.isNotEmpty() }?.joinToString("; ")
        }

        /**
         * 原生库是否可用（加载失败或 probe 失败返回 false）。
         *
         * 注意：libavaudioext.so 的 nativeProbe 会校验 ffmpeg 主版本，原始要求 libavcodec /
         * libavformat 主版本均为 63；本工程通过 mpv AAR 打包的是 ffmpeg 62（Lavf 62.10.101），
         * 因此已对该 .so 中两处 `cmp wN, #0x3f` 的立即数打补丁改为 62（0x3e）。
         * 升级 / 替换该 .so 或 ffmpeg 版本时需要重新核对这一校验。
         */
        fun isAvailable(): Boolean {
            available?.let { return it }
            var reason: String? = null
            val result = try {
                reason = preloadFfmpeg()
                System.loadLibrary("avaudioext")
                if (LibavAudioExtractor(null).nativeProbe() == 1) {
                    true
                } else {
                    reason = reason ?: "nativeProbe 返回 0（ffmpeg 库 dlopen 失败）"
                    false
                }
            } catch (t: Throwable) {
                reason = "${t.javaClass.simpleName}: ${t.message}"
                Log.w(TAG, "libavaudioext unavailable: $reason")
                false
            }
            unavailableReason = if (result) null else reason
            available = result
            return result
        }
    }

    /** 轨道信息（字段顺序与原生 d28/Track 保持一致） */
    data class TrackInfo(
        val index: Int,
        val codecId: Int,
        val sampleRate: Int,
        val channels: Int,
        val durationMs: Long,
        val mediaType: Int // 原生媒体类型：1=audio
    )

    @Volatile
    private var handle: Long = 0L

    private var closeCount: Long = 0L
    private var cachedTracks: List<TrackInfo>? = null
    private var pfd: ParcelFileDescriptor? = null

    private external fun nativeClose(handle: Long)
    private external fun nativeIsPoisoned(handle: Long): Boolean
    private external fun nativeOpen(uri: String, headers: Array<String>?): Long
    private external fun nativeProbe(): Int
    private external fun nativeReadWindow(handle: Long, fromMs: Long, toMs: Long): FloatArray?
    private external fun nativeSelectTrack(handle: Long, streamIndex: Int): Int
    private external fun nativeTrackCount(handle: Long): Int
    private external fun nativeTrackInfo(handle: Long, index: Int): IntArray?

    /** 选择音轨（streamIndex 来自 [tracks]） */
    fun selectTrack(streamIndex: Int): Boolean {
        if (handle == 0L) return false
        return try {
            nativeSelectTrack(handle, streamIndex) == 0
        } catch (t: Throwable) {
            Log.e(TAG, "selectTrack failed", t)
            false
        }
    }

    /** 句柄是否健康（未被毒化） */
    fun isHealthy(): Boolean {
        val h = handle
        if (h == 0L) return false
        return try {
            !nativeIsPoisoned(h)
        } catch (t: Throwable) {
            false
        }
    }

    /** 读取 [fromMs, toMs) 时间窗的 PCM（float，-1..1），失败返回 null */
    fun readWindow(fromMs: Long, toMs: Long): FloatArray? {
        if (handle == 0L) return null
        return try {
            nativeReadWindow(handle, fromMs, toMs)
        } catch (t: Throwable) {
            Log.e(TAG, "readWindow failed", t)
            null
        }
    }

    /** 最近一次打开失败的原因（含实际传给原生的路径），供界面展示 */
    @Volatile
    var lastOpenError: String? = null
        private set

    /** 打开媒体。content:// 走 ParcelFileDescriptor 转发 fd 路径；file:// 直接用路径 */
    fun open(uri: Uri, headers: Array<String>? = null): Boolean {
        close()
        lastOpenError = null
        // close() 会自增计数；必须记录关闭之后的代际，否则 closeCount != 0 恒成立
        val openGeneration = closeCount
        // content:// 和 file:// 统一转成文件描述符路径：
        // ffmpeg 的 file 协议不会解码 %XX，直接传中文/特殊字符路径也容易受编码影响，
        // 而 /proc/self/fd/N 是纯 ASCII 且指向真实文件，与文件名、编码完全无关。
        val path = if (uri.scheme == "content" || uri.scheme == "file") {
            val fd = try {
                if (uri.scheme == "content") {
                    context?.contentResolver?.openFileDescriptor(uri, "r")
                } else {
                    uri.path?.let {
                        ParcelFileDescriptor.open(File(it), ParcelFileDescriptor.MODE_READ_ONLY)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "open: cannot open fd for $uri: ${t.message}")
                null
            }
            if (fd == null) {
                lastOpenError = "无法打开文件描述符: $uri"
                Log.w(TAG, "open: cannot open fd for $uri")
                return false
            }
            pfd = fd
            "/proc/self/fd/${fd.fd}"
        } else {
            uri.toString()
        }
        val probeFile = File(path)
        if (path.startsWith("/proc/self/fd/") && !probeFile.canRead()) {
            lastOpenError = "fd 不可读: $path"
            Log.w(TAG, "open: fd not readable: $path")
            try { pfd?.close() } catch (_: Throwable) {}
            pfd = null
            return false
        }

        val h = try {
            nativeOpen(path, headers)
        } catch (t: Throwable) {
            Log.e(TAG, "nativeOpen failed", t)
            0L
        }
        if (h == 0L) {
            lastOpenError = "原生打开失败: $path"
            Log.w(TAG, "libav open failed: $path")
            try { pfd?.close() } catch (_: Throwable) {}
            pfd = null
            return false
        }
        // 防止 open 期间被 close 竞态覆盖
        if (closeCount != openGeneration || h == 0L) {
            try { nativeClose(h) } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
            pfd = null
            return false
        }
        handle = h
        cachedTracks = null
        return true
    }

    /** 列出全部轨道（首次查询后缓存） */
    fun tracks(): List<TrackInfo> {
        cachedTracks?.let { return it }
        val h = handle
        if (h == 0L) return emptyList()
        val count = try {
            nativeTrackCount(h)
        } catch (t: Throwable) {
            Log.e(TAG, "trackCount failed", t)
            0
        }
        val list = ArrayList<TrackInfo>(count)
        for (i in 0 until count) {
            val info = try {
                nativeTrackInfo(h, i)
            } catch (t: Throwable) {
                null
            }
            if (info != null && info.size >= 6) {
                // #38：数组→TrackInfo 的映射与长度校验抽到顶层 trackInfoFromRaw（可单测）
                trackInfoFromRaw(info)?.let { list.add(it) }
            }
        }
        cachedTracks = list
        return list
    }

    /** 关闭并释放资源（可重复调用） */
    fun close() {
        closeCount++
        val h = handle
        handle = 0L
        if (h != 0L) {
            try { nativeClose(h) } catch (_: Throwable) {}
        }
        cachedTracks = null
        try { pfd?.close() } catch (_: Throwable) {}
        pfd = null
    }
}

/**
 * 把 native `trackInfo` 返回的 IntArray 映射为 [LibavAudioExtractor.TrackInfo]。
 *
 * #38：抽自 tracks() 的 for 循环内联逻辑。原实现的 `info.size >= 6` 是防
 * native 返回长度不足的**唯一防线**，与硬编码下标 info[0]..info[5] 一样
 * 没有测试守护——防线失效会崩在 JNI 边界上（最难查的一类崩溃）。
 *
 * 字段顺序（与 native 约定一致，不可改）：
 * [streamIndex, codecId, sampleRate, channels, durationMs, mediaType]
 *
 * @param raw native 返回的 IntArray；null 或长度 < 6 时返回 null，
 *   调用方应跳过而不是崩在下标越界
 */
internal fun trackInfoFromRaw(raw: IntArray?): LibavAudioExtractor.TrackInfo? {
    if (raw == null || raw.size < 6) return null
    return LibavAudioExtractor.TrackInfo(
        index = raw[0],
        codecId = raw[1],
        sampleRate = raw[2],
        channels = raw[3],
        durationMs = raw[4].toLong(),
        mediaType = raw[5],
    )
}