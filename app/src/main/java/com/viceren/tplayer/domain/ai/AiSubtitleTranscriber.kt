package com.viceren.tplayer.domain.ai

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.HomophoneReplacerConfig
import com.k2fsa.sherpa.onnx.OfflineDolphinModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import live.alist.mpv.repository.ai.LibavAudioExtractor
import java.io.File
import kotlin.coroutines.cancellation.CancellationException as KotlinCancellation

/** 转写结果：字幕文件字节 + 扩展名 */
data class TranscribeResult(val bytes: ByteArray, val ext: String) {
    override fun equals(other: Any?): Boolean =
        other is TranscribeResult && ext == other.ext && bytes.contentEquals(other.bytes)
    override fun hashCode(): Int = 31 * bytes.contentHashCode() + ext.hashCode()
}

/** 单条字幕 cue */
data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

/**
 * 本地离线语音转字幕引擎（sherpa-onnx + libavaudioext）。
 *
 * 移植自 NeoPlayer 的 AI Live Subtitles 子系统：分块提取音频 → 逐块识别 → 生成 SRT/ASS/VTT。
 */
class AiSubtitleTranscriber(
    private val context: Context,
    private val modelManager: AiSubtitleModelManager,
    private val onlineAsr: OnlineAsrClient,
) {
    companion object {
        private const val TAG = "AiSubtitleTranscriber"
        const val SAMPLE_RATE = 16000
        private const val CHUNK_MS = 30_000L        // 单块音频时长，块内再按静音切段
    }

    data class Progress(
        val stage: String,
        val chunkIndex: Int = 0,
        val chunkTotal: Int = 0,
        val fraction: Float = 0f
    )

    /**
     * 转写视频音轨为字幕。
     * @param videoUri 媒体 Uri
     * @param modelId  模型 id（必须已下载）
     * @param format   srt / ass / vtt
     * @param onProgress 进度回调
     */
    suspend fun transcribe(
        videoUri: Uri,
        modelId: String,
        format: String,
        onlineConfig: OnlineAsrClient.Config? = null,
        onProgress: (Progress) -> Unit
    ): Result<TranscribeResult> = withContext(Dispatchers.IO) {
        try {
            if (!LibavAudioExtractor.isAvailable()) {
                return@withContext Result.failure(IllegalStateException("libavaudioext not available"))
            }
            val model = AiSubtitleModels.byId(modelId)
            // 在线识别不需要本地模型
            if (onlineConfig == null && !modelManager.isDownloaded(model)) {
                return@withContext Result.failure(IllegalStateException("Model not downloaded: ${model.displayName}"))
            }
            val extractor = LibavAudioExtractor(context)
            try {
                if (!extractor.open(videoUri, networkHeaders(videoUri))) {
                    return@withContext Result.failure(IllegalStateException("Failed to open media for audio extraction"))
                }
                val tracks = extractor.tracks()
                // 与原版一致：优先在音频轨中选择时长最长的一条
                val audioTrack = tracks.filter { it.mediaType == 1 }
                    .maxByOrNull { it.durationMs }
                    ?: tracks.filter { it.sampleRate > 0 }.maxByOrNull { it.durationMs }
                    ?: return@withContext Result.failure(IllegalStateException("No audio track found"))
                if (!extractor.selectTrack(audioTrack.index)) {
                    return@withContext Result.failure(IllegalStateException("Failed to select audio track"))
                }
                val durationMs = audioTrack.durationMs.takeIf { it > 0 } ?: queryDuration(videoUri)
                if (durationMs <= 0) {
                    return@withContext Result.failure(IllegalStateException("Cannot determine media duration"))
                }

                val recognizer = if (onlineConfig == null) createRecognizer(model) else null
                try {
                    val chunkTotal = ((durationMs + CHUNK_MS - 1) / CHUNK_MS).toInt().coerceAtLeast(1)
                    val cues = mutableListOf<SubtitleCue>()
                    for (i in 0 until chunkTotal) {
                        currentCoroutineContext().ensureActive()
                        val fromMs = i * CHUNK_MS
                        val toMs = minOf((i + 1) * CHUNK_MS, durationMs)
                        onProgress(Progress("extract", i + 1, chunkTotal, i.toFloat() / chunkTotal * 0.4f))
                        val samples = extractor.readWindow(fromMs, toMs)
                            ?: return@withContext Result.failure(IllegalStateException("Audio extraction failed at chunk ${i + 1}"))
                        onProgress(Progress("transcribe", i + 1, chunkTotal, 0.4f + i.toFloat() / chunkTotal * 0.55f))
                        if (onlineConfig != null) {
                            // 在线识别按整块请求，避免逐句上传
                            val text = onlineAsr.transcribe(samples, onlineConfig).getOrNull().orEmpty()
                            if (text.isNotBlank()) {
                                cues.addAll(buildCuesForText(text, fromMs, toMs))
                            }
                            continue
                        }
                        // 30 秒窗口内再按静音切分为短句，避免整段只生成一条长字幕
                        val segments = splitSpeechSegments(samples)
                        for (segment in segments) {
                            currentCoroutineContext().ensureActive()
                            val segStartMs = fromMs + segment.first * 1000L / SAMPLE_RATE
                            val segEndMs = fromMs + segment.last * 1000L / SAMPLE_RATE
                            val text = recognizeSamples(recognizer!!, samples.copyOfRange(segment.first, segment.last))
                            if (text.isNotBlank()) {
                                cues.addAll(buildCuesForText(text, segStartMs, segEndMs))
                            }
                        }
                    }
                    // 少数容器时长略短于实际音频：最后一块可能仍有输出，保持顺序即可
                    cues.sortBy { it.startMs }
                    onProgress(Progress("write", chunkTotal, chunkTotal, 1f))

                    val ext = format.lowercase().ifEmpty { "srt" }
                    val text = when (ext) {
                        "ass" -> buildAss(cues)
                        "vtt" -> buildVtt(cues)
                        else -> buildSrt(cues)
                    }
                    Result.success(TranscribeResult(text.toByteArray(Charsets.UTF_8), ext))
                } finally {
                    recognizer?.release()
                }
            } finally {
                extractor.close()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ce: KotlinCancellation) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "transcribe failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * 只识别一段音频窗口（用于实时字幕）。
     *
     * @param fromMs 起始毫秒（相对媒体）
     * @param toMs   结束毫秒
     */
    suspend fun transcribeWindow(
        videoUri: Uri,
        modelId: String,
        fromMs: Long,
        toMs: Long,
        onlineConfig: OnlineAsrClient.Config? = null,
    ): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
        try {
            if (toMs <= fromMs) return@withContext Result.success(emptyList())
            if (!LibavAudioExtractor.isAvailable()) {
                return@withContext Result.failure(IllegalStateException("libavaudioext not available"))
            }
            val model = AiSubtitleModels.byId(modelId)
            if (onlineConfig == null && !modelManager.isDownloaded(model)) {
                return@withContext Result.failure(IllegalStateException("Model not downloaded: ${model.displayName}"))
            }
            val extractor = LibavAudioExtractor(context)
            try {
                if (!extractor.open(videoUri, networkHeaders(videoUri))) {
                    return@withContext Result.failure(IllegalStateException("Failed to open media"))
                }
                val audioTrack = extractor.tracks().filter { it.mediaType == 1 }
                    .maxByOrNull { it.durationMs }
                    ?: extractor.tracks().filter { it.sampleRate > 0 }.maxByOrNull { it.durationMs }
                    ?: return@withContext Result.failure(IllegalStateException("No audio track"))
                if (!extractor.selectTrack(audioTrack.index)) {
                    return@withContext Result.failure(IllegalStateException("Failed to select audio track"))
                }
                val samples = extractor.readWindow(fromMs, toMs)
                    ?: return@withContext Result.failure(IllegalStateException("Audio extraction failed"))

                if (onlineConfig != null) {
                    val text = onlineAsr.transcribe(samples, onlineConfig).getOrNull().orEmpty()
                    return@withContext Result.success(
                        if (text.isBlank()) emptyList() else buildCuesForText(text, fromMs, toMs),
                    )
                }

                val recognizer = createRecognizer(model)
                try {
                    val cues = mutableListOf<SubtitleCue>()
                    for (segment in splitSpeechSegments(samples)) {
                        currentCoroutineContext().ensureActive()
                        val segStart = fromMs + segment.first * 1000L / SAMPLE_RATE
                        val segEnd = fromMs + segment.last * 1000L / SAMPLE_RATE
                        val text = recognizeSamples(recognizer, samples.copyOfRange(segment.first, segment.last))
                        if (text.isNotBlank()) {
                            cues.addAll(buildCuesForText(text, segStart, segEnd))
                        }
                    }
                    Result.success(cues)
                } finally {
                    recognizer.release()
                }
            } finally {
                extractor.close()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ce: KotlinCancellation) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "transcribeWindow failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /** 与原版一致：HTTP(S) 读取时补充 Accept 和浏览器 UA，避免被网盘/防盗链拒绝 */
    private fun networkHeaders(uri: Uri): Array<String>? {
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return arrayOf(
            "headers",
            "Accept: */*\r\n",
            "user_agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        )
    }

    private fun createRecognizer(model: AiSubtitleModel): OfflineRecognizer {
        val dir = AiSubtitleModels.modelDir(context, model)
        val tokensPath = File(dir, "tokens.txt").absolutePath
        val numThreads = if (Runtime.getRuntime().availableProcessors() >= 6) 2 else 1
        // OfflineModelConfig 共 25 参：17 个模型配置位 + [teleSpeech, numThreads, debug, provider, modelType, tokens, modelingUnit, bpeVocab]
        // 未启用的配置位传 null 时，Java 构造器会自动归一化为空配置（JNI 要求对象非空）。
        val modelConfigObj = when (model.type) {
            AiSubtitleModelType.SENSE_VOICE -> OfflineModelConfig(
                null, null, null, null, null, null,
                OfflineSenseVoiceModelConfig(File(dir, "model.int8.onnx").absolutePath, "auto", true, null),
                null, null, null, null, null, null, null, null, null, null,
                "", numThreads, false, "cpu", "sense_voice", tokensPath, "", ""
            )
            AiSubtitleModelType.DOLPHIN -> OfflineModelConfig(
                null, null, null, null, null, null, null,
                OfflineDolphinModelConfig(File(dir, "model.int8.onnx").absolutePath),
                null, null, null, null, null, null, null, null, null,
                "", numThreads, false, "cpu", "dolphin", tokensPath, "", ""
            )
            AiSubtitleModelType.PARAFORMER -> OfflineModelConfig(
                null,
                OfflineParaformerModelConfig(File(dir, "model.int8.onnx").absolutePath, null),
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                "", numThreads, false, "cpu", "paraformer", tokensPath, "", ""
            )
            AiSubtitleModelType.TRANSDUCER -> OfflineModelConfig(
                OfflineTransducerModelConfig(
                    findModelFile(dir, "encoder"),
                    findModelFile(dir, "decoder"),
                    findModelFile(dir, "joiner"),
                    null
                ),
                null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null,
                "", numThreads, false, "cpu",
                if (model.id.startsWith("nemo-")) "nemo_transducer" else "transducer",
                tokensPath, "", ""
            )
            AiSubtitleModelType.MOONSHINE -> OfflineModelConfig(
                null, null, null, null,
                OfflineMoonshineModelConfig(
                    File(dir, "preprocess.onnx").absolutePath,
                    File(dir, "encode.int8.onnx").absolutePath,
                    File(dir, "uncached_decode.int8.onnx").absolutePath,
                    File(dir, "cached_decode.int8.onnx").absolutePath,
                    ""
                ),
                null, null, null, null, null, null, null,
                null, null, null, null, null,
                "", numThreads, false, "cpu", "moonshine", tokensPath, "", ""
            )
        }
        val config = OfflineRecognizerConfig(
            FeatureConfig(SAMPLE_RATE, 80, 0f),
            modelConfigObj,
            HomophoneReplacerConfig(),
            "greedy_search",
            0,
            "",
            0f,
            "",
            "",
            0f
        )
        return OfflineRecognizer(null, config)
    }

    /** 兼容 int8/fp32 两种模型文件命名，优先使用已存在的文件 */
    private fun findModelFile(dir: File, baseName: String): String {
        val int8 = File(dir, "$baseName.int8.onnx")
        val fp32 = File(dir, "$baseName.onnx")
        return when {
            int8.exists() -> int8.absolutePath
            fp32.exists() -> fp32.absolutePath
            // 未下载完成时仍返回标准路径，让原生层报出可读错误
            else -> int8.absolutePath
        }
    }

    /** 识别一段语音并清理 SenseVoice 输出的 <|zh|><|NEUTRAL|> 等控制标签 */
    private fun recognizeSamples(recognizer: OfflineRecognizer, samples: FloatArray): String {
        if (samples.size < SAMPLE_RATE / 10) return ""
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            recognizer.decode(stream)
            val raw = recognizer.getResult(stream).text.orEmpty()
            raw.replace(Regex("<\\|.*?\\|>"), "").trim()
        } finally {
            stream.release()
        }
    }

    /**
     * 简化版语音活动分段：100ms 帧、RMS 阈值 0.006，静音约 450ms 处切开，
     * 每段最长约 15s，前后各留 160ms 余量。无有效语音时返回空列表。
     */
    private fun splitSpeechSegments(samples: FloatArray): List<IntRange> {
        if (samples.isEmpty()) return emptyList()
        val frame = SAMPLE_RATE / 10 // 100ms
        val threshold = 0.006f
        val padded = 2560 // 160ms
        val segments = mutableListOf<IntRange>()
        var speechStart = -1
        var lastVoicedEnd = -1
        var silentFrames = 0
        var sawVoiced = false
        var pos = 0
        while (pos + frame <= samples.size) {
            var sumSq = 0.0
            for (i in pos until pos + frame) sumSq += (samples[i] * samples[i]).toDouble()
            val rms = Math.sqrt(sumSq / frame)
            val voiced = rms >= threshold
            if (voiced) {
                sawVoiced = true
                if (speechStart < 0) speechStart = pos
                lastVoicedEnd = pos + frame
                silentFrames = 0
                // 连续说话超过 15s：在当前帧强制切段
                if (lastVoicedEnd - speechStart >= 15 * SAMPLE_RATE) {
                    val start = (speechStart - padded).coerceAtLeast(0)
                    val end = (lastVoicedEnd + padded).coerceAtMost(samples.size)
                    segments.add(start until end)
                    speechStart = -1
                    lastVoicedEnd = -1
                }
            } else if (speechStart >= 0) {
                silentFrames++
                if (silentFrames >= 4 && lastVoicedEnd > speechStart) {
                    val start = (speechStart - padded).coerceAtLeast(0)
                    val end = (lastVoicedEnd + padded).coerceAtMost(samples.size)
                    if (lastVoicedEnd - speechStart >= 180 * SAMPLE_RATE / 1000) {
                        segments.add(start until end)
                    }
                    speechStart = -1
                    lastVoicedEnd = -1
                    silentFrames = 0
                }
            }
            pos += frame
        }
        if (speechStart >= 0 && lastVoicedEnd > speechStart &&
            lastVoicedEnd - speechStart >= 180 * SAMPLE_RATE / 1000
        ) {
            val start = (speechStart - padded).coerceAtLeast(0)
            val end = (lastVoicedEnd + padded).coerceAtMost(samples.size)
            segments.add(start until end)
        }
        if (segments.isEmpty()) {
            // 整段静音时不要送识别，否则模型可能输出幻觉字幕
            if (!sawVoiced) return emptyList()
            // 有语音但短于最小段长：整段交给识别器，由识别结果决定是否丢弃
            return listOf(0 until samples.size)
        }
        return segments
    }

    /** 将一段识别文本按标点/长度拆成多条字幕，并按字符权重分配时间轴 */
    private fun buildCuesForText(text: String, startMs: Long, endMs: Long): List<SubtitleCue> {
        val parts = splitSubtitleText(text)
        if (parts.isEmpty()) return emptyList()
        val totalMs = (endMs - startMs).coerceAtLeast(parts.size * 900L)
        val weights = parts.map { it.length.coerceAtLeast(1) }
        val totalWeight = weights.sum().toFloat()
        var cursor = startMs
        return parts.mapIndexed { index, part ->
            val duration = if (index == parts.lastIndex) {
                (startMs + totalMs - cursor).coerceAtLeast(800L)
            } else {
                (totalMs * weights[index] / totalWeight).toLong().coerceAtLeast(800L)
            }
            val cueEnd = (cursor + duration).coerceAtMost(startMs + totalMs + 1_500L)
            val cue = SubtitleCue(cursor, cueEnd, part)
            cursor = cueEnd
            cue
        }
    }

    private fun splitSubtitleText(text: String): List<String> {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return emptyList()
        // 先按句读切分（保留标点），再把过长句子按长度二次切开
        val sentences = Regex("(?<=[。！？!?；;，,])").split(normalized)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        for (sentence in sentences) {
            val maxChars = if (sentence.any { it.code > 0x2E80 }) 20 else 42
            if (sentence.length <= maxChars) {
                result.add(sentence)
            } else {
                // 优先在空格处切，避免英文单词被截断；中文直接按字数切
                var remaining = sentence
                while (remaining.length > maxChars) {
                    var cut = maxChars
                    val space = remaining.lastIndexOf(' ', maxChars)
                    if (space > maxChars / 2) cut = space
                    result.add(remaining.substring(0, cut).trim())
                    remaining = remaining.substring(cut).trim()
                }
                if (remaining.isNotEmpty()) result.add(remaining)
            }
        }
        return result
    }

    private fun queryDuration(uri: Uri): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var durationUs = 0L
            for (i in 0 until extractor.trackCount) {
                val format: MediaFormat = extractor.getTrackFormat(i)
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    durationUs = maxOf(durationUs, format.getLong(MediaFormat.KEY_DURATION))
                }
            }
            durationUs / 1000
        } catch (e: Exception) {
            Log.w(TAG, "duration query failed: ${e.message}")
            0L
        } finally {
            extractor.release()
        }
    }

    // ---------- 字幕序列化 ----------

    private fun tsSrt(ms: Long): String =
        String.format(java.util.Locale.US, "%02d:%02d:%02d,%03d", ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, ms % 1000)

    private fun tsVtt(ms: Long): String =
        String.format(java.util.Locale.US, "%02d:%02d:%02d.%03d", ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, ms % 1000)

    private fun tsAss(ms: Long): String =
        String.format(java.util.Locale.US, "%d:%02d:%02d.%02d", ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, (ms % 1000) / 10)

    fun buildSrt(cues: List<SubtitleCue>): String = buildString {
        cues.forEachIndexed { i, cue ->
            append(i + 1).append('\n')
            append(tsSrt(cue.startMs)).append(" --> ").append(tsSrt(cue.endMs)).append('\n')
            append(cue.text).append("\n\n")
        }
    }

    fun buildVtt(cues: List<SubtitleCue>): String = buildString {
        append("WEBVTT\n\n")
        cues.forEach { cue ->
            append(tsVtt(cue.startMs)).append(" --> ").append(tsVtt(cue.endMs)).append('\n')
            append(cue.text).append("\n\n")
        }
    }

    fun buildAss(cues: List<SubtitleCue>): String = buildString {
        append("[Script Info]\n")
        append("Title: TPlayer AI Subtitles\n")
        append("ScriptType: v4.00+\n")
        append("PlayResX: 1920\n")
        append("PlayResY: 1080\n\n")
        append("[V4+ Styles]\n")
        append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        append("Style: Default,Arial,64,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,60,60,40,1\n\n")
        append("[Events]\n")
        append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        cues.forEach { cue ->
            append("Dialogue: 0,")
            append(tsAss(cue.startMs)).append(',').append(tsAss(cue.endMs))
            append(",Default,,0,0,0,,").append(cue.text).append('\n')
        }
    }
}
