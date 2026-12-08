package com.viceren.tplayer.ui.preferences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.AudioChannels
import com.viceren.tplayer.preferences.AudioPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference
import org.koin.compose.koinInject

@Serializable
object AudioPreferencesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backstack = LocalBackStack.current
    val preferences = koinInject<AudioPreferences>()
    // #43 lint 清零：动态资源 ID（如 AudioChannels.title 这类 @StringRes Int）
    // 无法用 stringResource 静态取，改走 applicationContext.getString，
    // 与 AdvancedPreferencesScreen 的 appContext 模式一致。
    val appContext = context.applicationContext

    Scaffold(
      topBar = {
        TopAppBar(
          title = { 
            Text(
              text = stringResource(R.string.pref_audio),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            IconButton(onClick = backstack::removeLastOrNull) {
              Icon(
                Icons.AutoMirrored.Default.ArrowBack, 
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
              )
            }
          },
        )
      },
    ) { padding ->
      ProvideFlatPreferenceTheme {
        LazyColumn(
          modifier =
            Modifier
              .fillMaxSize()
              .padding(padding),
        ) {
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_audio))
          }
          
          item {
            PreferenceCard {
              val preferredLanguages by preferences.preferredLanguages.collectAsState()
              val preferredLanguageCode = LanguageOptions.sanitize(preferredLanguages)
              ListPreference(
                value = preferredLanguageCode,
                onValueChange = { preferences.preferredLanguages.set(it) },
                values = LanguageOptions.CODES,
                valueToText = { AnnotatedString(LanguageOptions.label(it)) },
                title = { Text(stringResource(R.string.pref_preferred_languages)) },
                summary = {
                  Text(
                    LanguageOptions.label(preferredLanguageCode),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
              
              PreferenceDivider()
              val audioPitchCorrection by preferences.audioPitchCorrection.collectAsState()
              SwitchPreference(
                value = audioPitchCorrection,
                onValueChange = { preferences.audioPitchCorrection.set(it) },
                title = { Text(stringResource(R.string.pref_audio_pitch_correction_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_audio_pitch_correction_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
              
              PreferenceDivider()
              val volumeNormalization by preferences.volumeNormalization.collectAsState()
              SwitchPreference(
                value = volumeNormalization,
                onValueChange = { preferences.volumeNormalization.set(it) },
                title = { Text(stringResource(R.string.pref_audio_volume_normalization_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_audio_volume_normalization_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
              
              PreferenceDivider()
              val automaticBackgroundPlayback by preferences.automaticBackgroundPlayback.collectAsState()
              SwitchPreference(
                value = automaticBackgroundPlayback,
                onValueChange = { preferences.automaticBackgroundPlayback.set(it) },
                title = { Text(stringResource(R.string.background_playback_title)) },
              )
              
              PreferenceDivider()
              val audioChannel by preferences.audioChannels.collectAsState()
              ListPreference(
                value = audioChannel,
                onValueChange = { preferences.audioChannels.set(it) },
                values = AudioChannels.entries,
                valueToText = { AnnotatedString(appContext.getString(it.title)) },
                title = { Text(text = stringResource(id = R.string.pref_audio_channels)) },
                summary = {
                  Text(
                    text = appContext.getString(audioChannel.title),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
              
              PreferenceDivider()
              val volumeBoostCap by preferences.volumeBoostCap.collectAsState()
              SliderPreference(
                value = volumeBoostCap.toFloat(),
                onValueChange = { preferences.volumeBoostCap.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_audio_volume_boost_cap)) },
                valueRange = 0f..200f,
                summary = {
                  Text(
                    if (volumeBoostCap == 0) {
                      stringResource(R.string.generic_disabled)
                    } else {
                      volumeBoostCap.toString()
                    },
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.volumeBoostCap.set(it.toInt()) },
                sliderValue = volumeBoostCap.toFloat(),
              )
            }
          }

          // External Audio Auto-load Section
          item {
            PreferenceCard {
              PreferenceSectionHeader(title = stringResource(R.string.pref_audio_autoload_category))
              
              PreferenceDivider()
              val autoloadMatchingAudio by preferences.autoloadMatchingAudio.collectAsState()
              SwitchPreference(
                value = autoloadMatchingAudio,
                onValueChange = { preferences.autoloadMatchingAudio.set(it) },
                title = { Text(stringResource(R.string.pref_audio_autoload_enabled_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_audio_autoload_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
              
              PreferenceDivider()
              val autoloadAllAudioInDirectory by preferences.autoloadAllAudioInDirectory.collectAsState()
              SwitchPreference(
                value = autoloadAllAudioInDirectory,
                onValueChange = { preferences.autoloadAllAudioInDirectory.set(it) },
                title = { Text(stringResource(R.string.pref_audio_autoload_all_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_audio_autoload_all_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
            }
          }
        }
      }
    }
  }
}