package com.viceren.tplayer.preferences

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.preference.PreferenceStore
import com.viceren.tplayer.preferences.preference.getEnum
import com.viceren.tplayer.repository.subtitle.SubtitleProvider
import com.viceren.tplayer.ui.player.controls.components.panels.SubtitlesBorderStyle

class SubtitlesPreferences(
  preferenceStore: PreferenceStore,
) {
  val preferredLanguages = preferenceStore.getString("sub_preferred_languages")
  val autoloadMatchingSubtitles = preferenceStore.getBoolean("sub_autoload_enabled", true)
  val autoloadAllSubtitlesInDirectory = preferenceStore.getBoolean("sub_autoload_all_in_directory", false)

  val fontsFolder = preferenceStore.getString("sub_fonts_folder")
  val font = preferenceStore.getString("sub_font", "")
  val fontSize = preferenceStore.getInt("sub_font_size", 55)
  val subScale = preferenceStore.getFloat("sub_scale", 1f)
  val borderSize = preferenceStore.getInt("sub_border_size", 3)
  val bold = preferenceStore.getBoolean("sub_bold", false)
  val italic = preferenceStore.getBoolean("sub_italic", false)

  val textColor = preferenceStore.getInt("sub_color_text", Color.White.toArgb())

  val borderColor = preferenceStore.getInt("sub_color_border", Color.Black.toArgb())
  val borderStyle = preferenceStore.getEnum("sub_border_style", SubtitlesBorderStyle.OutlineAndShadow)
  val shadowOffset = preferenceStore.getInt("sub_shadow_offset", 0)
  val backgroundColor = preferenceStore.getInt("sub_color_bg", Color.Transparent.toArgb())

  val justification = preferenceStore.getEnum("sub_justify", SubtitleJustification.Auto)
  val subPos = preferenceStore.getInt("sub_pos", 100)

  val overrideAssSubs = preferenceStore.getBoolean("sub_override_ass")
  val scaleByWindow = preferenceStore.getBoolean("sub_scale_by_window", true)

  val defaultSubDelay = preferenceStore.getInt("sub_default_delay")
  val defaultSubSpeed = preferenceStore.getFloat("sub_default_speed", 1f)
  
  val pickerPath = preferenceStore.getString("sub_picker_path")
  
  val subdlApiKey = preferenceStore.getString("subdl_api_key", "")
  val subtitleSaveFolder = preferenceStore.getString("sub_save_folder", "")
  val subdlLanguages = preferenceStore.getStringSet("subdl_languages", setOf("en"))
  
  val wyzieSources = preferenceStore.getStringSet("wyzie_sources", setOf("all"))
  val wyzieFormats = preferenceStore.getStringSet("wyzie_formats", setOf("srt", "ass"))
  val wyzieEncodings = preferenceStore.getStringSet("wyzie_encodings", setOf("utf-8"))
  val wyzieHearingImpaired = preferenceStore.getBoolean("wyzie_hi", false)

  // Online Subtitle Search (P1-4)
  val opensubtitlesApiKey = preferenceStore.getString("opensubtitles_api_key", "")
  val opensubtitlesUserAgent = preferenceStore.getString("opensubtitles_user_agent", "TPlayer/1.0")
  val opensubtitlesLanguages = preferenceStore.getStringSet("opensubtitles_languages", setOf("en", "zh"))
  val autoSearchOnlineSubtitles = preferenceStore.getBoolean("auto_search_online_subtitles", true)
  val maxOnlineSubtitleResults = preferenceStore.getInt("max_online_subtitle_results", 50)
  val preferredSubtitleProvider = preferenceStore.getString("preferred_subtitle_provider", SubtitleProvider.XUNLEI.name)
  // Wyzie 官方 API Key（用于 sub.wyzie.io 的 /search 端点，需 TMDb/IMDb id 才能检索）
  val wyzieApiKey = preferenceStore.getString("wyzie_api_key", "")

  // Language switching (P1-4)
  val uiLanguage = preferenceStore.getString("ui_language", "zh-CN") // 默认为简体中文，留空跟随系统

  // AI 语音转字幕（本地离线识别）
  val aiSubtitleModel = preferenceStore.getString("ai_subtitle_model", "sense-voice")
  val aiSubtitleFormat = preferenceStore.getString("ai_subtitle_format", "srt")
  // 识别语言（Whisper 需要；留空/auto 表示自动检测）
  val aiSubtitleLanguage = preferenceStore.getString("ai_subtitle_language", "auto")

  // 翻译（ML Kit / Google / Bing / 本地 GGUF 大模型）
  val translationEngine = preferenceStore.getEnum("ai_translation_engine", TranslationEngine.MlKit)
  val translationTargetLanguage = preferenceStore.getString("ai_translation_target_language", "zh")
  val autoTranslateOnImport = preferenceStore.getBoolean("ai_auto_translate_on_import", false)
  val translationBatchSize = preferenceStore.getInt("ai_translation_batch_size", 40)
  // 生成字幕时同步流式翻译
  val translateDuringGeneration = preferenceStore.getBoolean("ai_translate_during_generation", true)

  // 本地大模型（GGUF）翻译
  val llmModelPath = preferenceStore.getString("ai_llm_model_path", "")
  val llmModelName = preferenceStore.getString("ai_llm_model_name", "Hy-MT2-1.8B-1.25Bit.gguf")
  val llmContextLines = preferenceStore.getInt("ai_llm_context_lines", 3)
  val llmMaxTokens = preferenceStore.getInt("ai_llm_max_tokens", 512)
  // 默认按核心数取 (核心数 - 2)，骁龙 8 Elite（8 核）为 6 线程
  val llmThreads = preferenceStore.getInt(
    "ai_llm_threads",
    (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 8),
  )
  val llmTemperature = preferenceStore.getFloat("ai_llm_temperature", 0.2f)
  // 强制使用 CPU（部分设备 Vulkan 驱动异常时更稳定）
  val llmForceCpu = preferenceStore.getBoolean("ai_llm_force_cpu", false)

  // 双语字幕（原文 + 译文同时显示）
  // 默认开启：翻译开启时同步显示原文+译文双行（对齐 Muum Player 观感），设置页可关闭
  val bilingualSubtitlesEnabled = preferenceStore.getBoolean("bilingual_subtitles_enabled", true)
  val bilingualOrder = preferenceStore.getEnum("bilingual_order", BilingualOrder.OriginalFirst)

  // 语音识别方式：本地离线 / 在线（OpenAI 兼容，如 Groq Whisper）
  val asrMode = preferenceStore.getEnum("asr_mode", AsrMode.Local)
  val onlineAsrBaseUrl = preferenceStore.getString("online_asr_base_url", "https://api.groq.com/openai/v1")
  val onlineAsrApiKey = preferenceStore.getString("online_asr_api_key", "")
  val onlineAsrModel = preferenceStore.getString("online_asr_model", "whisper-large-v3-turbo")
  val onlineAsrLanguage = preferenceStore.getString("online_asr_language", "")

  // 实时字幕（边播边识别）
  val realtimeSubtitleEnabled = preferenceStore.getBoolean("realtime_subtitle_enabled", false)
  val realtimeSubtitleWindowSeconds = preferenceStore.getInt("realtime_subtitle_window_seconds", 10)

  enum class TranslationEngine(
    val titleRes: Int,
  ) {
    MlKit(R.string.pref_translation_engine_mlkit),
    Google(R.string.pref_translation_engine_google),
    Bing(R.string.pref_translation_engine_bing),
    Llm(R.string.pref_translation_engine_llm),
  }

  enum class BilingualOrder(val titleRes: Int) {
    OriginalFirst(R.string.pref_bilingual_original_first),
    TranslationFirst(R.string.pref_bilingual_translation_first),
  }

  enum class AsrMode(val titleRes: Int) {
    Local(R.string.pref_asr_mode_local),
    Online(R.string.pref_asr_mode_online),
  }
}

enum class SubtitleJustification(
  val value: String,
  val icon: ImageVector,
) {
  Left("left", Icons.AutoMirrored.Default.FormatAlignLeft),
  Center("center", Icons.Default.FormatAlignCenter),
  Right("right", Icons.AutoMirrored.Default.FormatAlignRight),
  Auto("auto", Icons.Default.FormatAlignJustify),
}
