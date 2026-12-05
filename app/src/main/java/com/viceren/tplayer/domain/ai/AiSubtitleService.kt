package com.viceren.tplayer.domain.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.viceren.tplayer.R
import com.viceren.tplayer.ui.player.PlayerActivity
import org.koin.android.ext.android.inject
import java.io.File

/**
 * AI 语音转字幕前台服务。
 *
 * 移植自 NeoPlayer SubtitleGenerationForegroundService：
 * 分块转写全程前台通知，支持取消；完成后写入文件并通知界面加载。
 */
class AiSubtitleService : Service() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.viceren.tplayer.utils.locale.AppLocale.wrap(newBase))
    }

    companion object {
        const val ACTION_GENERATE = "com.viceren.tplayer.action.AI_SUBTITLE_GENERATE"
        const val ACTION_CANCEL = "com.viceren.tplayer.action.AI_SUBTITLE_CANCEL"
        const val EXTRA_VIDEO_URI = "extra_video_uri"
        const val EXTRA_MEDIA_TITLE = "extra_media_title"
        const val EXTRA_MODEL_ID = "extra_model_id"
        const val EXTRA_FORMAT = "extra_format"
        const val EXTRA_OUTPUT_PATH = "extra_output_path"

        private const val CHANNEL_ID = "ai_subtitles_channel"
        private const val NOTI_ID = 20261026

        /** 服务运行状态（供界面观察） */
        data class State(
            val running: Boolean = false,
            val stage: String = "",
            val progress: Float = 0f,
            val resultUri: Uri? = null,
            val error: String? = null
        )

        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state.asStateFlow()

        fun resetState() {
            _state.value = State()
        }

        /** 界面消费完成事件后清除，避免下次打开对话框重复加载同一字幕 */
        fun consumeResult() {
            if (_state.value.resultUri != null) {
                _state.value = _state.value.copy(resultUri = null)
            }
        }

        fun consumeError() {
            if (_state.value.error != null) {
                _state.value = _state.value.copy(error = null)
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val transcriber: AiSubtitleTranscriber by inject()
    private val modelManager: AiSubtitleModelManager by inject()
    private var job: Job? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.ai_sub_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.ai_sub_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            job?.cancel()
            _state.value = State()
            stopSelf()
            return START_NOT_STICKY
        }

        val uriStr = intent?.getStringExtra(EXTRA_VIDEO_URI)
        if (uriStr.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val videoUri = Uri.parse(uriStr)
        // content:// 的读权限由 startService 的 FLAG_GRANT_READ_URI_PERMISSION 自动授予
        val title = intent.getStringExtra(EXTRA_MEDIA_TITLE) ?: getString(R.string.ai_sub_default_title)
        val modelId = intent.getStringExtra(EXTRA_MODEL_ID) ?: AiSubtitleModels.DEFAULT.id
        val format = intent.getStringExtra(EXTRA_FORMAT) ?: "srt"
        val outputPath = intent.getStringExtra(EXTRA_OUTPUT_PATH)

        startForegroundCompat(getString(R.string.ai_sub_preparing), title, 0f, false)

        job?.cancel()
        resetState()
        job = scope.launch {
            _state.value = State(running = true, stage = getString(R.string.ai_sub_preparing))
            try {
                val prefs = org.koin.java.KoinJavaComponent.get<com.viceren.tplayer.preferences.SubtitlesPreferences>(
                    com.viceren.tplayer.preferences.SubtitlesPreferences::class.java,
                )
                val online = if (prefs.asrMode.get() == com.viceren.tplayer.preferences.SubtitlesPreferences.AsrMode.Online) {
                    OnlineAsrClient.Config(
                        baseUrl = prefs.onlineAsrBaseUrl.get(),
                        apiKey = prefs.onlineAsrApiKey.get(),
                        model = prefs.onlineAsrModel.get(),
                        language = prefs.onlineAsrLanguage.get(),
                    ).takeIf { it.isValid() }
                } else {
                    null
                }
                val result = transcriber.transcribe(videoUri, modelId, format, online) { progress ->
                    _state.value = State(running = true, stage = progress.stage, progress = progress.fraction)
                    updateNotification(progress)
                }
                val value = result.getOrNull()
                if (value == null) {
                    val err = result.exceptionOrNull()?.message ?: getString(R.string.ai_sub_failed)
                    fail(title, err)
                    return@launch
                }
                val outFile = if (!outputPath.isNullOrBlank()) {
                    File(outputPath)
                } else {
                    File(cacheDir, "ai_subs_${System.currentTimeMillis()}.${value.ext}")
                }
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(value.bytes)
                _state.value = State(running = false, resultUri = Uri.fromFile(outFile))
                doneNotification(title)
            } catch (e: Exception) {
                Log.e("AiSubtitleService", "generation failed", e)
                fail(title, e.message ?: getString(R.string.ai_sub_failed))
            }
        }
        return START_NOT_STICKY
    }

    private fun updateNotification(progress: AiSubtitleTranscriber.Progress) {
        val stageText = when (progress.stage) {
            "extract" -> getString(R.string.ai_sub_extracting, progress.chunkIndex, progress.chunkTotal)
            "transcribe" -> getString(R.string.ai_sub_transcribing, progress.chunkIndex, progress.chunkTotal)
            else -> getString(R.string.ai_sub_preparing)
        }
        val title = intentTitle
        startForegroundCompat(stageText, title, progress.fraction, false)
    }

    private var intentTitle: String = ""

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        // 不能在这里清空 resultUri/error：stopSelf 后界面仍需消费完成事件。
        // 新任务开始时会显式 resetState()。
        _state.value = _state.value.copy(running = false)
        super.onDestroy()
    }

    private fun startForegroundCompat(text: String, title: String, progress: Float, indeterminate: Boolean) {
        intentTitle = title
        val cancelIntent = Intent(this, AiSubtitleService::class.java).apply { action = ACTION_CANCEL }
        val pi = PendingIntent.getService(this, 0, cancelIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val activityPi = PendingIntent.getActivity(
            this, 1,
            Intent(this, PlayerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.ai_sub_channel_name))
            .setContentText("[${
                String.format(
                    "%d", (progress * 100).toInt()
                )
            }%] $text · $title")
            .setProgress(100, (progress * 100).toInt(), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(activityPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.generic_cancel), pi)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTI_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTI_ID, notification)
        }
    }

    private fun doneNotification(title: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(getString(R.string.ai_sub_done_title))
            .setContentText(getString(R.string.ai_sub_done_text, title))
            .setAutoCancel(true)
            .build()
        nm.notify(NOTI_ID + 1, notification)
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun fail(title: String, message: String) {
        _state.value = State(running = false, error = message)
        val nm = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(getString(R.string.ai_sub_failed_title))
            .setContentText("$title: $message")
            .setAutoCancel(true)
            .build()
        nm.notify(NOTI_ID + 2, notification)
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }
}