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
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineParaformerModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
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
 * 分块提取音频 → 逐块识别 → 生成 SRT/ASS/VTT；
 * 后处理（文本归一化 / 幻觉过滤 / token 级切分）见 [SubtitlePostProcess]（移植自 Muum Player）。
 */
class AiSubtitleTranscriber(
    private val context: Context,
    private val modelManager: AiSubtitleModelManager,
    private val onlineAsr: OnlineAsrClient,
) {
    companion object {
        private const val TAG = "AiSubtitleTranscriber"
        const val SAMPLE_RATE = 16000
        // 分块尽量短，让字幕尽快出现并跟上播放进度；Whisper 需要更长上下文，单独放宽。
        private const val CHUNK_MS = 4_000L
        private const val WHISPER_CHUNK_MS = 15_000L
        // 音频抽取预取队列长度：抽取与识别并行，最多领先识别 2 块。
        private const val PREFETCH_CHUNKS = 2
        private const val VAD_WINDOW = 512
        private const val VAD_ASSET = "silero_vad.onnx"

        private fun fmt(value: Float): String = String.format(java.util.Locale.US, "%.3f", value)
    }
    private val vadLock = Any()
    private var vad: Vad? = null

    /**
     * 最近一块音频的诊断摘要（电平 / VAD 段数 / 产出条数）。
     * 服务与面板在“有进度无字幕”时把它显示出来，用户截图即可定位，
     * 不再完全依赖 logcat。
     */
    @Volatile
    var lastChunkDiag: String = ""
        private set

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
        language: String = "",
        startMs: Long = 0L,
        onProgress: (Progress) -> Unit,
        onChunkCues: (suspend (List<SubtitleCue>, Float) -> Unit)? = null
    ): Result<TranscribeResult> = withContext(Dispatchers.IO) {
        try {
            val session = openSession(videoUri, modelId, onlineConfig, language, startMs).getOrElse {
                return@withContext Result.failure(it)
            }
            session.use { s ->
                val plan = chunkPlan(s.durationMs, startMs, s.splitWithVad.not())
                val total = plan.size.coerceAtLeast(1)
                val cues = mutableListOf<SubtitleCue>()
                val channel = Channel<Chunk>(capacity = PREFETCH_CHUNKS)

                // 生产者：顺序抽取音频并预取，与识别并行，隐藏抽音轨/解码的等待时间。
                val producer = launch(Dispatchers.IO) {
                    try {
                        plan.forEachIndexed { index, range ->
                            currentCoroutineContext().ensureActive()
                            val samples = s.readWindow(range.first, range.last)
                                ?: throw IllegalStateException("Audio extraction failed at chunk ${index + 1}")
                            channel.send(Chunk(index, range.first, range.last, samples))
                            onProgress(
                                Progress(
                                    stage = "extract",
                                    chunkIndex = index + 1,
                                    chunkTotal = total,
                                    // 与 onChunkCues 同一把尺（0..1 原始分块进度），
                                    // 避免识别首块回来后进度条回跳
                                    fraction = (index + 1).toFloat() / total,
                                ),
                            )
                        }
                        channel.close()
                    } catch (ce: CancellationException) {
                        channel.close(ce)
                        throw ce
                    } catch (t: Throwable) {
                        // 抽音轨失败必须让上层看到具体原因（块号 + 时间区间 + 原始异常），
                        // 否则界面只会显示"失败"，无法区分是解码问题还是取消
                        Log.e(
                            TAG,
                            "audio extraction failed at chunk ${plan.size} (from ${plan.firstOrNull()?.first ?: 0}ms): ${t.message}",
                            t,
                        )
                        channel.close(t)
                    }
                }

                try {
                    for (chunk in channel) {
                        currentCoroutineContext().ensureActive()
                        onProgress(
                            Progress(
                                stage = "transcribe",
                                chunkIndex = chunk.index + 1,
                                chunkTotal = total,
                                fraction = (chunk.index + 1).toFloat() / total,
                            ),
                        )
                        // 音频健康诊断：抽取到全零/近静音时，识别必然无结果。
                        // 打点日志让"进度在走但没有字幕"可被 logcat 直接定位。
                        if (chunk.index < 5 || chunk.index % 20 == 0) {
                            val (rms, nonzero) = audioStats(chunk.samples)
                            Log.i(
                                TAG,
                                "chunk ${chunk.index + 1}/$total [${chunk.fromMs}..${chunk.toMs}ms] " +
                                    "samples=${chunk.samples.size} rms=${"%.4f".format(rms)} " +
                                    "nonzero=${"%.2f".format(nonzero)}",
                            )
                            if (nonzero < 0.01f) {
                                Log.w(
                                    TAG,
                                    "chunk ${chunk.index + 1} audio is silent (nonzero=$nonzero) — " +
                                        "音轨选择/抽音轨/编码可能有问题",
                                )
                            }
                        }
                        val chunkCues = s.recognizeWindow(chunk.samples, chunk.fromMs, chunk.toMs)
                        cues.addAll(chunkCues)
                        onChunkCues?.invoke(chunkCues, (chunk.index + 1).toFloat() / total)
                    }
                    producer.join()
                } finally {
                    channel.cancel()
                    producer.cancel()
                }

                // 少数容器时长略短于实际音频：最后一块可能仍有输出，保持顺序即可
                cues.sortBy { it.startMs }
                onProgress(Progress("write", total, total, 1f))

                val ext = format.lowercase().ifEmpty { "srt" }
                val text = when (ext) {
                    "ass" -> buildAss(cues)
                    "vtt" -> buildVtt(cues)
                    else -> buildSrt(cues)
                }
                Result.success(TranscribeResult(text.toByteArray(Charsets.UTF_8), ext))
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

    /** 抽取/识别队列中的一块音频 */
    private data class Chunk(
        val index: Int,
        val fromMs: Long,
        val toMs: Long,
        val samples: FloatArray,
    )

    /** 音频块统计：RMS 与非零采样占比。全零/近静音说明抽音轨本身出了问题。 */
    private fun audioStats(samples: FloatArray): Pair<Float, Float> {
        if (samples.isEmpty()) return 0f to 0f
        var sumSq = 0.0
        var nonzero = 0
        for (s in samples) {
            sumSq += s.toDouble() * s.toDouble()
            if (s != 0f) nonzero++
        }
        return (Math.sqrt(sumSq / samples.size).toFloat()) to (nonzero.toFloat() / samples.size)
    }

    /**
     * 复用的转写会话：持有一个已打开的音频提取器与识别器。
     *
     * 实时字幕按窗口反复识别时复用同一会话，避免每次重新 open 媒体、重新加载模型。
     */
    inner class Session internal constructor(
        private val extractor: LibavAudioExtractor?,
        private val systemExtractor: MediaCodecAudioExtractor?,
        private val recognizer: OfflineRecognizer?,
        private val model: AiSubtitleModel,
        private val onlineConfig: OnlineAsrClient.Config?,
        val durationMs: Long,
    ) : java.lang.AutoCloseable {

        /** 前若干个窗口输出诊断日志，之后静默，避免刷屏 */
        private var debugWindowsLeft = 6

        /** Whisper 自身按 30 秒窗口建模，不再用 VAD 短切，避免破坏上下文与标点。 */
        val splitWithVad: Boolean get() = model.type != AiSubtitleModelType.WHISPER

        /** 读一块音频：优先系统解码器（libav 抽到静音时在 openSession 里切换），失败再回退 libav。 */
        fun readWindow(fromMs: Long, toMs: Long): FloatArray? {
            systemExtractor?.readWindow(fromMs, toMs)?.let { return it }
            return extractor?.readWindow(fromMs, toMs)
        }

        /** 识别一块已抽取的音频；在线模式按整块上传。 */
        suspend fun recognizeWindow(samples: FloatArray, fromMs: Long, toMs: Long): List<SubtitleCue> {
            if (samples.isEmpty() || toMs <= fromMs) return emptyList()
            val (rms, nonzero) = audioStats(samples)
            val chunkDebug = debugWindowsLeft > 0
            if (chunkDebug) debugWindowsLeft--
            if (onlineConfig != null) {
                val text = SubtitlePostProcess.normalizeText(onlineAsr.transcribe(samples, onlineConfig).getOrNull().orEmpty())
                lastChunkDiag = "rms=${fmt(rms)} nz=${fmt(nonzero)} online cues=${if (text.isEmpty()) 0 else 1}"
                return if (text.isEmpty()) emptyList() else SubtitlePostProcess.buildCuesForText(text, fromMs, toMs)
            }
            val rec = recognizer ?: return emptyList()
            val cues = mutableListOf<SubtitleCue>()
            var vadSegments = 0
            if (splitWithVad) {
                var segments = splitSpeechSegments(samples)
                vadSegments = segments.size
                // VAD 误杀兜底：整块有明显音频能量却判定“无语音”时，直接整块识别。
                // 这是“进度一直在走、字幕始终为 0”的一种主要成因。
                if (segments.isEmpty() && nonzero >= 0.02f && rms >= 0.001f) {
                    segments = listOf(0 until samples.size)
                    Log.w(TAG, "VAD 无语音但音频有能量（rms=$rms nz=$nonzero），改为整块识别")
                }
                if (chunkDebug) {
                    Log.i(TAG, "window [${fromMs}..${toMs}] vadSegments=$vadSegments")
                }
                for (segment in segments) {
                    currentCoroutineContext().ensureActive()
                    val segStartMs = fromMs + segment.first * 1000L / SAMPLE_RATE
                    val segEndMs = fromMs + segment.last * 1000L / SAMPLE_RATE
                    val result = recognizeSamples(rec, samples.copyOfRange(segment.first, segment.last))
                    val segCues = SubtitlePostProcess.buildCues(result, segStartMs, segEndMs)
                    if (chunkDebug && segCues.isEmpty() && result.text.isNotBlank()) {
                        Log.w(TAG, "segment [${segStartMs}..${segEndMs}] text dropped by post-process: '${result.text.take(40)}'")
                    }
                    cues.addAll(segCues)
                }
                // 切段后全部无文本：VAD 可能把语音切得太碎，整块再试一次
                if (cues.isEmpty() && vadSegments > 1) {
                    val result = recognizeSamples(rec, samples)
                    val whole = SubtitlePostProcess.buildCues(result, fromMs, toMs)
                    if (whole.isNotEmpty()) {
                        Log.i(TAG, "whole-chunk retry recovered ${whole.size} cues (vad=$vadSegments)")
                    }
                    cues.addAll(whole)
                }
            } else {
                // 整块识别：Whisper 自行处理长音频，避免逐句切断
                val result = recognizeSamples(rec, samples)
                cues.addAll(SubtitlePostProcess.buildCues(result, fromMs, toMs))
            }
            lastChunkDiag = "rms=${fmt(rms)} nz=${fmt(nonzero)} vad=$vadSegments cues=${cues.size}"
            return cues
        }

        override fun close() {
            runCatching { recognizer?.release() }
            runCatching { systemExtractor?.close() }
            runCatching { extractor?.close() }
        }
    }

    /** 一段音频的探测结果：RMS、非零采样占比、总采样数 */
    private data class AudioProbe(val rms: Float, val nonzero: Float, val samples: Int) {
        val hasSignal: Boolean
            get() = samples > 0 && nonzero >= 0.01f && rms >= 0.0005f

        override fun toString(): String = "rms=${fmt(rms)} nz=${fmt(nonzero)} n=$samples"
    }

    /**
     * 在 [atMs] 附近抽 3 个 1.5s 窗口；都无声时再抽查片中和片尾附近。
     * 用多个窗口是为了避免恰好落在对白间隙/安静片头而误判为“解码失败”。
     */
    private fun probeAudio(
        read: (Long, Long) -> FloatArray?,
        atMs: Long,
        durationMs: Long,
    ): AudioProbe {
        var bestRms = 0f
        var bestNonzero = 0f
        var total = 0
        val lastStart = (durationMs - 1_500L).coerceAtLeast(0L)
        val starts = longArrayOf(
            atMs + 500L,
            atMs + 2_500L,
            atMs + 4_500L,
            durationMs / 2,
            durationMs / 4 * 3,
        )
        for (start in starts) {
            val from = start.coerceIn(0L, lastStart)
            val to = (from + 1_500L).coerceAtMost(durationMs)
            if (to - from < 500L) continue
            val samples = runCatching { read(from, to) }.getOrNull() ?: continue
            if (samples.isEmpty()) continue
            total += samples.size
            val (rms, nonzero) = audioStats(samples)
            if (rms > bestRms) bestRms = rms
            if (nonzero > bestNonzero) bestNonzero = nonzero
            if (bestNonzero >= 0.01f && bestRms >= 0.0005f) break
        }
        return AudioProbe(bestRms, bestNonzero, total)
    }

    /**
     * 打开一个可复用会话（打开媒体、选择音轨、创建识别器）。
     * 调用方负责 [Session.close]。
     */
    suspend fun openSession(
        videoUri: Uri,
        modelId: String,
        onlineConfig: OnlineAsrClient.Config? = null,
        language: String = "",
        probeAtMs: Long = 0L,
    ): Result<Session> = withContext(Dispatchers.IO) {
        var extractor: LibavAudioExtractor? = null
        try {
            if (!LibavAudioExtractor.isAvailable()) {
                return@withContext Result.failure(
                    IllegalStateException(LibavAudioExtractor.unavailableMessage())
                )
            }
            val model = AiSubtitleModels.byId(modelId)
            // 在线识别不需要本地模型
            if (onlineConfig == null && !modelManager.isDownloaded(model)) {
                return@withContext Result.failure(IllegalStateException("Model not downloaded: ${model.displayName}"))
            }
            val ex = LibavAudioExtractor(context)
            extractor = ex
            if (!ex.open(videoUri, networkHeaders(videoUri))) {
                val reason = ex.lastOpenError
                ex.close()
                return@withContext Result.failure(
                    IllegalStateException(
                        "Failed to open media for audio extraction" + (reason?.let { ": $it" } ?: "")
                    )
                )
            }
            val tracks = ex.tracks()
            // 与原版一致：优先在音频轨中选择时长最长的一条
            val audioTrack = tracks.filter { it.mediaType == 1 }
                .maxByOrNull { it.durationMs }
                ?: tracks.filter { it.sampleRate > 0 }.maxByOrNull { it.durationMs }
            if (audioTrack == null) {
                ex.close()
                return@withContext Result.failure(IllegalStateException("No audio track found"))
            }
            if (!ex.selectTrack(audioTrack.index)) {
                ex.close()
                return@withContext Result.failure(IllegalStateException("Failed to select audio track"))
            }
            val durationMs = audioTrack.durationMs.takeIf { it > 0 } ?: queryDuration(videoUri)
            if (durationMs <= 0) {
                ex.close()
                return@withContext Result.failure(IllegalStateException("Cannot determine media duration"))
            }

            // 音频有效性探测：libav 抽到近静音（ffmpeg 主版本与原生库不一致时的典型表现）
            // 就切换到系统 MediaCodec 解码，避免"进度一直在走、字幕始终为 0"。
            // 网络流不做探测：每次 seek 都要走网络，探测会明显拖慢启动。
            val localSource = videoUri.scheme?.lowercase() in setOf("content", "file")
            val probeAt = probeAtMs.coerceIn(0L, (durationMs - 1L).coerceAtLeast(0L))
            val libavProbe = if (localSource) {
                probeAudio({ f, t -> ex.readWindow(f, t) }, probeAt, durationMs)
            } else {
                AudioProbe(1f, 1f, 1)
            }
            var systemExtractor: MediaCodecAudioExtractor? = null
            var systemProbe = AudioProbe(0f, 0f, 0)
            if (!libavProbe.hasSignal) {
                val mc = MediaCodecAudioExtractor(context)
                if (mc.open(videoUri)) {
                    systemProbe = probeAudio({ f, t -> mc.readWindow(f, t) }, probeAt, durationMs)
                    if (systemProbe.hasSignal ||
                        systemProbe.nonzero > libavProbe.nonzero ||
                        systemProbe.rms > libavProbe.rms
                    ) {
                        systemExtractor = mc
                    } else {
                        mc.close()
                    }
                }
                Log.w(
                    TAG,
                    "audio probe at ${probeAt}ms: libav=$libavProbe system=$systemProbe " +
                        "useSystem=${systemExtractor != null}",
                )
            }

            if (systemExtractor == null && !libavProbe.hasSignal) {
                // 两种解码器都抽不到声音：提前失败并带上具体电平，避免跑满时长却零字幕
                val detail = buildString {
                    append("libav=$libavProbe")
                    if (systemProbe.samples > 0) append("，系统解码=$systemProbe")
                }
                ex.close()
                val message = if (libavProbe.samples == 0 && systemProbe.samples == 0) {
                    "音频解码失败：读不到音频数据（$detail）"
                } else {
                    "音频解码异常：抽到的音频为静音（$detail）"
                }
                return@withContext Result.failure(IllegalStateException(message))
            }

            val recognizer = if (onlineConfig == null) createRecognizer(model, language) else null
            Result.success(Session(ex, systemExtractor, recognizer, model, onlineConfig, durationMs))
        } catch (ce: CancellationException) {
            runCatching { extractor?.close() }
            throw ce
        } catch (ce: KotlinCancellation) {
            runCatching { extractor?.close() }
            throw ce
        } catch (e: Exception) {
            runCatching { extractor?.close() }
            Log.e(TAG, "openSession failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * 分块计划：从 [startMs] 开始（支持“从当前播放位置开始生成”），
     * 普通模型 4 秒一块以降低出字幕延迟，Whisper 用 15 秒保留上下文。
     */
    private fun chunkPlan(durationMs: Long, startMs: Long, whisper: Boolean): List<LongRange> {
        if (durationMs <= 0) return emptyList()
        val chunk = if (whisper) WHISPER_CHUNK_MS else CHUNK_MS
        val plan = mutableListOf<LongRange>()
        var start = startMs.coerceIn(0L, (durationMs - 1).coerceAtLeast(0L))
        while (start < durationMs) {
            val end = (start + chunk).coerceAtMost(durationMs)
            plan.add(start until end)
            start = end
        }
        return plan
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
        language: String = "",
    ): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
        if (toMs <= fromMs) return@withContext Result.success(emptyList())
        openSession(videoUri, modelId, onlineConfig, language, fromMs).mapCatching { session ->
            session.use { s ->
                val samples = s.readWindow(fromMs, toMs) ?: error("Audio extraction failed")
                s.recognizeWindow(samples, fromMs, toMs)
            }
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

    private fun createRecognizer(model: AiSubtitleModel, language: String): OfflineRecognizer {
        val dir = AiSubtitleModels.modelDir(context, model)
        val tokensPath = if (model.type == AiSubtitleModelType.WHISPER) {
            // Whisper 的 tokens 文件名带模型前缀
            File(dir, "${model.id.substringAfter("whisper-")}-tokens.txt").absolutePath
        } else {
            File(dir, "tokens.txt").absolutePath
        }
        val numThreads = if (Runtime.getRuntime().availableProcessors() >= 6) 2 else 1
        // OfflineModelConfig 共 25 参：17 个模型配置位 + [teleSpeech, numThreads, debug, provider, modelType, tokens, modelingUnit, bpeVocab]
        // 未启用的配置位传 null 时，Java 构造器会自动归一化为空配置（JNI 要求对象非空）。
        val modelConfigObj = when (model.type) {
            AiSubtitleModelType.WHISPER -> {
                val prefix = model.id.substringAfter("whisper-")
                OfflineModelConfig(
                    null, null,
                    // Java 构造器：encoder, decoder, language, task, tailPaddings,
                    // enableTokenTimestamps, enableSegmentTimestamps
                    OfflineWhisperModelConfig(
                        File(dir, "$prefix-encoder.int8.onnx").absolutePath,
                        File(dir, "$prefix-decoder.int8.onnx").absolutePath,
                        language.ifBlank { "auto" },
                        "transcribe",
                        -1,
                        // 启用 token 级时间戳：与 Muum 的 whisper.cpp 分段时间戳同效，
                        // 让长句按标点边界修剪而不是整段均分
                        true,
                        false,
                    ),
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                    "", numThreads, false, "cpu", "whisper", tokensPath, "", ""
                )
            }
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
            // NeMo 编码器-解码器 CTC：单文件 model.onnx，对应离线 nemo_ctc 模型
            AiSubtitleModelType.NEMO_CTC -> OfflineModelConfig(
                null, null, null, null, null,
                OfflineNemoEncDecCtcModelConfig(findModelFile(dir, "model")),
                null, null, null, null, null, null, null, null, null, null, null,
                "", numThreads, false, "cpu", "nemo_ctc", tokensPath, "", ""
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

    /**
     * 识别一段语音，返回带 token 时间戳的富结果（Muum 的 NativeSegment 对应物）。
     *
     * 过滤控制标签（<|zh|><|NEUTRAL|> 等）与控制字符，保留标点用于切分。
     */
    private fun recognizeSamples(recognizer: OfflineRecognizer, samples: FloatArray): RecognitionResult {
        if (samples.size < SAMPLE_RATE / 10) return RecognitionResult("")
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            recognizer.decode(stream)
            val result = recognizer.getResult(stream)
            RecognitionResult(
                text = result.text.orEmpty(),
                tokens = result.tokens?.filter { it.isNotEmpty() }?.toList().orEmpty(),
                timestamps = result.timestamps?.toList().orEmpty(),
                event = result.event.orEmpty(),
            )
        } finally {
            stream.release()
        }
    }

    
    
    
    /**
     * Silero VAD 语音活动分段（优先），失败时回退到能量 VAD。
     * 每 512 采样送入 VAD，取回已完成的语音段，前后各留 160ms 余量。
     */
    private fun splitSpeechSegments(samples: FloatArray): List<IntRange> {
        if (samples.isEmpty()) return emptyList()
        val detector = ensureVad()
        if (detector == null) return splitByEnergy(samples)
        return runCatching {
            synchronized(vadLock) {
                val segments = mutableListOf<IntRange>()
                val padded = 2560 // 160ms
                val minSamples = 180 * SAMPLE_RATE / 1000
                detector.reset()
                var pos = 0
                while (pos < samples.size) {
                    val end = minOf(pos + VAD_WINDOW, samples.size)
                    detector.acceptWaveform(samples.copyOfRange(pos, end))
                    drainVadSegments(detector, segments, samples.size, padded, minSamples)
                    pos = end
                }
                detector.flush()
                drainVadSegments(detector, segments, samples.size, padded, minSamples)
                segments
            }
        }.getOrElse {
            android.util.Log.w("AiSubtitleTranscriber", "Silero VAD failed, fallback to energy: ${it.message}")
            splitByEnergy(samples)
        }
    }

    private fun drainVadSegments(
        detector: Vad,
        out: MutableList<IntRange>,
        totalSamples: Int,
        padded: Int,
        minSamples: Int,
    ) {
        while (!detector.empty()) {
            val segment = detector.front()
            val start = (segment.start - padded).coerceAtLeast(0)
            val stop = (segment.start + segment.samples.size + padded).coerceAtMost(totalSamples)
            if (stop - start >= minSamples) out.add(start until stop)
            detector.pop()
        }
    }

    private fun ensureVad(): Vad? = synchronized(vadLock) {
        vad ?: runCatching {
            val config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = VAD_ASSET,
                    threshold = 0.5f,
                    minSilenceDuration = 0.35f,
                    minSpeechDuration = 0.2f,
                    windowSize = VAD_WINDOW,
                    maxSpeechDuration = 10.0f,
                ),
                sampleRate = SAMPLE_RATE,
                numThreads = 1,
                provider = "cpu",
                debug = false,
            )
            Vad(context.assets, config)
        }.onFailure {
            android.util.Log.w("AiSubtitleTranscriber", "Silero VAD init failed: ${it.message}")
        }.getOrNull().also { vad = it }
    }

    /** 能量阈值分段（Silero 不可用时的回退方案）。 */
    private fun splitByEnergy(samples: FloatArray): List<IntRange> {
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

    fun buildSrt(cues: List<SubtitleCue>, startIndex: Int = 0): String = buildString {
        cues.forEachIndexed { i, cue ->
            append(startIndex + i + 1).append('\n')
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
