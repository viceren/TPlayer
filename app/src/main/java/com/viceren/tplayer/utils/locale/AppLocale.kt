package com.viceren.tplayer.utils.locale

import android.content.Context
import android.content.res.Configuration
import com.viceren.tplayer.preferences.preference.defaultSharedPreferences
import java.util.Locale

/**
 * 应用界面语言。默认简体中文；设置为空字符串表示跟随系统。
 */
object AppLocale {
  const val KEY = "ui_language"
  const val DEFAULT = "zh-CN"
  const val SYSTEM = ""

  fun languageTag(context: Context): String =
    defaultSharedPreferences(context)
      .getString(KEY, DEFAULT) ?: DEFAULT

  /** 按当前设置包装 Context，用于 attachBaseContext。 */
  fun wrap(context: Context): Context {
    val tag = languageTag(context)
    if (tag.isBlank()) return context

    val locale = Locale.forLanguageTag(tag)
    Locale.setDefault(locale)
    val configuration = Configuration(context.resources.configuration)
    configuration.setLocale(locale)
    configuration.setLayoutDirection(locale)
    return context.createConfigurationContext(configuration)
  }
}
