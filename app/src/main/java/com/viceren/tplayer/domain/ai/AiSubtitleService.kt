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

    /** 一次生成对应的原文/译文/双语成品，界面按设置选择加载哪一条 */
    data class Results(
        val original: Uri,
        val translated: Uri? = null,
        val combined: Uri? = null,
        val format: String = "srt",
        val translationIncomplete: Boolean = false,
    )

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
            // resultUri 保留为原文结果，兼容已有调用；最终加载使用 results
            val resultUri: Uri? = null,
            val results: Results? = null,
            // 翻译未完整完成时提示界面保留原文，不能静默显示“翻译成功”
            val translationWarning: String? = null,
            val error: String? = null,
            val startedAtMs: Long = 0L,
            val etaMs: Long = -1L,
            val translationEnabled: Boolean = false,
            val videoUri: String = "",
            // 当前显示的 AI 实时轨在下拉框中的 sid，用于双语模式恢复
            val liveSid: Int = -1,
            // 实际翻译成功的条数（与原文不同）；为 0 说明翻译引擎未生效
            val translatedCues: Int = 0,
            // 转写进行中但连续多块未产出字幕：大概率音轨无声/编码不支持/语种不匹配，
            // 明确提示而不是让用户看着进度条干等
            val noSpeechWarning: String? = null,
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
            if (_state.value.results != null || _state.value.resultUri != null) {
                _state.value = _state.value.copy(resultUri = null, results = null)
            }
        }

        fun consumeTranslationWarning() {
            if (_state.value.translationWarning != null) {
                _state.value = _state.value.copy(translationWarning = null)
            }
        }

        fun consumeError() {
            if (_state.value.error != null) {
                _state.value = _state.value.copy(error = null)
            }
        }

        private const val CACHE_PREFS = "ai_subtitle_cache"

        /** 成品字幕缓存键：所有会改变输出内容或容器格式的设置都必须参与签名。 */
        fun cacheKey(
            videoUri: Uri,
            modelId: String,
            language: String,
            translate: Boolean,
            targetLang: String,
            engine: String,
            format: String,
            bilingualOrder: String,
            asrMode: String,
            onlineAsrBaseUrl: String,
            onlineAsrModel: String,
        ): String = AiSubtitleCacheKey.create(
            videoUri.toString(), modelId, language, translate, targetLang,
            engine, format, bilingualOrder, asrMode, onlineAsrBaseUrl, onlineAsrModel,
        )

        private fun isUriReadable(context: Context, uri: Uri): Boolean {
            return if (uri.scheme == "file") {
                uri.path?.let { File(it).isFile } == true
            } else {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
                }.getOrDefault(false)
            }
        }

        /** 读取已缓存的三种成品；任一必需文件失效时移除整条缓存。 */
        fun cachedResults(context: Context, key: String): Results? {
            val prefs = context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(key, null) ?: return null
            val parts = raw.split('\u001f')
            if (parts.isEmpty()) return null
            fun parse(index: Int): Uri? = parts.getOrNull(index)
                ?.takeIf { it.isNotBlank() }
                ?.let(Uri::parse)
            val original = parse(0) ?: return null
            val translated = parse(1)
            val combined = parse(2)
            val format = parts.getOrNull(3)?.ifBlank { "srt" } ?: "srt"
            val incompleteTranslation = parts.getOrNull(4) == "1"
            val allValid = listOfNotNull(original, translated, combined)
                .all { isUriReadable(context, it) }
            if (!allValid) {
                prefs.edit().remove(key).apply()
                return null
            }
            return Results(original, translated, combined, format, incompleteTranslation)
        }

        fun saveCachedResults(context: Context, key: String, results: Results) {
            val value = listOf(
                results.original.toString(),
                results.translated?.toString().orEmpty(),
                results.combined?.toString().orEmpty(),
                results.format,
                if (results.translationIncomplete) "1" else "0",
            ).joinToString("\u001f")
            context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
                .edit().putString(key, value).apply()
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
            val model = AiSubtitleModels.byId(modelId)
            // 用户未指定语言时，使用已知模型语言；多语模型仍交给自动检测
            val sourceLang = language.takeUnless { it == "auto" } ?: model.sourceLanguage ?: "auto"
            val bilingualOrder = prefs.bilingualOrder.get().name
            val translationFirst =
                prefs.bilingualOrder.get() ==
                    com.viceren.tplayer.preferences.SubtitlesPreferences.BilingualOrder.TranslationFirst
            val asrMode = prefs.asrMode.get().name
            val onlineBaseUrl = prefs.onlineAsrBaseUrl.get()
            val onlineModel = prefs.onlineAsrModel.get()
            // 从中间位置开始的任务单独缓存在不同 key 上，避免命中整片结果
            val cacheKey = cacheKey(
                videoUri = videoUri,
                modelId = modelId,
                language = language,
                translate = translate,
                targetLang = targetLang,
                engine = engine,
                format = format,
                bilingualOrder = bilingualOrder,
                asrMode = asrMode,
                onlineAsrBaseUrl = onlineBaseUrl,
                onlineAsrModel = onlineModel,
            ) + if (startMs > 0L) "@${startMs / 1000L}" else ""

            // 已生成过同样的字幕：直接回填结果，避免重复转写与翻译。
            cachedResults(this@AiSubtitleService, cacheKey)?.let { cached ->
                _state.value = State(
                    stage = "done",
                    progress = 1f,
                    originalProgress = 1f,
                    translationProgress = if (translate) 1f else 0f,
                    etaMs = 0L,
                    translationEnabled = translate,
                    videoUri = uriStr,
                    resultUri = cached.original,
                    results = cached,
                    translationWarning = if (cached.translationIncomplete) {
                        getString(R.string.ai_sub_translation_incomplete)
                    } else {
                        null
                    },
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
            // 翻译成功条数：用于识别“引擎返回空串/全部失败”，避免误生成完整译文
            var translatedCueCount = 0
            var translationFailureCount = 0
            var writtenOriginal = 0
            var writtenTranslated = 0
            var writtenCombined = 0
            val startAt = System.currentTimeMillis()
            // 连续空块计数：进度在走但一块字幕都没有时，说明抽音轨/识别侧出了问题
            var emptyChunkStreak = 0
            var chunksSeen = 0

            fun pushState(overall: Float, etaMs: Long) {
                _state.value = _state.value.copy(progress = overall, etaMs = etaMs)
            }

            fun updateEta(overall: Float, originalFraction: Float = overall) {
                // ETA 以原文转写进度为基准：翻译在转写之后跟进，若把翻译进度算进去，
                // 翻译未启动时 ETA 会虚胖一倍（用户看到"剩余 9:23"却没有任何进展）。
                val base = originalFraction.takeIf { it > overall } ?: overall
                if (base < 0.02f) return
                val elapsed = System.currentTimeMillis() - startAt
                val remain = (elapsed / base * (1f - base)).toLong()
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
                        val translationResult = translationManager.translateCues(
                            cues = merged,
                            targetLang = targetLang,
                            engine = engine,
                            sourceLang = sourceLang,
                            context = batch.context,
                        )
                        val translated = translationResult.getOrNull()
                        // 单条翻译失败会返回空串；统一回退原文，避免导出空白字幕。
                        val displayCues = merged.mapIndexed { index, source ->
                            val output = translated?.getOrNull(index)?.text.orEmpty()
                            if (output.isBlank()) source else source.copy(text = output)
                        }
                        translationFailureCount += merged.indices.count { index ->
                            merged[index].text.isNotBlank() &&
                                translated?.getOrNull(index)?.text.isNullOrBlank()
                        }
                        translatedCueCount += merged.indices.count { index ->
                            val source = merged[index].text
                            val output = displayCues[index].text
                            source.isNotBlank() && output.isNotBlank() && output != source
                        }
                        allTranslated.addAll(displayCues)
                        // 写盘失败必须留痕：静默失败会让"译文 0%"但进度正常，
                        // 用户无法判断是引擎问题还是文件问题
                        runCatching {
                            appendSrt(partialTranslated, displayCues, writtenTranslated)
                            writtenTranslated += displayCues.size
                            // 双语轨：原文与译文合并成一条字幕，供播放器边生成边显示
                            val combined = merged.mapIndexed { index, cue ->
                                val translatedText = displayCues.getOrNull(index)?.text.orEmpty()
                                val text = when {
                                    translatedText.isBlank() -> cue.text
                                    // 翻译引擎不可用/未真正翻译时会回退原文，
                                    // 若译文与原文相同则只显示一行，避免"没有翻译"的重复观感
                                    translatedText == cue.text -> cue.text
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
                            translatedCues = translatedCueCount,
                            // 一旦有译文产出，说明音频/识别没问题，撤销无语音提示
                            noSpeechWarning = null,
                        )
                        updateEta(overall, _state.value.originalProgress)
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
                        updateEta(overall, p.fraction)
                        updateNotification(p, overall)
                    },
                    onChunkCues = { newCues, fraction ->
                        chunksSeen++
                        if (newCues.isNotEmpty()) {
                            emptyChunkStreak = 0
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
                        } else {
                            emptyChunkStreak++
                        }
                        if (chunksSeen % 10 == 0) {
                            Log.i(
                                "AiSubtitleService",
                                "chunk $chunksSeen: cues=${newCues.size} total=${allCues.size} " +
                                    "emptyStreak=$emptyChunkStreak elapsed=${System.currentTimeMillis() - startAt}ms",
                            )
                        }
                        // 连续 15 块（约 60 秒音频）零产出且已经不是刚起步：
                        // 大概率音轨无声/编码不支持/语种不匹配，直接给出可见提示
                        if (emptyChunkStreak >= 15 && chunksSeen >= 20 &&
                            _state.value.noSpeechWarning == null
                        ) {
                            Log.w(
                                "AiSubtitleService",
                                "no cues after $chunksSeen chunks (streak=$emptyChunkStreak) — " +
                                    "音频可能无声或不被支持",
                            )
                            // 附上最近一块的音频/识别诊断，用户截图即可看到具体原因
                            val diag = transcriber.lastChunkDiag
                            val warning = getString(R.string.ai_sub_no_speech_warning) +
                                if (diag.isNotBlank()) "（$diag）" else ""
                            _state.value = _state.value.copy(noSpeechWarning = warning)
                        }
                        val overall = if (translate) {
                            0.5f * fraction + 0.5f * _state.value.translationProgress
                        } else {
                            fraction
                        }
                        _state.value = _state.value.copy(
                            originalProgress = fraction,
                            noSpeechWarning = _state.value.noSpeechWarning?.let {
                                if (allCues.isEmpty()) it else null
                            },
                        )
                        updateEta(overall, fraction)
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

                // 一条字幕都没有：不能"成功"收场。给出具体原因，
                // 而不是生成一个空 SRT 让用户以为功能坏了。
                if (allCues.isEmpty()) {
                    val diag = transcriber.lastChunkDiag
                    val reason = getString(R.string.ai_sub_no_speech_error) +
                        if (diag.isNotBlank()) "（$diag）" else ""
                    Log.w("AiSubtitleService", "transcribe finished with 0 cues: $reason")
                    fail(title, reason)
                    return@launch
                }

                val outFile = if (!outputPath.isNullOrBlank()) {
                    File(outputPath)
                } else {
                    File(cacheDir, "ai_subs_${System.currentTimeMillis()}.${value.ext}")
                }
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(value.bytes)

                // 保存到视频同目录/下载目录，避免清缓存后丢失
                val baseName = title.substringBeforeLast('.').ifBlank { "subtitle" }
                val exportName = "$baseName.ai.${value.ext}"
                val savedUri = SubtitleExportStore.saveBesideVideo(
                    this@AiSubtitleService, videoUri, exportName, value.bytes,
                )
                val originalUri = savedUri ?: Uri.fromFile(outFile)

                // 译文与原文按同一批次顺序追加；失败条目已回退为原文，因此索引一一对应。
                val translatedCues = if (translate && translatedCueCount > 0) {
                    allCues.indices.map { index ->
                        allTranslated.getOrNull(index) ?: allCues[index]
                    }
                } else {
                    null
                }
                val combinedCues = translatedCues?.let { translated ->
                    allCues.indices.map { index ->
                        val source = allCues[index]
                        val translatedText = translated.getOrNull(index)?.text.orEmpty()
                        if (translatedText.isBlank() || translatedText == source.text) {
                            source
                        } else {
                            source.copy(
                                text = if (translationFirst) {
                                    translatedText + "\n" + source.text
                                } else {
                                    source.text + "\n" + translatedText
                                },
                            )
                        }
                    }
                }

                val translatedUri = translatedCues?.let { cues ->
                    val bytes = translationManager.serialize(cues, value.ext).toByteArray(Charsets.UTF_8)
                    val name = "$baseName.ai.$targetLang.${value.ext}"
                    SubtitleExportStore.saveBesideVideo(this@AiSubtitleService, videoUri, name, bytes)
                }
                val combinedUri = combinedCues?.let { cues ->
                    val bytes = translationManager.serialize(cues, value.ext).toByteArray(Charsets.UTF_8)
                    val name = "$baseName.ai.bilingual.${value.ext}"
                    SubtitleExportStore.saveBesideVideo(this@AiSubtitleService, videoUri, name, bytes)
                }

                val translationIncomplete = translate &&
                    (translatedCueCount == 0 || translationFailureCount > 0)
                val results = Results(
                    original = originalUri,
                    // 媒体库保存失败时仍可使用缓存目录中的临时成品
                    translated = translatedUri ?: translatedCues?.let { cues ->
                        writeCacheSubtitle("ai_translated_${System.currentTimeMillis()}.${value.ext}", cues, value.ext)
                    },
                    combined = combinedUri ?: combinedCues?.let { cues ->
                        writeCacheSubtitle("ai_bilingual_${System.currentTimeMillis()}.${value.ext}", cues, value.ext)
                    },
                    format = value.ext,
                    translationIncomplete = translationIncomplete,
                )
                saveCachedResults(this@AiSubtitleService, cacheKey, results)
                val warning = if (translationIncomplete) {
                    getString(R.string.ai_sub_translation_incomplete)
                } else {
                    null
                }
                _state.value = _state.value.copy(
                    running = false,
                    stage = "done",
                    progress = 1f,
                    originalProgress = 1f,
                    translationProgress = if (translate) 1f else 0f,
                    translatedCues = translatedCueCount,
                    etaMs = 0L,
                    resultUri = originalUri,
                    results = results,
                    translationWarning = warning,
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

    /** 媒体库保存失败时的内部缓存兜底文件。 */
    private fun writeCacheSubtitle(name: String, cues: List<SubtitleCue>, format: String): Uri {
        val file = File(cacheDir, name)
        file.writeText(translationManager.serialize(cues, format), Charsets.UTF_8)
        return Uri.fromFile(file)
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
