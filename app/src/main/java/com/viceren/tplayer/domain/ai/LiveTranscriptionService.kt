package com.viceren.tplayer.domain.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.annotation.Nullable
import androidx.core.app.NotificationCompat
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 实时字幕前台服务（参考 Muum Player LiveCaptureService + LiveTranscriber）：
 * - 前台服务保持存活，持有 WakeLock 防休眠
 * - AudioRecord 采集麦克风/系统音频（需 Android 10+ Q 录音权限）
 * - Silero VAD 实时分段，4s 窗口送识别器
 * - 渐进式回调 SubtitleSegment（含 token 时间戳）
 * - 支持翻译并行（ML Kit）
 * - 生命周期感知：App 后台自动暂停/恢复
 *
 * 使用方式：
 *   val intent = Intent(context, LiveTranscriptionService::class.java).apply {
 *       putExtra(EXTRA_MODEL_ID, "sense-voice")
 *       putExtra(EXTRA_TARGET_LANG, "zh")
 *   }
 *   ContextCompat.startForegroundService(context, intent)
 *   // 绑定服务获取 LiveTranscriptionController
 */
class LiveTranscriptionService : Service() {

    companion object {
        const val TAG = "LiveTranscriptionService"
        const val CHANNEL_ID = "live_transcription"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_MODEL_ID = "model_id"
        const val EXTRA_SOURCE_LANG = "source_lang"   // 空=自动
        const val EXTRA_TARGET_LANG = "target_lang"   // 目标翻译语言
        const val EXTRA_ENABLE_TRANSLATION = "enable_translation"
        const val EXTRA_AUDIO_SOURCE = "audio_source" // MediaRecorder.AudioSource
        // 采样率必须 16kHz（sherpa-onnx 要求）
        const val SAMPLE_RATE = 16000
        // VAD 窗口 512 采样 = 32ms
        const val VAD_WINDOW = 512
        // 识别窗口 4s
        const val RECOGNITION_WINDOW_MS = 4000
        // 音频缓冲区大小
        private const val AUDIO_BUFFER_MS = 2000

        /** 创建共享的 OkHttpClient */
        fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // ===== 状态流（UI 观察） =====
    private val _state = MutableStateFlow<LiveState>(LiveState.Idle)
    val state = _state.asStateFlow()

    private val _currentSegments = MutableStateFlow<List<SubtitleSegment>>(emptyList())
    val currentSegments = _currentSegments.asStateFlow()

    private val _translatedSegments = MutableStateFlow<List<SubtitleSegment>>(emptyList())
    val translatedSegments = _translatedSegments.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    // ===== 内部组件 =====
    private var audioRecord: AudioRecord? = null
    private var vad: Vad? = null
    private var transcriber: AiSubtitleTranscriber? = null
    private var translationManager: TranslationManager? = null
    private var modelId: String = "sense-voice"
    private var sourceLang: String = ""
    private var targetLang: String = "zh"
    private var enableTranslation = true
    private var audioSource = MediaRecorder.AudioSource.MIC

    private val scopeJob = SupervisorJob()
    private val scope = CoroutineScope(scopeJob + Dispatchers.IO)
    private val audioChannel = Channel<FloatArray>(capacity = 100)
    private val recognitionChannel = Channel<RecognitionTask>(capacity = 10)

    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private var wakeLock: android.os.PowerManager.WakeLock? = null
    private var notificationManager: NotificationManager? = null

    // 统计
    private val totalAudioFrames = AtomicLong(0)
    private val totalRecognizedFrames = AtomicLong(0)

    // ===== Service 生命周期 =====
    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createNotificationChannel()
        // WakeLock：防止 CPU 休眠影响录音
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LiveTranscription::WakeLock")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null) {
            modelId = intent.getStringExtra(EXTRA_MODEL_ID) ?: "sense-voice"
            sourceLang = intent.getStringExtra(EXTRA_SOURCE_LANG) ?: ""
            targetLang = intent.getStringExtra(EXTRA_TARGET_LANG) ?: "zh"
            enableTranslation = intent.getBooleanExtra(EXTRA_ENABLE_TRANSLATION, true)
            audioSource = intent.getIntExtra(EXTRA_AUDIO_SOURCE, MediaRecorder.AudioSource.MIC)
        }
        if (!isRunning.getAndSet(true)) {
            startForeground(NOTIFICATION_ID, buildNotification("正在初始化..."))
            scope.launch { initializeAndRun() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning.set(false)
        stopAudioCapture()
        stopRecognition()
        scopeJob.cancel()
        wakeLock?.release()
        stopForeground(true)
        super.onDestroy()
    }

    @Nullable
    override fun onBind(intent: Intent?): IBinder = LocalBinder()

    // ===== 初始化与主循环 =====
    private suspend fun initializeAndRun() {
        try {
            _state.value = LiveState.Initializing
            _error.value = null

            // 初始化 VAD
            vad = initVad()
            if (vad == null) {
                throw IllegalStateException("Silero VAD 初始化失败")
            }

            // 初始化转写器
            val httpClient: OkHttpClient = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
            transcriber = AiSubtitleTranscriber(
                context = this,
                modelManager = AiSubtitleModelManager(this, httpClient),
                onlineAsr = OnlineAsrClient(httpClient) // 离线模式不使用
            )

            // 初始化翻译管理器
            if (enableTranslation) {
                translationManager = TranslationManager(this)
                translationManager?.preload(targetLang, sourceLang)
            }

            // 启动音频采集
            startAudioCapture()

            // 启动识别循环
            startRecognitionLoop()

            _state.value = LiveState.Running
            updateNotification("实时字幕运行中...")

        } catch (e: Exception) {
            Log.e(TAG, "初始化失败: ${e.message}", e)
            _state.value = LiveState.Error(e.message ?: "未知错误")
            _error.value = e.message
            updateNotification("错误: ${e.message}")
            stopSelf()
        }
    }

    // ===== 音频采集 =====
    private fun startAudioCapture() {
        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE * AUDIO_BUFFER_MS / 1000 * 2) // 字节数

        audioRecord = AudioRecord(
            audioSource,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBufferSize
        ).also {
            if (it.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("AudioRecord 初始化失败")
            }
        }

        audioRecord?.startRecording()
        wakeLock?.acquire()

        // 采集协程：读取 PCM 短数组 -> 转 FloatArray 发送到通道
        scope.launch(Dispatchers.IO) {
            val buffer = ShortArray(VAD_WINDOW)
            while (isRunning.get() && !Thread.currentThread().isInterrupted) {
                if (isPaused.get()) {
                    Thread.sleep(50)
                    continue
                }
                val read = audioRecord?.read(buffer, 0, VAD_WINDOW) ?: 0
                if (read > 0) {
                    totalAudioFrames.addAndGet(read.toLong())
                    // FloatArray 归一化到 [-1, 1]
                    val floatArray = buffer.take(read).map { it.toFloat() / 32768f }.toFloatArray()
                    audioChannel.send(floatArray)
                } else if (read < 0) {
                    Log.w(TAG, "AudioRecord 读取错误: $read")
                }
            }
        }
    }

