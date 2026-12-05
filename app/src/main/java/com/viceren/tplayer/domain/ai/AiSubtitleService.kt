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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.viceren.tplayer.R
import com.viceren.tplayer.domain.translate.SubtitleTranslationManager
import com.viceren.tplayer.ui.player.PlayerActivity
import com.viceren.tplayer.utils.storage.SubtitleExportStore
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
        /** 从当前播放位置开始转写（毫秒），0 表示从头开始 */
        const val EXTRA_START_MS = "extra_start_ms"

        private const val CHANNEL_ID = "ai_subtitles_channel"
        private const val NOTI_ID = 20261026

        /** 单次翻译请求最多合并的字幕条数，用于摊薄大模型调用的固定开销 */
        private const val MAX_TRANSLATE_CUES = 16

        /** 服务运行状态（供界面观察） */
        data class State(
            val running: Boolean = false,
            val stage: String = "",
            val progress: Float = 0f,
            val originalProgress: Float = 0f,
            val translationProgress: Float = 0f,
            val partialFile: File? = null,
            val translatedFile: File? = null,
            val combinedFile: File? = null,
            val resultUri: Uri? = null,
            val error: String? = null,
            val startedAtMs: Long = 0L,
            val etaMs: Long = -1L,
            val translationEnabled: Boolean = false,
            val videoUri: String = "",
            // 当前显示的 AI 实时轨在下拉框中的 sid，用于双语模式恢复
            val liveSid: Int = -1,
            // 临时字幕轨是否已添加过。面板会随控制区反复销毁重建，
            // 这个状态必须持久化，否则每次重建都会重复 sub-add 导致轨道错乱。
            val liveTrackAdded: Boolean = false,
        )

        /** 实时面板添加字幕轨后记录 sid，供双语模式切换主/次轨 */
        fun updateLiveSid(sid: Int) {
            if (_state.value.liveSid != sid) {
                _state.value = _state.value.copy(liveSid = sid)
            }
        }

        /** 记录临时字幕轨已添加，避免面板重建后重复添加 */
        fun markLiveTrackAdded() {
            if (!_state.value.liveTrackAdded) {
                _state.value = _state.value.copy(liveTrackAdded = true)
            }
        }

        /** 轨道被移除后重置记录 */
        fun clearLiveTrackAdded() {
            if (_state.value.liveTrackAdded) {
                _state.value = _state.value.copy(liveTrackAdded = false)
            }
        }

        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state.asStateFlow()

        fun resetState() {
            // 保留临时轨标记：MPV 里的轨还在，清掉会导致下次重复添加
            val keepAdded = _state.value.liveTrackAdded
            val keepSid = _state.value.liveSid
            _state.value = State(liveTrackAdded = keepAdded, liveSid = keepSid)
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

        private const val CACHE_PREFS = "ai_subtitle_cache"

        /** 成品字幕缓存键：媒体 + 模型 + 语言 + 翻译设置，任一变化都重新生成。 */
        fun cacheKey(
            videoUri: Uri,
            modelId: String,
            language: String,
            translate: Boolean,
            targetLang: String,
        ): String = "$videoUri|$modelId|$language|$translate|$targetLang".hashCode().toString()

        /** 读取已缓存的成品字幕；文件已失效时自动移除记录。 */
        fun cachedResultUri(context: Context, key: String): Uri? {
            val prefs = context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(key, null) ?: return null
            val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
            val valid = if (uri.scheme == "file") {
                uri.path?.let { File(it).isFile } == true
            } else {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
                }.getOrDefault(false)
            }
            if (!valid) {
                prefs.edit().remove(key).apply()
                return null
            }
            return uri
        }

        fun saveCachedResult(context: Context, key: String, uri: Uri) {
            context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
                .edit().putString(key, uri.toString()).apply()
        }
    }

    /** 待翻译的一批 cue + 上下文 + 当前原文进度（由转写线程投递、翻译线程消费） */
    private data class CueBatch(
        val cues: List<SubtitleCue>,
        val context: List<String>,
        val fraction: Float,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val transcriber: AiSubtitleTranscriber by inject()
    private val modelManager: AiSubtitleModelManager by inject()
    private val translationManager: SubtitleTranslationManager by inject()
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
        val startMs = intent.getLongExtra(EXTRA_START_MS, 0L).coerceAtLeast(0L)

        startForegroundCompat(getString(R.string.ai_sub_preparing), title, 0f, false)

        job?.cancel()
        resetState()
        job = scope.launch {
            val prefs = org.koin.java.KoinJavaComponent.get<com.viceren.tplayer.preferences.SubtitlesPreferences>(
                com.viceren.tplayer.preferences.SubtitlesPreferences::class.java,
            )
            val language = prefs.aiSubtitleLanguage.get().let {
                if (it.isBlank() || it.equals("auto", true)) "auto" else it
            }
            val translate = prefs.translateDuringGeneration.get()
            val targetLang = prefs.translationTargetLanguage.get()
            val engine = prefs.translationEngine.get().name
            val sourceLang = if (language == "auto") "auto" else language
            val translationFirst =
                prefs.bilingualOrder.get() ==
                    com.viceren.tplayer.preferences.SubtitlesPreferences.BilingualOrder.TranslationFirst
            // 从中间位置开始的任务单独缓存在不同 key 上，避免命中整片结果
            val cacheKey = cacheKey(videoUri, modelId, language, translate, targetLang) +
                if (startMs > 0L) "@${startMs / 1000L}" else ""

            // 已生成过同样的字幕：直接回填结果，避免重复转写与翻译。
            cachedResultUri(this@AiSubtitleService, cacheKey)?.let { cached ->
                _state.value = State(
                    stage = "done",
                    progress = 1f,
                    originalProgress = 1f,
                    translationProgress = if (translate) 1f else 0f,
                    etaMs = 0L,
                    translationEnabled = translate,
                    videoUri = uriStr,
                    resultUri = cached,
                )
                doneNotification(title)
                return@launch
            }

            val key = videoUri.toString().hashCode()
            val partialOriginal = File(cacheDir, "ai_partial_${key}.orig.srt")
            val partialTranslated = File(cacheDir, "ai_partial_${key}.trans.srt")
            val partialCombined = File(cacheDir, "ai_partial_${key}.both.srt")
            partialOriginal.delete()
            partialTranslated.delete()
            partialCombined.delete()

            val allCues = mutableListOf<SubtitleCue>()
            val allTranslated = mutableListOf<SubtitleCue>()
            var writtenOriginal = 0
            var writtenTranslated = 0
            var writtenCombined = 0
            val startAt = System.currentTimeMillis()

            fun pushState(overall: Float, etaMs: Long) {
                _state.value = _state.value.copy(progress = overall, etaMs = etaMs)
            }

            fun updateEta(overall: Float) {
                if (overall < 0.02f) return
                val elapsed = System.currentTimeMillis() - startAt
                val remain = (elapsed / overall * (1f - overall)).toLong()
                pushState(overall, remain.coerceAtLeast(0L))
            }

            // 翻译独立消费：转写只负责产出 cue，翻译慢时也不会阻塞识别。
            val translationChannel = if (translate) Channel<CueBatch>(Channel.UNLIMITED) else null
            val translationJob = translationChannel?.let { channel ->
                launch(Dispatchers.Default) {
                    for (batch in channel) {
                        // 短句单独翻译时，模型调用的固定开销（prompt 处理、KV 检查）占比过高，
                        // 跟不上播放。译文队列有积压时合并多批一起翻译，翻译速度才能明显快于播放，
                        // 做到“提前翻译完”。
                        val merged = batch.cues.toMutableList()
                        var lastFraction = batch.fraction
                        while (merged.size < MAX_TRANSLATE_CUES) {
                            val next = channel.tryReceive().getOrNull() ?: break
                            merged += next.cues
                            lastFraction = next.fraction
                        }
                        val translated = translationManager.translateCues(
                            cues = merged,
                            targetLang = targetLang,
                            engine = engine,
                            sourceLang = sourceLang,
                            context = batch.context,
                        ).getOrDefault(merged)
                        allTranslated.addAll(translated)
                        runCatching {
                            appendSrt(partialTranslated, translated, writtenTranslated)
                            writtenTranslated += translated.size
                            // 双语轨：原文与译文合并成一条字幕，供播放器边生成边显示
                            val combined = merged.mapIndexed { index, cue ->
                                val translatedText = translated.getOrNull(index)?.text.orEmpty()
                                val text = when {
                                    translatedText.isBlank() -> cue.text
                                    translationFirst -> translatedText + "\n" + cue.text
                                    else -> cue.text + "\n" + translatedText
                                }
                                SubtitleCue(cue.startMs, cue.endMs, text)
                            }
                            appendSrt(partialCombined, combined, writtenCombined)
                            writtenCombined += combined.size
                        }
                        val overall = 0.5f * _state.value.originalProgress + 0.5f * lastFraction
                        _state.value = _state.value.copy(
                            translatedFile = partialTranslated,
                            combinedFile = partialCombined,
                            translationProgress = lastFraction,
                        )
                        updateEta(overall)
                    }
                }
            }

            _state.value = State(
                running = true,
                stage = getString(R.string.ai_sub_preparing),
                startedAtMs = startAt,
                translationEnabled = translate,
                videoUri = uriStr,
                partialFile = partialOriginal,
                translatedFile = if (translate) partialTranslated else null,
                combinedFile = if (translate) partialCombined else null,
            )
            try {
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

                val result = transcriber.transcribe(
                    videoUri = videoUri,
                    modelId = modelId,
                    format = format,
                    onlineConfig = online,
                    language = language,
                    startMs = startMs,
                    onProgress = { p ->
                        _state.value = _state.value.copy(
                            stage = p.stage,
                            originalProgress = p.fraction,
                        )
                        val overall = if (translate) {
                            0.5f * p.fraction + 0.5f * _state.value.translationProgress
                        } else {
                            p.fraction
                        }
                        updateEta(overall)
                        updateNotification(p, overall)
                    },
                    onChunkCues = { newCues, fraction ->
                        if (newCues.isNotEmpty()) {
                            // 上下文取本批之前的最后 3 条，保持翻译连贯
                            val context = allCues.takeLast(3).map { it.text }
                            allCues.addAll(newCues)
                            runCatching {
                                partialOriginal.parentFile?.mkdirs()
                                // 追加写入，避免每块都全量重写字幕文件
                                appendSrt(partialOriginal, newCues, writtenOriginal)
                                writtenOriginal += newCues.size
                            }
                            translationChannel?.trySend(CueBatch(newCues, context, fraction))
                        }
                        val overall = if (translate) {
                            0.5f * fraction + 0.5f * _state.value.translationProgress
                        } else {
                            fraction
                        }
                        _state.value = _state.value.copy(originalProgress = fraction)
                        updateEta(overall)
                    },
                )
                val value = result.getOrNull()
                if (value == null) {
                    translationChannel?.close()
                    translationJob?.cancel()
                    val err = result.exceptionOrNull()?.message ?: getString(R.string.ai_sub_failed)
                    fail(title, err)
                    return@launch
                }
                // 等翻译把剩余批次处理完，保证最终译文文件完整
                translationChannel?.close()
                translationJob?.join()

                val outFile = if (!outputPath.isNullOrBlank()) {
                    File(outputPath)
                } else {
                    File(cacheDir, "ai_subs_${System.currentTimeMillis()}.${value.ext}")
                }
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(value.bytes)

                // 保存到视频同目录/下载目录，避免清缓存后丢失
                val exportName = "${title.substringBeforeLast('.').ifBlank { "subtitle" }}.ai.${value.ext}"
                val savedUri = SubtitleExportStore.saveBesideVideo(
                    this@AiSubtitleService, videoUri, exportName, value.bytes,
                )
                if (translate && allTranslated.isNotEmpty()) {
                    val translatedName = "${title.substringBeforeLast('.').ifBlank { "subtitle" }}.ai.$targetLang.${value.ext}"
                    SubtitleExportStore.saveBesideVideo(
                        this@AiSubtitleService,
                        videoUri,
                        translatedName,
                        translationManager.buildSrt(allTranslated).toByteArray(),
                    )
                }
                val resultUri = savedUri ?: Uri.fromFile(outFile)
                saveCachedResult(this@AiSubtitleService, cacheKey, resultUri)
                _state.value = _state.value.copy(
                    running = false,
                    stage = "done",
                    progress = 1f,
                    originalProgress = 1f,
                    translationProgress = if (translate) 1f else 0f,
                    etaMs = 0L,
                    resultUri = resultUri,
                )
                doneNotification(title)
            } catch (e: Exception) {
                translationChannel?.close()
                translationJob?.cancel()
                Log.e("AiSubtitleService", "generation failed", e)
                fail(title, e.message ?: getString(R.string.ai_sub_failed))
            }
        }
        return START_NOT_STICKY
    }

    /** 追加写入 SRT：从 firstIndex+1 开始编号，保留已有内容。 */
    private fun appendSrt(file: File, cues: List<SubtitleCue>, firstIndex: Int) {
        if (cues.isEmpty()) return
        file.parentFile?.mkdirs()
        val text = buildString(cues.size * 80) {
            cues.forEachIndexed { index, cue ->
                append(firstIndex + index + 1).append('\n')
                append(tsSrt(cue.startMs)).append(" --> ").append(tsSrt(cue.endMs)).append('\n')
                append(cue.text).append("\n\n")
            }
        }
        file.appendText(text)
    }

    private fun tsSrt(ms: Long): String = String.format(
        java.util.Locale.US,
        "%02d:%02d:%02d,%03d",
        ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, ms % 1000,
    )

    private fun updateNotification(progress: AiSubtitleTranscriber.Progress, overall: Float = progress.fraction) {
        val stageText = when (progress.stage) {
            "extract" -> getString(R.string.ai_sub_extracting, progress.chunkIndex, progress.chunkTotal)
            "transcribe" -> getString(R.string.ai_sub_transcribing, progress.chunkIndex, progress.chunkTotal)
            else -> getString(R.string.ai_sub_preparing)
        }
        val title = intentTitle
        startForegroundCompat(stageText, title, overall, false)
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