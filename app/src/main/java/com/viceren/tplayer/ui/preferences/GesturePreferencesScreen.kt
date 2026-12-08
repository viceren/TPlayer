package com.viceren.tplayer.ui.preferences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.GesturePreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.player.CustomKeyCodes
import com.viceren.tplayer.ui.player.SingleActionGesture
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.FooterPreference
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference
import org.koin.compose.koinInject

@Serializable
object GesturePreferencesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val preferences = koinInject<GesturePreferences>()
    val context = LocalContext.current
    // #43 lint 清零：动态资源 ID 的读取改走 applicationContext.getString
    val appContext = context.applicationContext
    val backstack = LocalBackStack.current
    val useSingleTapForCenter by preferences.useSingleTapForCenter.collectAsState()

    var showCustomSeekDialog by remember { mutableStateOf(false) }
    var customSeekValue by remember { mutableStateOf("") }

    Scaffold(
      topBar = {
        TopAppBar(
          title = { 
            Text(
              text = stringResource(R.string.pref_gesture),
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
            PreferenceSectionHeader(title = stringResource(R.string.pref_gesture_double_tap_title))
          }
          
          item {
            PreferenceCard {
          val doubleTapSeekDuration by preferences.doubleTapToSeekDuration.collectAsState()
          val predefinedValues = listOf(3, 5, 10, 15, 20, 25, 30)
          val isCustomValue = !predefinedValues.contains(doubleTapSeekDuration)

          ListPreference(
            value = if (isCustomValue) -1 else doubleTapSeekDuration,
            onValueChange = { newValue ->
              if (newValue == -1) {
                customSeekValue = doubleTapSeekDuration.toString()
                showCustomSeekDialog = true
              } else {
                preferences.doubleTapToSeekDuration.set(newValue)
              }
            },
            values = predefinedValues + listOf(-1),
            valueToText = { value ->
              if (value == -1) {
                AnnotatedString("Custom")
              } else {
                AnnotatedString("${value}s")
              }
            },
            title = { Text(text = stringResource(id = R.string.pref_player_double_tap_seek_duration)) },
            summary = {
              Text(
                text = if (isCustomValue) {
                  "Custom (${doubleTapSeekDuration}s)"
                } else {
                  "${doubleTapSeekDuration}s"
                },
                color = MaterialTheme.colorScheme.outline,
              )
            },
          )
          
          PreferenceDivider()

          if (showCustomSeekDialog) {
            AlertDialog(
              onDismissRequest = { showCustomSeekDialog = false },
              title = { Text(text = stringResource(id = R.string.pref_player_double_tap_seek_duration)) },
              text = {
                Column {
                  Text(
                    text = stringResource(R.string.gesture_custom_seek_hint),
                    modifier = Modifier.padding(bottom = 8.dp),
                  )
                  OutlinedTextField(
                    value = customSeekValue,
                    onValueChange = { customSeekValue = it },
                    label = { Text(stringResource(R.string.seconds)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                  )
                }
              },
              confirmButton = {
                TextButton(
                  onClick = {
                    val value = customSeekValue.toIntOrNull()
                    if (value != null && value in 1..120) {
                      preferences.doubleTapToSeekDuration.set(value)
                      showCustomSeekDialog = false
                    }
                  },
                ) {
                  Text(stringResource(R.string.generic_ok))
                }
              },
              dismissButton = {
                TextButton(onClick = { showCustomSeekDialog = false }) {
                  Text(stringResource(R.string.generic_cancel))
                }
              },
            )
          }

          val doubleTapSeekAreaWidth by preferences.doubleTapSeekAreaWidth.collectAsState()
          val seekAreaValues = listOf(20, 25, 30, 35, 40, 45)

          ListPreference(
            value = doubleTapSeekAreaWidth,
            onValueChange = { preferences.doubleTapSeekAreaWidth.set(it) },
            values = seekAreaValues,
            valueToText = { AnnotatedString("${it}%") },
            title = { Text(text = stringResource(R.string.gesture_double_tap_seek_area_width)) },
            summary = {
              Text(
                text = stringResource(R.string.gesture_double_tap_seek_area_current, doubleTapSeekAreaWidth),
                color = MaterialTheme.colorScheme.outline,
              )
            },
          )
          
          PreferenceDivider()

          val leftDoubleTap by preferences.leftSingleActionGesture.collectAsState()
          ListPreference(
            value = leftDoubleTap,
            onValueChange = { preferences.leftSingleActionGesture.set(it) },
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
            title = { Text(text = stringResource(R.string.pref_gesture_double_tap_left_title)) },
            summary = { Text(
              text = stringResource(leftDoubleTap.titleRes),
              color = MaterialTheme.colorScheme.outline,
            ) },
          )
          
          PreferenceDivider()

          val centerDoubleTap by preferences.centerSingleActionGesture.collectAsState()
          ListPreference(
            value = centerDoubleTap,
            onValueChange = { preferences.centerSingleActionGesture.set(it) },
            values =
              listOf(
                SingleActionGesture.None,
                SingleActionGesture.PlayPause,
                SingleActionGesture.Custom,
              ),
            valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
            title = {
              Text(
                text =
                  stringResource(
                    if (useSingleTapForCenter) R.string.pref_gesture_single_tap_center_title else R.string.pref_gesture_double_tap_center_title,
                  ),
              )
            },
            summary = { Text(
              text = stringResource(centerDoubleTap.titleRes),
              color = MaterialTheme.colorScheme.outline,
            ) },
          )
          
          PreferenceDivider()

          val rightDoubleTap by preferences.rightSingleActionGesture.collectAsState()
          ListPreference(
            value = rightDoubleTap,
            onValueChange = { preferences.rightSingleActionGesture.set(it) },
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
            title = { Text(text = stringResource(R.string.pref_gesture_double_tap_right_title)) },
            summary = { Text(
              text = stringResource(rightDoubleTap.titleRes),
              color = MaterialTheme.colorScheme.outline,
            ) },
          )
          
          PreferenceDivider()

          val useSingleTapForCenter by preferences.useSingleTapForCenter.collectAsState()
          SwitchPreference(
            value = useSingleTapForCenter,
            onValueChange = { preferences.useSingleTapForCenter.set(it) },
            title = {
              Text(
                text = stringResource(id = R.string.pref_gesture_use_single_tap_for_center_title),
              )
            },
            summary = {
              Text(
                text = stringResource(id = R.string.pref_gesture_use_single_tap_for_center_summary),
                color = MaterialTheme.colorScheme.outline,
              )
            },
          )

          val doubleTapKeyCodes =
            listOf(
              CustomKeyCodes.DoubleTapLeft,
              CustomKeyCodes.DoubleTapCenter,
              CustomKeyCodes.DoubleTapRight,
            ).map { it.keyCode }.toImmutableList()
          FooterPreference(
            summary = {
              var annotatedString =
                buildAnnotatedString {
                  append(stringResource(R.string.pref_gesture_double_tap_custom_info))
                }

              doubleTapKeyCodes.forEach { keyCode ->
                annotatedString =
                  buildAnnotatedString {
                    val startIndex = annotatedString.indexOf(keyCode)
                    val endIndex = startIndex + keyCode.length
                    append(annotatedString)
                    addStyle(
                      style = SpanStyle(fontWeight = FontWeight.Bold),
                      start = startIndex,
                      end = endIndex,
                    )
                  }
              }

              Text(
                text = annotatedString,
                color = MaterialTheme.colorScheme.outline,
              )
            },
          )
            }
          }
          
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_gesture_media_title))
          }
          
          item {
            PreferenceCard {
          val mediaPreviousGesture by preferences.mediaPreviousGesture.collectAsState()
          ListPreference(
            value = mediaPreviousGesture,
            onValueChange = { preferences.mediaPreviousGesture.set(it) },
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
            title = { Text(text = stringResource(R.string.pref_gesture_media_previous)) },
            summary = { Text(
              text = stringResource(mediaPreviousGesture.titleRes),
              color = MaterialTheme.colorScheme.outline,
            ) },
          )
          
          PreferenceDivider()
          val mediaPlayGesture by preferences.mediaPlayGesture.collectAsState()
          ListPreference(
            value = mediaPlayGesture,
            onValueChange = { preferences.mediaPlayGesture.set(it) },
            values =
              listOf(
                SingleActionGesture.None,
                SingleActionGesture.PlayPause,
                SingleActionGesture.Custom,
              ),
            valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
            title = { Text(text = stringResource(R.string.pref_gesture_media_play)) },
            summary = { Text(
              text = stringResource(mediaPlayGesture.titleRes),
              color = MaterialTheme.colorScheme.outline,
            ) },
          )
          
          PreferenceDivider()
          val mediaNextGesture by preferences.mediaNextGesture.collectAsState()
          ListPreference(
            value = mediaNextGesture,
            onValueChange = { preferences.mediaNextGesture.set(it) },
            values = SingleActionGesture.entries,
            valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
            title = { Text(text = stringResource(R.string.pref_gesture_media_next)) },
            summary = { Text(
              text = stringResource(mediaNextGesture.titleRes),
              color = MaterialTheme.colorScheme.outline,
            ) },
          )

          val mediaKeyCodes =
            listOf(
              CustomKeyCodes.MediaPrevious,
              CustomKeyCodes.MediaPlay,
              CustomKeyCodes.MediaNext,
            ).map { it.keyCode }.toImmutableList()
          FooterPreference(
            summary = {
              var annotatedString =
                buildAnnotatedString {
                  append(stringResource(R.string.pref_gesture_media_custom_info))
                }

              mediaKeyCodes.forEach { keyCode ->
                annotatedString =
                  buildAnnotatedString {
                    val startIndex = annotatedString.indexOf(keyCode)
                    val endIndex = startIndex + keyCode.length
                    append(annotatedString)
                    addStyle(
                      style = SpanStyle(fontWeight = FontWeight.Bold),
                      start = startIndex,
                      end = endIndex,
                    )
                  }
              }

              Text(
                text = annotatedString,
                color = MaterialTheme.colorScheme.outline,
              )
            },
          )
            }
          }

          // Gesture Details Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_gesture_details_category))
          }

          item {
            val verticalSliderWidth by preferences.verticalSliderWidth.collectAsState()
            val showSeekTime by preferences.showSeekTime.collectAsState()
            val doubleTapLeftAreaAction by preferences.doubleTapLeftAreaAction.collectAsState()
            val doubleTapRightAreaAction by preferences.doubleTapRightAreaAction.collectAsState()
            val swipeToDismissEnabled by preferences.swipeToDismissEnabled.collectAsState()
            val pinchToZoomEnabled by preferences.pinchToZoomEnabled.collectAsState()

            PreferenceCard {
              SliderPreference(
                value = verticalSliderWidth.toFloat(),
                onValueChange = { preferences.verticalSliderWidth.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_gesture_vertical_slider_width_title)) },
                valueRange = 20f..120f,
                summary = {
                  Text(
                    "${verticalSliderWidth}dp",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.verticalSliderWidth.set(it.toInt()) },
                sliderValue = verticalSliderWidth.toFloat(),
              )

              PreferenceDivider()

              SwitchPreference(
                value = showSeekTime,
                onValueChange = { preferences.showSeekTime.set(it) },
                title = { Text(stringResource(R.string.pref_gesture_show_seek_time_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_gesture_show_seek_time_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                value = doubleTapLeftAreaAction,
                onValueChange = { v: SingleActionGesture -> preferences.doubleTapLeftAreaAction.set(v) },
                values = SingleActionGesture.entries,
                valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_gesture_double_tap_left_title)) },
                summary = {
                  Text(
                    stringResource(doubleTapLeftAreaAction.titleRes),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                value = doubleTapRightAreaAction,
                onValueChange = { v: SingleActionGesture -> preferences.doubleTapRightAreaAction.set(v) },
                values = SingleActionGesture.entries,
                valueToText = { AnnotatedString(appContext.getString(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_gesture_double_tap_right_title)) },
                summary = {
                  Text(
                    stringResource(doubleTapRightAreaAction.titleRes),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = swipeToDismissEnabled,
                onValueChange = { preferences.swipeToDismissEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_gesture_swipe_to_dismiss_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_gesture_swipe_to_dismiss_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = pinchToZoomEnabled,
                onValueChange = { preferences.pinchToZoomEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_gesture_pinch_to_zoom_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_gesture_pinch_to_zoom_summary),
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