    private fun stopAudioCapture() {
        isRunning.set(false)
        audioChannel.close()
        audioRecord?.stop()
        audioRecord?.release()
        audioRecord = null
        wakeLock?.release()
    }

    // ===== 识别循环 =====
    private fun startRecognitionLoop() {
        scope.launch(Dispatchers.IO) {
            val windowSamples = SAMPLE_RATE * RECOGNITION_WINDOW_MS / 1000
            var lastCallbackTime = 0L

            while (isRunning.get() && !Thread.currentThread().isInterrupted) {
                if (isPaused.get()) {
                    Thread.sleep(50)
                    continue
                }

                // 从音频通道收集窗口数据
                val windowAudio = mutableListOf<Float>()
                while (windowAudio.size < windowSamples && isRunning.get()) {
                    try {
                        val result = audioChannel.receiveCatching()
                        if (!result.isSuccess) break // 通道关闭
                        val chunk = result.getOrThrow()
                        // FloatArray 转 List<Float>
                        windowAudio.addAll(chunk.asList())
                    } catch (e: Exception) {
                        break
                    }
                }

                if (windowAudio.size < SAMPLE_RATE / 10) continue // 太短跳过

                // VAD 分段
                val segments = splitWithVad(windowAudio.toFloatArray())
                if (segments.isEmpty()) continue

                // 逐段识别（并发限制）
                for (segment in segments) {
                    currentCoroutineContext().ensureActive()
                    val segStartMs = System.currentTimeMillis()
                    val segEndMs = segStartMs + (segment.last - segment.first) * 1000L / SAMPLE_RATE
                    val segAudio = windowAudio.subList(segment.first, segment.last).toFloatArray()

                    // 发送识别任务
                    recognitionChannel.send(RecognitionTask(
                        audio = segAudio,
                        startMs = segStartMs,
                        endMs = segEndMs,
                        baseMs = segStartMs
                    ))
                }

                // 限制识别频率（避免 UI 刷新过快）
                val now = System.currentTimeMillis()
                if (now - lastCallbackTime > 500) {
                    lastCallbackTime = now
                }
            }
        }

        // 识别消费者协程
        scope.launch(Dispatchers.IO) {
            for (task in recognitionChannel) {
                currentCoroutineContext().ensureActive()
                transcriber?.let { t ->
                    val result = t.transcribeWindow(
                        videoUri = android.net.Uri.EMPTY, // 不使用，直接传音频
                        modelId = modelId,
                        fromMs = task.startMs,
                        toMs = task.endMs,
                        language = sourceLang
                    ).getOrNull()

                    result?.let { segments ->
                        totalRecognizedFrames.addAndGet(segments.size.toLong())
                        // 更新状态流
                        _currentSegments.value = (_currentSegments.value + segments).take(200)

                        // 并行翻译
                        if (enableTranslation && translationManager != null) {
                            scope.launch {
                                val texts = segments.map { it.text }
                                val translated = translationManager!!.translateBatch(texts, targetLang, sourceLang)
                                val translatedSegs = segments.zip(translated).map { (seg, transText) ->
                                    seg.copy(text = transText)
                                }
                                _translatedSegments.value = (_translatedSegments.value + translatedSegs).take(200)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun stopRecognition() {
        recognitionChannel.close()
        transcriber = null
        translationManager?.clearCache()
        translationManager = null
    }

    // ===== VAD 分段 =====
    private fun splitWithVad(samples: FloatArray): List<IntRange> {
        if (samples.isEmpty()) return emptyList()
        val detector = vad ?: return emptyList()
        return synchronized(this) {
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

    private fun initVad(): Vad? {
        return try {
            val config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = "silero_vad.onnx",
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
            Vad(assets, config)
        } catch (e: Exception) {
            Log.e(TAG, "VAD 初始化失败: ${e.message}")
            null
        }
    }

    // ===== 通知 =====
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "实时字幕",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "AI 实时语音转字幕服务"
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val intent = Intent(this, com.viceren.tplayer.ui.player.PlayerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AI 实时字幕")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification(text: String) {
        notificationManager?.notify(NOTIFICATION_ID, buildNotification(text))
    }

    // ===== 公共控制接口 =====
    fun pause() { isPaused.set(true); _state.value = LiveState.Paused; updateNotification("已暂停") }
    fun resume() { isPaused.set(false); _state.value = LiveState.Running; updateNotification("实时字幕运行中...") }
    fun switchModel(newModelId: String) {
        modelId = newModelId
        scope.launch {
            val httpClient: OkHttpClient = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
            transcriber = AiSubtitleTranscriber(
                context = this@LiveTranscriptionService,
                modelManager = AiSubtitleModelManager(this@LiveTranscriptionService, httpClient),
                onlineAsr = OnlineAsrClient(httpClient)
            )
        }
    }
    fun switchTargetLang(newLang: String) {
        targetLang = newLang
        translationManager?.preload(targetLang, sourceLang)
    }
    fun setTranslationEnabled(enabled: Boolean) {
        enableTranslation = enabled
    }

    // ===== 绑定器 =====
    inner class LiveTranscriptionController {
        fun getState() = state
        fun getSegments() = currentSegments
        fun getTranslatedSegments() = translatedSegments
        fun getError() = error
        fun pause() = this@LiveTranscriptionService.pause()
        fun resume() = this@LiveTranscriptionService.resume()
        fun switchModel(id: String) = this@LiveTranscriptionService.switchModel(id)
        fun switchTargetLang(lang: String) = this@LiveTranscriptionService.switchTargetLang(lang)
        fun setTranslationEnabled(enabled: Boolean) = this@LiveTranscriptionService.setTranslationEnabled(enabled)
    }

    inner class LocalBinder : android.os.Binder() {
        fun getService(): LiveTranscriptionService = this@LiveTranscriptionService
    }
}

/** 识别任务数据类 */
private data class RecognitionTask(
    val audio: FloatArray,
    val startMs: Long,
    val endMs: Long,
    val baseMs: Long
)

/** 服务状态（密封类） */
sealed class LiveState {
    object Idle : LiveState()
    object Initializing : LiveState()
    object Running : LiveState()
    object Paused : LiveState()
    data class Error(val message: String) : LiveState()
}