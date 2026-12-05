package com.viceren.tplayer.preferences

import com.viceren.tplayer.BuildConfig
import com.viceren.tplayer.preferences.preference.PreferenceStore

class AdvancedPreferences(
  preferenceStore: PreferenceStore,
) {
  val mpvConfStorageUri = preferenceStore.getString("mpv_conf_storage_location_uri")
  val mpvConf = preferenceStore.getString("mpv.conf")
  val inputConf = preferenceStore.getString("input.conf")

  val verboseLogging = preferenceStore.getBoolean("verbose_logging", BuildConfig.BUILD_TYPE != "release")

  val enabledStatisticsPage = preferenceStore.getInt("enabled_stats_page", 0)

  val enableRecentlyPlayed = preferenceStore.getBoolean("enable_recently_played", true)

  // Private Folder (P1-3)
  val privateFolderEnabled = preferenceStore.getBoolean("private_folder_enabled", false)
  val privateFolderPinHash = preferenceStore.getString("private_folder_pin_hash", "")
  val privateFolderPath = preferenceStore.getString("private_folder_path", "")
  val privateFolderTimeout = preferenceStore.getInt("private_folder_timeout", 5) // minutes

  // Font Management (P1-3)
  val fontDir = preferenceStore.getString("font_dir", "")
  val autoDownloadFonts = preferenceStore.getBoolean("auto_download_fonts", true)
  val preferredFontLanguage = preferenceStore.getString("preferred_font_language", "")

  // Plugins / Lua scripts (P2-4)
  val pluginsEnabled = preferenceStore.getBoolean("plugins_enabled", true)
  val enableBundledScripts = preferenceStore.getBoolean("enable_bundled_scripts", true)
  val scriptSearchDirs = preferenceStore.getString("script_search_dirs", "")
  val scriptOpts = preferenceStore.getString("script_opts_custom", "")
}
