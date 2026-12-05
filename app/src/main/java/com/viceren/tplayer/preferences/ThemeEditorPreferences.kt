package com.viceren.tplayer.preferences

import android.content.Context
import android.net.Uri
import com.viceren.tplayer.preferences.preference.PreferenceStore
import org.json.JSONObject

/**
 * Custom theme overrides (P2-5).
 *
 * Stores three optional accent colors (ARGB, stored as Long to keep sign) that
 * replace the primary / secondary / tertiary colors of the currently selected
 * [com.viceren.tplayer.ui.theme.AppTheme]. The rest of the palette (containers,
 * surfaces, outlines) is derived from those colors in `AppTheme`.
 */
class ThemeEditorPreferences(
  private val preferenceStore: PreferenceStore,
) {
  val enabled = preferenceStore.getBoolean(KEY_ENABLED, false)
  val primaryColor = preferenceStore.getLong(KEY_PRIMARY, DEFAULT_PRIMARY)
  val secondaryColor = preferenceStore.getLong(KEY_SECONDARY, DEFAULT_SECONDARY)
  val tertiaryColor = preferenceStore.getLong(KEY_TERTIARY, DEFAULT_TERTIARY)

  fun resetToDefaults() {
    enabled.set(false)
    primaryColor.set(DEFAULT_PRIMARY)
    secondaryColor.set(DEFAULT_SECONDARY)
    tertiaryColor.set(DEFAULT_TERTIARY)
  }

  suspend fun exportTo(outputUri: Uri): Result<Unit> =
    runCatching {
      val json = JSONObject().apply {
        put("version", JSON_VERSION)
        put("enabled", enabled.get())
        put("primary", primaryColor.get())
        put("secondary", secondaryColor.get())
        put("tertiary", tertiaryColor.get())
      }
      val context = appContext ?: error("Context unavailable")
      context.contentResolver.openOutputStream(outputUri)?.use { output ->
        output.write(json.toString(2).toByteArray())
      } ?: error("Failed to open output stream")
    }

  suspend fun importFrom(inputUri: Uri): Result<Unit> =
    runCatching {
      val context = appContext ?: error("Context unavailable")
      val text = context.contentResolver.openInputStream(inputUri)?.use { input ->
        input.bufferedReader().readText()
      } ?: error("Failed to open input stream")

      val json = JSONObject(text)
      primaryColor.set(json.optLong("primary", DEFAULT_PRIMARY))
      secondaryColor.set(json.optLong("secondary", DEFAULT_SECONDARY))
      tertiaryColor.set(json.optLong("tertiary", DEFAULT_TERTIARY))
      enabled.set(json.optBoolean("enabled", true))
    }

  companion object {
    private const val KEY_ENABLED = "theme_editor_enabled"
    private const val KEY_PRIMARY = "theme_editor_primary"
    private const val KEY_SECONDARY = "theme_editor_secondary"
    private const val KEY_TERTIARY = "theme_editor_tertiary"
    private const val JSON_VERSION = 1

    // Material 3 baseline accents shared with AppTheme.Default
    const val DEFAULT_PRIMARY = 0xFF6750A4L
    const val DEFAULT_SECONDARY = 0xFF625B71L
    const val DEFAULT_TERTIARY = 0xFF7D5260L

    // Set by the DI module so export/import can reach a ContentResolver
    // without pulling Android classes into the UI layer.
    internal var appContext: Context? = null
  }
}
