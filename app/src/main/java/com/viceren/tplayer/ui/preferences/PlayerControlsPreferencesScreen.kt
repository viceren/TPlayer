package com.viceren.tplayer.ui.preferences

// import androidx.compose.material.icons.outlined.VideoLabel // No longer needed here
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.AppearancePreferences
import com.viceren.tplayer.preferences.PlayerButton
import com.viceren.tplayer.preferences.PlayerPreferences
import com.viceren.tplayer.ui.player.RepeatMode
import com.viceren.tplayer.preferences.SeekbarStyle
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference
import com.viceren.tplayer.ui.preferences.components.PlayerButtonChip
import org.koin.compose.koinInject

// Enum to identify which region we are editing
@Serializable
enum class ControlRegion {
  TOP_RIGHT,
  BOTTOM_RIGHT,
  BOTTOM_LEFT,
  PORTRAIT_BOTTOM,
}

@Serializable
object PlayerControlsPreferencesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val appearancePrefs = koinInject<AppearancePreferences>()
    val playerPrefs = koinInject<PlayerPreferences>()

    // Get the current state for all four regions
    val topRState by appearancePrefs.topRightControls.collectAsState()
    val bottomRState by appearancePrefs.bottomRightControls.collectAsState()
    val bottomLState by appearancePrefs.bottomLeftControls.collectAsState()
    val portraitBottomState by appearancePrefs.portraitBottomControls.collectAsState()

    val topRightButtons = remember(topRState) {
      appearancePrefs.parseButtons(topRState, mutableSetOf())
    }

    val bottomRightButtons = remember(bottomRState) {
      appearancePrefs.parseButtons(bottomRState, mutableSetOf())
    }

    val bottomLeftButtons = remember(bottomLState) {
      appearancePrefs.parseButtons(bottomLState, mutableSetOf())
    }

    val portraitBottomButtons = remember(portraitBottomState) {
      appearancePrefs.parseButtons(portraitBottomState, mutableSetOf())
    }

    Scaffold(
      topBar = {
        TopAppBar(
          title = { 
            Text(
              text = stringResource(id = R.string.pref_layout_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            IconButton(onClick = backstack::removeLastOrNull) {
              Icon(
                Icons.AutoMirrored.Outlined.ArrowBack, 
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
          // Landscape Controls Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.landscape_controls))
          }
          
          item {
            PreferenceCard {
              PreferenceCategoryWithEditButton(
                title = stringResource(id = R.string.pref_layout_top_right_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.TOP_RIGHT))
                },
              )
              PreferenceIconSummary(buttons = topRightButtons)
              
              PreferenceDivider()
              
              PreferenceCategoryWithEditButton(
                title = stringResource(id = R.string.pref_layout_bottom_right_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.BOTTOM_RIGHT))
                },
              )
              PreferenceIconSummary(buttons = bottomRightButtons)
              
              PreferenceDivider()
              
              PreferenceCategoryWithEditButton(
                title = stringResource(id = R.string.pref_layout_bottom_left_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.BOTTOM_LEFT))
                },
              )
              PreferenceIconSummary(buttons = bottomLeftButtons)
            }
          }
          
          // Portrait Controls Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.portrait_controls))
          }

          item {
            PreferenceCard {
            
              PreferenceCategoryWithEditButton(
                title = stringResource(id = R.string.pref_layout_portrait_bottom_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.PORTRAIT_BOTTOM))
                },
              )
              PreferenceIconSummary(buttons = portraitBottomButtons)
            }
          }
          
          // Seekbar Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.progress_bar_style))
          }

          item {
            val seekbarStyle by appearancePrefs.seekbarStyle.collectAsState()
            
            PreferenceCard {
              SeekbarStyle.entries.forEachIndexed { index, style ->
                ListItem(
                  headlineContent = {
                    Text(text = style.name)
                  },
                  trailingContent = {
                    RadioButton(
                      selected = seekbarStyle == style,
                      onClick = null
                    )
                  },
                  colors = androidx.compose.material3.ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                  ),
                  modifier = Modifier
                    .clickable { appearancePrefs.seekbarStyle.set(style) }
                )
                if (index < SeekbarStyle.entries.size - 1) {
                  PreferenceDivider()
                }
              }
            }
          }
          
          // Appearance Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.appearance_section))
          }
          
          item {
            val hidePlayerButtonsBackground by appearancePrefs.hidePlayerButtonsBackground.collectAsState()
            val playerTimeToDisappear by playerPrefs.playerTimeToDisappear.collectAsState()
            val predefinedTimeValues = listOf(500, 1000, 1500, 2000, 2500, 3000, 3500, 4000, 4500, 5000)
            val isCustomTimeValue = !predefinedTimeValues.contains(playerTimeToDisappear)
            
            var showCustomTimeDialog by remember { mutableStateOf(false) }
            var customTimeValue by remember { mutableStateOf("") }
            
            PreferenceCard {
              SwitchPreference(
                value = hidePlayerButtonsBackground,
                onValueChange = { appearancePrefs.hidePlayerButtonsBackground.set(it) },
                title = {
                  Text(
                    text = stringResource(id = R.string.pref_appearance_hide_player_buttons_background_title),
                  )
                },
                summary = {
                  Text(
                    text = stringResource(id = R.string.pref_appearance_hide_player_buttons_background_summary),
                  )
                },
              )
              
              PreferenceDivider()
              
              ListPreference(
                value = if (isCustomTimeValue) -1 else playerTimeToDisappear,
                onValueChange = { newValue ->
                  if (newValue == -1) {
                    customTimeValue = playerTimeToDisappear.toString()
                    showCustomTimeDialog = true
                  } else {
                    playerPrefs.playerTimeToDisappear.set(newValue)
                  }
                },
                values = predefinedTimeValues + listOf(-1),
                valueToText = { value ->
                  if (value == -1) {
                    AnnotatedString("Custom")
                  } else {
                    AnnotatedString("$value ms")
                  }
                },
                title = { Text(text = stringResource(R.string.pref_player_display_hide_player_control_time)) },
                summary = {
                  Text(
                    text = if (isCustomTimeValue) {
                      stringResource(R.string.custom_hide_time, playerTimeToDisappear)
                    } else {
                      "$playerTimeToDisappear ms"
                    },
                  )
                },
              )
            }
            
            if (showCustomTimeDialog) {
              AlertDialog(
                onDismissRequest = { showCustomTimeDialog = false },
                title = { Text(text = stringResource(R.string.pref_player_display_hide_player_control_time)) },
                text = {
                  Column(
                    modifier = Modifier
                      .fillMaxWidth()
                      .verticalScroll(rememberScrollState()),
                  ) {
                    Text(
                      text = stringResource(R.string.controls_hide_time_hint),
                      modifier = Modifier.padding(bottom = 8.dp),
                    )
                    OutlinedTextField(
                      value = customTimeValue,
                      onValueChange = { customTimeValue = it },
                      label = { Text(stringResource(R.string.milliseconds)) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                      modifier = Modifier.fillMaxWidth(),
                      singleLine = true,
                    )
                  }
                },
                confirmButton = {
                  TextButton(
                    onClick = {
                      val value = customTimeValue.toIntOrNull()
                      if (value != null && value in 100..1000000000000) {
                        playerPrefs.playerTimeToDisappear.set(value)
                        showCustomTimeDialog = false
                      }
                    },
                  ) {
                    Text(stringResource(R.string.generic_ok))
                  }
                },
                dismissButton = {
                  TextButton(onClick = { showCustomTimeDialog = false }) {
                    Text(stringResource(R.string.generic_cancel))
                  }
                },
              )
            }
            
            // Screenshot Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_screenshot_category))
            
            val screenshotFormat by playerPrefs.screenshotFormat.collectAsState()
            val jpegQuality by playerPrefs.screenshotJpegQuality.collectAsState()
            val pngCompression by playerPrefs.screenshotPngCompression.collectAsState()
            val webpLossless by playerPrefs.screenshotWebpLossless.collectAsState()
            val filenameTemplate by playerPrefs.screenshotFilenameTemplate.collectAsState()
            val includeSubtitlesInSnapshot by playerPrefs.includeSubtitlesInSnapshot.collectAsState()
            
            PreferenceCard {
              ListPreference(
                value = screenshotFormat,
                onValueChange = { playerPrefs.screenshotFormat.set(it) },
                values = PlayerPreferences.ScreenshotFormat.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_screenshot_format_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_screenshot_format_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
              
              PreferenceDivider()
              
              SwitchPreference(
                value = includeSubtitlesInSnapshot,
                onValueChange = { playerPrefs.includeSubtitlesInSnapshot.set(it) },
                title = { Text(stringResource(R.string.pref_screenshot_include_subtitles_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_screenshot_include_subtitles_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
              
              PreferenceDivider()
              
              // JPEG Quality (only shown when JPEG is selected)
              if (screenshotFormat == PlayerPreferences.ScreenshotFormat.JPEG) {
                SliderPreference(
                  value = jpegQuality.toFloat(),
                  onValueChange = { playerPrefs.screenshotJpegQuality.set(it.toInt()) },
                  title = { Text(stringResource(R.string.pref_screenshot_jpeg_quality_title)) },
                  valueRange = 1f..100f,
                  summary = {
                    Text(
                      "$jpegQuality",
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                  onSliderValueChange = { playerPrefs.screenshotJpegQuality.set(it.toInt()) },
                  sliderValue = jpegQuality.toFloat(),
                )
                
                PreferenceDivider()
              }
              
              // PNG Compression (only shown when PNG is selected)
              if (screenshotFormat == PlayerPreferences.ScreenshotFormat.PNG) {
                SliderPreference(
                  value = pngCompression.toFloat(),
                  onValueChange = { playerPrefs.screenshotPngCompression.set(it.toInt()) },
                  title = { Text(stringResource(R.string.pref_screenshot_png_compression_title)) },
                  valueRange = 0f..9f,
                  summary = {
                    Text(
                      "$pngCompression",
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                  onSliderValueChange = { playerPrefs.screenshotPngCompression.set(it.toInt()) },
                  sliderValue = pngCompression.toFloat(),
                )
                
                PreferenceDivider()
              }
              
              // WebP Lossless (only shown when WebP is selected)
              if (screenshotFormat == PlayerPreferences.ScreenshotFormat.WEBP) {
                SwitchPreference(
                  value = webpLossless,
                  onValueChange = { playerPrefs.screenshotWebpLossless.set(it) },
                  title = { Text(stringResource(R.string.pref_screenshot_webp_lossless_title)) },
                  summary = {
                    Text(
                      stringResource(R.string.pref_screenshot_webp_lossless_summary),
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                )
                
                PreferenceDivider()
              }
              
              // Filename Template
              TextFieldPreference(
                value = filenameTemplate,
                onValueChange = { playerPrefs.screenshotFilenameTemplate.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_screenshot_filename_template_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_screenshot_filename_template_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  Column {
                    Text(stringResource(R.string.screenshot_template))
                    TextField(
                      value,
                      onValueChange,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                },
              )
            }
            
            // Skip Intro/Outro Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_skip_intro_outro_category))
            
            val skipIntroEnabled by playerPrefs.skipIntroEnabled.collectAsState()
            val skipIntroDuration by playerPrefs.skipIntroDuration.collectAsState()
            val skipOutroEnabled by playerPrefs.skipOutroEnabled.collectAsState()
            val skipOutroDuration by playerPrefs.skipOutroDuration.collectAsState()
            val skipIntroOutroPerFolder by playerPrefs.skipIntroOutroPerFolder.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = skipIntroEnabled,
                onValueChange = { playerPrefs.skipIntroEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_skip_intro_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_skip_intro_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = skipIntroDuration.toFloat(),
                onValueChange = { playerPrefs.skipIntroDuration.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_skip_intro_duration_title)) },
                valueRange = 0f..600f,
                summary = {
                  Text(
                    "${skipIntroDuration}s",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.skipIntroDuration.set(it.toInt()) },
                sliderValue = skipIntroDuration.toFloat(),
              )

              PreferenceDivider()

              SwitchPreference(
                value = skipOutroEnabled,
                onValueChange = { playerPrefs.skipOutroEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_skip_outro_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_skip_outro_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = skipOutroDuration.toFloat(),
                onValueChange = { playerPrefs.skipOutroDuration.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_skip_outro_duration_title)) },
                valueRange = 0f..300f,
                summary = {
                  Text(
                    "${skipOutroDuration}s",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.skipOutroDuration.set(it.toInt()) },
                sliderValue = skipOutroDuration.toFloat(),
              )

              PreferenceDivider()

              SwitchPreference(
                value = skipIntroOutroPerFolder,
                onValueChange = { playerPrefs.skipIntroOutroPerFolder.set(it) },
                title = { Text(stringResource(R.string.pref_skip_intro_outro_per_folder_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_skip_intro_outro_per_folder_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // Exit Confirmation Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_exit_confirmation_category))

            val exitConfirmationEnabled by playerPrefs.exitConfirmationEnabled.collectAsState()
            val exitConfirmationOnBack by playerPrefs.exitConfirmationOnBack.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = exitConfirmationEnabled,
                onValueChange = { playerPrefs.exitConfirmationEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_exit_confirmation_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_exit_confirmation_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = exitConfirmationOnBack,
                onValueChange = { playerPrefs.exitConfirmationOnBack.set(it) },
                title = { Text(stringResource(R.string.pref_exit_confirmation_on_back_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_exit_confirmation_on_back_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // Auto-play Next Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_auto_play_next_category))

            val autoPlayNextOnUnlock by playerPrefs.autoPlayNextOnUnlock.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = autoPlayNextOnUnlock,
                onValueChange = { playerPrefs.autoPlayNextOnUnlock.set(it) },
                title = { Text(stringResource(R.string.pref_auto_play_next_on_unlock_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_play_next_on_unlock_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // Playback Enhancements Section (P1-1)
            PreferenceSectionHeader(title = stringResource(R.string.pref_playback_enhancement_category))

            val preferredAudioCodec by playerPrefs.preferredAudioCodec.collectAsState()
            val preferredSubtitleCodec by playerPrefs.preferredSubtitleCodec.collectAsState()
            val subDelayStep by playerPrefs.subDelayStep.collectAsState()
            val audioDelayStep by playerPrefs.audioDelayStep.collectAsState()
            val speedStep by playerPrefs.speedStep.collectAsState()
            val showSpeedInPercent by playerPrefs.showSpeedInPercent.collectAsState()
            val keepAspectRatio by playerPrefs.keepAspectRatio.collectAsState()
            val rotateOnOrientationChange by playerPrefs.rotateOnOrientationChange.collectAsState()
            val sleepTimerEnabled by playerPrefs.sleepTimerEnabled.collectAsState()
            val sleepTimerDuration by playerPrefs.sleepTimerDuration.collectAsState()

            PreferenceCard {
              TextFieldPreference(
                value = preferredAudioCodec,
                onValueChange = { playerPrefs.preferredAudioCodec.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_preferred_audio_codec_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_preferred_audio_codec_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                  )
                },
              )

              PreferenceDivider()

              TextFieldPreference(
                value = preferredSubtitleCodec,
                onValueChange = { playerPrefs.preferredSubtitleCodec.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_preferred_subtitle_codec_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_preferred_subtitle_codec_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = subDelayStep,
                onValueChange = { playerPrefs.subDelayStep.set(it) },
                title = { Text(stringResource(R.string.pref_sub_delay_step_title)) },
                valueRange = 0.05f..1f,
                summary = {
                  Text(
                    "${"%.2f".format(subDelayStep)}s",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.subDelayStep.set(it) },
                sliderValue = subDelayStep,
              )

              PreferenceDivider()

              SliderPreference(
                value = audioDelayStep,
                onValueChange = { playerPrefs.audioDelayStep.set(it) },
                title = { Text(stringResource(R.string.pref_audio_delay_step_title)) },
                valueRange = 0.05f..1f,
                summary = {
                  Text(
                    "${"%.2f".format(audioDelayStep)}s",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.audioDelayStep.set(it) },
                sliderValue = audioDelayStep,
              )

              PreferenceDivider()

              SliderPreference(
                value = speedStep,
                onValueChange = { playerPrefs.speedStep.set(it) },
                title = { Text(stringResource(R.string.pref_speed_step_title)) },
                valueRange = 0.05f..0.5f,
                summary = {
                  Text(
                    "${"%.2f".format(speedStep)}x",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.speedStep.set(it) },
                sliderValue = speedStep,
              )

              PreferenceDivider()

              SwitchPreference(
                value = showSpeedInPercent,
                onValueChange = { playerPrefs.showSpeedInPercent.set(it) },
                title = { Text(stringResource(R.string.pref_show_speed_in_percent_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_show_speed_in_percent_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = keepAspectRatio,
                onValueChange = { playerPrefs.keepAspectRatio.set(it) },
                title = { Text(stringResource(R.string.pref_keep_aspect_ratio_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_keep_aspect_ratio_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = rotateOnOrientationChange,
                onValueChange = { playerPrefs.rotateOnOrientationChange.set(it) },
                title = { Text(stringResource(R.string.pref_rotate_on_orientation_change_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_rotate_on_orientation_change_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = sleepTimerEnabled,
                onValueChange = { playerPrefs.sleepTimerEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_sleep_timer_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_sleep_timer_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = sleepTimerDuration.toFloat(),
                onValueChange = { playerPrefs.sleepTimerDuration.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_sleep_timer_duration_title)) },
                valueRange = 5f..180f,
                summary = {
                  Text(
                    "${sleepTimerDuration} min",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.sleepTimerDuration.set(it.toInt()) },
                sliderValue = sleepTimerDuration.toFloat(),
                enabled = sleepTimerEnabled,
              )
            }

            // Network Section (P1-2)
            PreferenceSectionHeader(title = stringResource(R.string.pref_network_category))

            val networkBufferSize by playerPrefs.networkBufferSize.collectAsState()
            val networkBufferDuration by playerPrefs.networkBufferDuration.collectAsState()
            val networkTimeout by playerPrefs.networkTimeout.collectAsState()
            val networkUserAgent by playerPrefs.networkUserAgent.collectAsState()

            PreferenceCard {
              SliderPreference(
                value = networkBufferSize.toFloat(),
                onValueChange = { playerPrefs.networkBufferSize.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_network_buffer_size_title)) },
                valueRange = 256f..16384f,
                summary = {
                  Text(
                    "${networkBufferSize} KB",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.networkBufferSize.set(it.toInt()) },
                sliderValue = networkBufferSize.toFloat(),
              )

              PreferenceDivider()

              SliderPreference(
                value = networkBufferDuration.toFloat(),
                onValueChange = { playerPrefs.networkBufferDuration.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_network_buffer_duration_title)) },
                valueRange = 1f..60f,
                summary = {
                  Text(
                    "${networkBufferDuration}s",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.networkBufferDuration.set(it.toInt()) },
                sliderValue = networkBufferDuration.toFloat(),
              )

              PreferenceDivider()

              SliderPreference(
                value = networkTimeout.toFloat(),
                onValueChange = { playerPrefs.networkTimeout.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_network_timeout_title)) },
                valueRange = 5f..120f,
                summary = {
                  Text(
                    "${networkTimeout}s",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.networkTimeout.set(it.toInt()) },
                sliderValue = networkTimeout.toFloat(),
              )

              PreferenceDivider()

              TextFieldPreference(
                value = networkUserAgent,
                onValueChange = { playerPrefs.networkUserAgent.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_network_user_agent_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_network_user_agent_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                  )
                },
              )
            }

            // Playlist Section (P1-2)
            PreferenceSectionHeader(title = stringResource(R.string.pref_playlist_category))

            val repeatMode by playerPrefs.repeatMode.collectAsState()
            val shuffleEnabled by playerPrefs.shuffleEnabled.collectAsState()
            val autoplayNext by playerPrefs.autoplayNextVideo.collectAsState()

            PreferenceCard {
              ListPreference(
                value = repeatMode,
                onValueChange = { playerPrefs.repeatMode.set(it) },
                values = RepeatMode.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_repeat_mode_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_repeat_mode_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = shuffleEnabled,
                onValueChange = { playerPrefs.shuffleEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_shuffle_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_shuffle_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = autoplayNext,
                onValueChange = { playerPrefs.autoplayNextVideo.set(it) },
                title = { Text(stringResource(R.string.pref_autoplay_next_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_autoplay_next_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // P2: Portrait Playback Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_portrait_playback_category))

            val portraitImmersiveMode by playerPrefs.portraitImmersiveMode.collectAsState()
            val portraitControlsAutoHide by playerPrefs.portraitControlsAutoHide.collectAsState()
            val portraitControlsPosition by playerPrefs.portraitControlsPosition.collectAsState()
            val portraitGestureSeekSensitivity by playerPrefs.portraitGestureSeekSensitivity.collectAsState()
            val portraitGestureVolumeSensitivity by playerPrefs.portraitGestureVolumeSensitivity.collectAsState()
            val portraitGestureBrightnessSensitivity by playerPrefs.portraitGestureBrightnessSensitivity.collectAsState()
            val portraitShowSeekTime by playerPrefs.portraitShowSeekTime.collectAsState()
            val portraitDoubleTapSeek by playerPrefs.portraitDoubleTapSeek.collectAsState()
            val portraitSwipeToDismiss by playerPrefs.portraitSwipeToDismiss.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = portraitImmersiveMode,
                onValueChange = { playerPrefs.portraitImmersiveMode.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_immersive_mode_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_portrait_immersive_mode_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = portraitControlsAutoHide,
                onValueChange = { playerPrefs.portraitControlsAutoHide.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_controls_auto_hide_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_portrait_controls_auto_hide_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                value = portraitControlsPosition,
                onValueChange = { playerPrefs.portraitControlsPosition.set(it) },
                values = PlayerPreferences.PortraitControlsPosition.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_portrait_controls_position_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_portrait_controls_position_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = portraitGestureSeekSensitivity,
                onValueChange = { playerPrefs.portraitGestureSeekSensitivity.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_gesture_seek_sensitivity_title)) },
                valueRange = 0.01f..0.2f,
                summary = {
                  Text(
                    "${"%.2f".format(portraitGestureSeekSensitivity)}",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.portraitGestureSeekSensitivity.set(it) },
                sliderValue = portraitGestureSeekSensitivity,
              )

              PreferenceDivider()

              SliderPreference(
                value = portraitGestureVolumeSensitivity,
                onValueChange = { playerPrefs.portraitGestureVolumeSensitivity.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_gesture_volume_sensitivity_title)) },
                valueRange = 0.01f..0.2f,
                summary = {
                  Text(
                    "${"%.2f".format(portraitGestureVolumeSensitivity)}",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.portraitGestureVolumeSensitivity.set(it) },
                sliderValue = portraitGestureVolumeSensitivity,
              )

              PreferenceDivider()

              SliderPreference(
                value = portraitGestureBrightnessSensitivity,
                onValueChange = { playerPrefs.portraitGestureBrightnessSensitivity.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_gesture_brightness_sensitivity_title)) },
                valueRange = 0.01f..0.2f,
                summary = {
                  Text(
                    "${"%.2f".format(portraitGestureBrightnessSensitivity)}",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { playerPrefs.portraitGestureBrightnessSensitivity.set(it) },
                sliderValue = portraitGestureBrightnessSensitivity,
              )

              PreferenceDivider()

              SwitchPreference(
                value = portraitShowSeekTime,
                onValueChange = { playerPrefs.portraitShowSeekTime.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_show_seek_time_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_portrait_show_seek_time_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = portraitDoubleTapSeek,
                onValueChange = { playerPrefs.portraitDoubleTapSeek.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_double_tap_seek_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_portrait_double_tap_seek_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = portraitSwipeToDismiss,
                onValueChange = { playerPrefs.portraitSwipeToDismiss.set(it) },
                title = { Text(stringResource(R.string.pref_portrait_swipe_to_dismiss_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_portrait_swipe_to_dismiss_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // P2: Picture-in-Picture Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_pip_category))

            val pipAutoEnterOnHome by playerPrefs.pipAutoEnterOnHome.collectAsState()
            val pipResizeEnabled by playerPrefs.pipResizeEnabled.collectAsState()
            val pipMoveEnabled by playerPrefs.pipMoveEnabled.collectAsState()
            val pipAspectRatio by playerPrefs.pipAspectRatio.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = pipAutoEnterOnHome,
                onValueChange = { playerPrefs.pipAutoEnterOnHome.set(it) },
                title = { Text(stringResource(R.string.pref_pip_auto_enter_on_home_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_pip_auto_enter_on_home_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = pipResizeEnabled,
                onValueChange = { playerPrefs.pipResizeEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_pip_resize_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_pip_resize_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = pipMoveEnabled,
                onValueChange = { playerPrefs.pipMoveEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_pip_move_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_pip_move_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                value = pipAspectRatio,
                onValueChange = { playerPrefs.pipAspectRatio.set(it) },
                values = PlayerPreferences.PipAspectRatio.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_pip_aspect_ratio_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_pip_aspect_ratio_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // P2: Cast Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_cast_category))

            val castEnabled by playerPrefs.castEnabled.collectAsState()
            val castAutoConnect by playerPrefs.castAutoConnect.collectAsState()
            val castShowControls by playerPrefs.castShowControls.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = castEnabled,
                onValueChange = { playerPrefs.castEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_cast_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_cast_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = castAutoConnect,
                onValueChange = { playerPrefs.castAutoConnect.set(it) },
                title = { Text(stringResource(R.string.pref_cast_auto_connect_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_cast_auto_connect_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = castShowControls,
                onValueChange = { playerPrefs.castShowControls.set(it) },
                title = { Text(stringResource(R.string.pref_cast_show_controls_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_cast_show_controls_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }

            // P2: Developer Options Section
            PreferenceSectionHeader(title = stringResource(R.string.pref_developer_category))

            val developerMode by playerPrefs.developerMode.collectAsState()
            val showDebugOverlay by playerPrefs.showDebugOverlay.collectAsState()
            val logLevel by playerPrefs.logLevel.collectAsState()
            val enablePerformanceMetrics by playerPrefs.enablePerformanceMetrics.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = developerMode,
                onValueChange = { playerPrefs.developerMode.set(it) },
                title = { Text(stringResource(R.string.pref_developer_mode_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_developer_mode_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = showDebugOverlay,
                onValueChange = { playerPrefs.showDebugOverlay.set(it) },
                title = { Text(stringResource(R.string.pref_show_debug_overlay_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_show_debug_overlay_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = developerMode,
              )

              PreferenceDivider()

              ListPreference(
                value = logLevel,
                onValueChange = { playerPrefs.logLevel.set(it) },
                values = PlayerPreferences.LogLevel.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_log_level_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_log_level_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = developerMode,
              )

              PreferenceDivider()

              SwitchPreference(
                value = enablePerformanceMetrics,
                onValueChange = { playerPrefs.enablePerformanceMetrics.set(it) },
                title = { Text(stringResource(R.string.pref_enable_performance_metrics_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_enable_performance_metrics_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = developerMode,
              )
            }
          }
        }
      }
    }
  }
}

  /**
   * Custom composable for the category header with an Edit button.
   */
  @Composable
  private fun PreferenceCategoryWithEditButton(
    title: String,
    onClick: () -> Unit,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
      // Apply padding to Row - minimal padding for tighter appearance
      verticalAlignment = Alignment.CenterVertically, // Align items vertically
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f), // Text takes all available space, pushing button to end
      )
      IconButton(onClick = onClick) {
        Icon(
          imageVector = Icons.Outlined.Edit,
          contentDescription = stringResource(R.string.edit_title, title),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }

  /**
   * Custom composable to show a row of icons for the summary.
   */
  @OptIn(ExperimentalLayoutApi::class)
  @Composable
  private fun PreferenceIconSummary(buttons: List<PlayerButton>) {
    FlowRow(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp), // Increased spacing
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
      if (buttons.isEmpty()) {
        Text(
          stringResource(R.string.none_label),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.outline,
        )
      } else {
        buttons.forEach { button ->
          // Use the chip in "preview mode" (no badge, enabled=true but no onClick)
          PlayerButtonChip(
            button = button,
            enabled = true,
            onClick = null, 
            badgeIcon = null,
            badgeColor = null
          )
        }
      }
    }
  }
