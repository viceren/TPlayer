package com.viceren.tplayer.ui.preferences

/**
 * 设置页语言下拉选项（ISO 639-1/639-2 兼容）。
 */
object LanguageOptions {
  val LABELS: Map<String, String> = linkedMapOf(
    "zh" to "中文（简体）",
    "zh-TW" to "中文（繁体）",
    "yue" to "粤语",
    "en" to "英语",
    "ja" to "日语",
    "ko" to "韩语",
    "fr" to "法语",
    "de" to "德语",
    "es" to "西班牙语",
    "ru" to "俄语",
    "pt" to "葡萄牙语",
    "it" to "意大利语",
    "ar" to "阿拉伯语",
    "hi" to "印地语",
    "th" to "泰语",
    "vi" to "越南语",
    "tr" to "土耳其语",
    "id" to "印度尼西亚语",
    "ms" to "马来语",
    "nl" to "荷兰语",
    "pl" to "波兰语",
    "sv" to "瑞典语",
    "uk" to "乌克兰语",
  )

  /** 空字符串表示自动（使用视频默认）。 */
  val CODES: List<String> = listOf("") + LABELS.keys

  fun label(code: String): String = when {
    code.isBlank() -> "自动（使用视频默认）"
    else -> LABELS[code] ?: code
  }

  /** 将历史值（可能是逗号分隔或三字母代码）兼容为下拉列表中的值。 */
  fun sanitize(stored: String): String {
    val first = stored.substringBefore(',').trim()
    val normalized = when (first.lowercase()) {
      "chi", "zho" -> "zh"
      "eng" -> "en"
      "jpn" -> "ja"
      "kor" -> "ko"
      "fre", "fra" -> "fr"
      "ger", "deu" -> "de"
      "spa" -> "es"
      "rus" -> "ru"
      "por" -> "pt"
      "ita" -> "it"
      "ara" -> "ar"
      "hin" -> "hi"
      "tha" -> "th"
      "vie" -> "vi"
      "tur" -> "tr"
      "ind" -> "id"
      "may", "msa" -> "ms"
      else -> first
    }
    return if (normalized in LABELS) normalized else ""
  }
}
