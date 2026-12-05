package com.viceren.tplayer.di

import com.viceren.tplayer.database.MpvExDatabase
import com.viceren.tplayer.preferences.AdvancedPreferences
import com.viceren.tplayer.preferences.AppearancePreferences
import com.viceren.tplayer.preferences.AudioPreferences
import com.viceren.tplayer.preferences.BackupPreferences
import com.viceren.tplayer.preferences.BrowserPreferences
import com.viceren.tplayer.preferences.DecoderPreferences
import com.viceren.tplayer.preferences.FoldersPreferences
import com.viceren.tplayer.preferences.GesturePreferences
import com.viceren.tplayer.preferences.PlayerPreferences
import com.viceren.tplayer.preferences.SettingsManager
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.preferences.ThemeEditorPreferences
import com.viceren.tplayer.preferences.preference.AndroidPreferenceStore
import com.viceren.tplayer.preferences.preference.PreferenceStore
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val PreferencesModule =
  module {
    single { AndroidPreferenceStore(androidContext()) }.bind(PreferenceStore::class)

    single { AppearancePreferences(get()) }
    singleOf(::PlayerPreferences)
    singleOf(::GesturePreferences)
    singleOf(::DecoderPreferences)
    singleOf(::SubtitlesPreferences)
    singleOf(::AudioPreferences)
    singleOf(::AdvancedPreferences)
    single { BrowserPreferences(get(), androidContext()) }
    singleOf(::FoldersPreferences)
    singleOf(::BackupPreferences)
    singleOf(::SettingsManager)
    single {
      ThemeEditorPreferences(get()).also { prefs ->
        ThemeEditorPreferences.appContext = androidContext()
      }
    }
  }
