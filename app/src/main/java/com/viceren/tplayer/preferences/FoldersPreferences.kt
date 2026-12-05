package com.viceren.tplayer.preferences

import com.viceren.tplayer.preferences.preference.PreferenceStore

/**
 * Preferences for folder management
 */
class FoldersPreferences(
  preferenceStore: PreferenceStore,
) {
  // Set of folder paths that should be hidden from the folder list
  val blacklistedFolders = preferenceStore.getStringSet("blacklisted_folders", emptySet())

  // Set of folder paths allowed by whitelist mode
  val whitelistedFolders = preferenceStore.getStringSet("whitelisted_folders", emptySet())
}
