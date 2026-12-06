package com.viceren.tplayer.domain.ai

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 系统解码器抽音频（MediaExtractor + MediaCodec），输出 16kHz 单声道 float PCM。
 *
 * 用作 libavaudioext 的回退方案：本项目打包的 ffmpeg 是 62，而原生库按 63 编译并
 * 只靠补丁绕过主版本校验，个别设备/编码上会解码出近静音数据。此时改用系统
 * MediaCodec 解码，绕开原生库，保证语音识别能拿到真实音频。
 */
internal class MediaCodecAudioExtractor(private val context: Context) : AutoCloseable {

    companion object {
        private const val TAG = "MediaCodecAudioExtractor"
        private const val TARGET_RATE = 16000

        /** 单窗口解码最长时间，防止异常码流造成死循环 */
        private const val DECODE_BUDGET_MS = 20_000L
    }

    private val lock = Any()
    private var extractor: MediaExtractor? = null
    private var decoder: MediaCodec? = null
    private var sourceRate = 0
    private var channelCount = 0

    /** 打开本地媒体（content:// 或 file://）。网络流不支持 seek，返回 false 由调用方回退。 */
    fun open(uri: Uri): Boolean {
        close()
        val ex = MediaExtractor()
        return try {
            when (uri.scheme?.lowercase()) {
                "content" -> ex.setDataSource(context, uri, null)
                "file" -> ex.setDataSource(uri.path ?: return false)
                else -> {
                    ex.release()
                    return false
                }
            }
            var index = -1
            var format: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val candidate = ex.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    index = i
                    format = candidate
                    break
                }
            }
            if (index < 0 || format == null) {
                ex.release()
                return false
            }
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: run { ex.release(); return false }
            ex.selectTrack(index)
            sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (sourceRate <= 0 || channelCount <= 0) {
                ex.release()
                return false
            }
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            extractor = ex
            decoder = codec
            true
        } catch (t: Throwable) {
            Log.w(TAG, "open failed: ${t.message}")
            runCatching { ex.release() }
            close()
            false
        }
    }

    /** 读取 [fromMs, toMs) 区间的音频；失败返回 null。 */
    fun readWindow(fromMs: Long, toMs: Long): FloatArray? {
        val ex = extractor ?: return null
        val dec = decoder ?: return null
        if (toMs <= fromMs) return null
        synchronized(lock) {
            return try {
                decodeWindow(ex, dec, fromMs, toMs)
            } catch (t: Throwable) {
                Log.w(TAG, "readWindow(${fromMs}..${toMs}) failed: ${t.message}")
                null
            }
        }
    }

    private fun decodeWindow(
        ex: MediaExtractor,
        dec: MediaCodec,
        fromMs: Long,
        toMs: Long,
    ): FloatArray? {
        val fromUs = fromMs * 1000L
        val toUs = toMs * 1000L
        // 先定位到目标区间之前的关键帧，再把解码结果按时间戳裁掉多余部分
        ex.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        dec.flush()

        var rate = sourceRate
        var channels = channelCount
        var encoding = AudioFormat.ENCODING_PCM_16BIT
        // 绝对源采样索引 -> 单声道采样
        val frames = ArrayList<Pair<Long, FloatArray>>()
        val info = MediaCodec.BufferInfo()
        var inputEnded = false
        var outputEnded = false
        val deadline = System.currentTimeMillis() + DECODE_BUDGET_MS

        while (!outputEnded && System.currentTimeMillis() < deadline) {
            if (!inputEnded) {
                val inIndex = dec.dequeueInputBuffer(5_000L)
                if (inIndex >= 0) {
                    val buffer = dec.getInputBuffer(inIndex)
                    if (buffer == null) {
                        dec.queueInputBuffer(inIndex, 0, 0, 0, 0)
                    } else {
                        buffer.clear()
                        val size = ex.readSampleData(buffer, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(
                                inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEnded = true
                        } else {
                            dec.queueInputBuffer(inIndex, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
            }
            when (val outIndex = dec.dequeueOutputBuffer(info, 5_000L)) {
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val out = dec.outputFormat
                    rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 } ?: rate
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT).takeIf { it > 0 } ?: channels
                    if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = out.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                }
                MediaCodec.INFO_TRY_AGAIN_LATER,
                MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                else -> if (outIndex >= 0) {
                    if (info.size > 0) {
                        val buffer = dec.getOutputBuffer(outIndex)
                        if (buffer != null) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val mono = pcmToMono(buffer, encoding, channels)
                            if (mono.isNotEmpty()) {
                                frames.add(
                                    info.presentationTimeUs * rate / 1_000_000L to mono,
                                )
                            }
                        }
                    }
                    dec.releaseOutputBuffer(outIndex, false)
                    if (info.presentationTimeUs >= toUs ||
                        info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    ) {
                        outputEnded = true
                    }
                }
            }
        }
        if (frames.isEmpty()) return null

        // 1) 把源采样放进“窗口内源采样数组”
        val sourceLength = (((toMs - fromMs) * rate + 999L) / 1000L).toInt()
        if (sourceLength <= 0) return null
        val source = FloatArray(sourceLength)
        val fromSample = fromUs * rate / 1_000_000L
        for ((start, mono) in frames) {
            for (i in mono.indices) {
                val rel = (start + i - fromSample).toInt()
                if (rel in 0 until sourceLength) source[rel] = mono[i]
            }
        }

        // 2) 线性重采样到 16k（窗口内相位固定，不会逐窗漂移）
        val targetLength = ((toMs - fromMs).toInt() * TARGET_RATE / 1000).coerceAtLeast(1)
        val output = FloatArray(targetLength)
        val step = rate.toDouble() / TARGET_RATE
        var position = 0.0
        for (i in 0 until targetLength) {
            val base = position.toInt()
            if (base >= sourceLength) break
            val fraction = (position - base).toFloat()
            val a = source[base]
            val b = if (base + 1 < sourceLength) source[base + 1] else a
            output[i] = a + (b - a) * fraction
            position += step
        }
        return output
    }

    /** PCM 输出转单声道 float（多声道取平均）。 */
    private fun pcmToMono(buffer: ByteBuffer, encoding: Int, channels: Int): FloatArray {
        val ch = channels.coerceAtLeast(1)
        val ordered = buffer.order(ByteOrder.LITTLE_ENDIAN)
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val frameCount = ordered.remaining() / 4 / ch
                FloatArray(frameCount).also { out ->
                    for (f in 0 until frameCount) {
                        var sum = 0f
                        for (c in 0 until ch) sum += ordered.getFloat()
                        out[f] = sum / ch
                    }
                }
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val frameCount = ordered.remaining() / ch
                FloatArray(frameCount).also { out ->
                    for (f in 0 until frameCount) {
                        var sum = 0f
                        for (c in 0 until ch) {
                            sum += (ordered.get().toInt() and 0xFF) - 128
                        }
                        out[f] = sum / ch / 128f
                    }
                }
            }
            else -> {
                // 默认按 16bit PCM 处理（MediaCodec 最常见输出）
                val frameCount = ordered.remaining() / 2 / ch
                FloatArray(frameCount).also { out ->
                    for (f in 0 until frameCount) {
                        var sum = 0
                        for (c in 0 until ch) sum += ordered.getShort().toInt()
                        out[f] = (sum.toFloat() / ch) / 32768f
                    }
                }
            }
        }
    }

    override fun close() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
        runCatching { extractor?.release() }
        extractor = null
    }
}
