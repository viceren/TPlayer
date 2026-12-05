package com.viceren.tplayer.preferences

import com.viceren.tplayer.preferences.preference.PreferenceStore
import com.viceren.tplayer.preferences.preference.getEnum

/**
 * Backup & restore preferences (P2-6).
 *
 * Controls what a settings export contains and whether automatic backups run
 * to a user-selected folder.
 */
class BackupPreferences(
  preferenceStore: PreferenceStore,
) {
  val includePreferences = preferenceStore.getBoolean("backup_include_preferences", true)
  val includeNetworkConnections = preferenceStore.getBoolean("backup_include_network_connections", true)
  val includePlaylists = preferenceStore.getBoolean("backup_include_playlists", false)
  val includeLocalStorageEntries = preferenceStore.getBoolean("backup_include_local_storage", false)
  val includeMpvConfig = preferenceStore.getBoolean("backup_include_mpv_config", true)
  val includeTheme = preferenceStore.getBoolean("backup_include_theme", true)

  val autoBackupEnabled = preferenceStore.getBoolean("auto_backup_enabled", false)
  val autoBackupFolderUri = preferenceStore.getString("auto_backup_folder_uri", "")
  val autoBackupKeepCount = preferenceStore.getInt("auto_backup_keep_count", 5)
  val autoBackupInterval = preferenceStore.getEnum("auto_backup_interval", AutoBackupInterval.Daily)

  val lastBackupTime = preferenceStore.getLong("last_backup_time", 0L)

  /** Returns true when [nowMillis] is past the interval since the last backup. */
  fun isAutoBackupDue(nowMillis: Long): Boolean {
    if (!autoBackupEnabled.get()) return false
    if (autoBackupFolderUri.get().isBlank()) return false
    val last = lastBackupTime.get()
    if (last <= 0L) return true
    return nowMillis - last >= autoBackupInterval.get().millis
  }

  enum class AutoBackupInterval(
    val titleRes: Int,
    val millis: Long,
  ) {
    Daily(com.viceren.tplayer.R.string.pref_auto_backup_interval_daily, 24L * 60 * 60 * 1000),
    Weekly(com.viceren.tplayer.R.string.pref_auto_backup_interval_weekly, 7L * 24 * 60 * 60 * 1000),
    Monthly(com.viceren.tplayer.R.string.pref_auto_backup_interval_monthly, 30L * 24 * 60 * 60 * 1000),
  }
}
