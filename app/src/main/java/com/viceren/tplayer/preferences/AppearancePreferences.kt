package com.viceren.tplayer.preferences

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.preference.PreferenceStore
import com.viceren.tplayer.preferences.preference.getEnum
import com.viceren.tplayer.ui.theme.AppTheme
import com.viceren.tplayer.ui.theme.DarkMode
import com.viceren.tplayer.ui.theme.spacing
import kotlinx.collections.immutable.ImmutableList

class AppearancePreferences(
  preferenceStore: PreferenceStore,
) {
  val darkMode = preferenceStore.getEnum("dark_mode", DarkMode.System)
  val appTheme = preferenceStore.getEnum("app_theme", AppTheme.Dynamic)
  val amoledMode = preferenceStore.getBoolean("amoled_mode", false)
  val unlimitedNameLines = preferenceStore.getBoolean("unlimited_name_lines", false)
  // NeoPlayer 默认：控件无背景底、波浪进度条、液态玻璃、M3E Minimalist
  val hidePlayerButtonsBackground = preferenceStore.getBoolean("hide_player_buttons_background", true)
  val showUnplayedOldVideoLabel = preferenceStore.getBoolean("show_unplayed_old_video_label", true)
  val unplayedOldVideoDays = preferenceStore.getInt("unplayed_old_video_days", 7)
  val showNetworkThumbnails = preferenceStore.getBoolean("show_network_thumbnails", false)
  val seekbarStyle = preferenceStore.getEnum("seekbar_style", SeekbarStyle.Standard)

  // Player UI 样式（对齐 NeoPlayer）
  val playerControlsScale = preferenceStore.getFloat("player_controls_scale", 1.0f)
  val playerPanelAlpha = preferenceStore.getFloat("player_panel_alpha", 0.85f)
  val liquidGlassEnabled = preferenceStore.getBoolean("liquid_glass_enabled", true)
  val controlsAnimStyle = preferenceStore.getEnum("controls_anim_style", ControlsAnimStyle.Cinematic)
  val animationSpeed = preferenceStore.getFloat("animation_speed", 1.0f)
  val m3eStylePreset = preferenceStore.getEnum("m3e_style_preset", M3eStylePreset.Minimalist)

  val topLeftControls =
    preferenceStore.getString(
      "top_left_controls",
      "BACK_ARROW,VIDEO_TITLE",
    )

  val topRightControls =
    preferenceStore.getString(
      "top_right_controls",
      "CURRENT_CHAPTER,DECODER,AUDIO_TRACK,SUBTITLES,MORE_OPTIONS",
    )

  val bottomRightControls =
    preferenceStore.getString(
      "bottom_right_controls",
      "FRAME_NAVIGATION,VIDEO_ZOOM,PICTURE_IN_PICTURE,ASPECT_RATIO",
    )

  val bottomLeftControls =
    preferenceStore.getString(
      "bottom_left_controls",
      "BACKGROUND_PLAYBACK,LOCK_CONTROLS,SCREEN_ROTATION,PLAYBACK_SPEED,REPEAT_MODE,SHUFFLE,AB_LOOP",
    )

  val portraitBottomControls =
    preferenceStore.getString(
      "portrait_bottom_controls",
      "SCREEN_ROTATION,DECODER,AUDIO_TRACK,SUBTITLES,BOOKMARKS_CHAPTERS,PLAYBACK_SPEED,BACKGROUND_PLAYBACK,REPEAT_MODE,SHUFFLE,VIDEO_ZOOM,FRAME_NAVIGATION,ASPECT_RATIO,PICTURE_IN_PICTURE,LOCK_CONTROLS,MORE_OPTIONS",
    )

  /** 控件出现/消失动画样式 */
  enum class ControlsAnimStyle(val titleRes: Int) {
    Cinematic(R.string.pref_controls_anim_cinematic),
    Standard(R.string.pref_controls_anim_standard),
    None(R.string.pref_controls_anim_none),
  }

  /** M3E 视觉预设 */
  enum class M3eStylePreset(val titleRes: Int) {
    Minimalist(R.string.pref_m3e_preset_minimalist),
    Balanced(R.string.pref_m3e_preset_balanced),
    Expressive(R.string.pref_m3e_preset_expressive),
  }

  fun parseButtons(
    csv: String,
    usedButtons: MutableSet<PlayerButton>,
  ): List<PlayerButton> =
    csv
      .splitToSequence(',')
      .map { it.trim().uppercase() }
      .mapNotNull { name ->
        try {
          PlayerButton.valueOf(name)
        } catch (_: IllegalArgumentException) {
          null
        }
      }.filter { it != PlayerButton.NONE }
      .filter { usedButtons.add(it) }
      .toList()
}

@Composable
fun MultiChoiceSegmentedButton(
  choices: ImmutableList<String>,
  selectedIndices: ImmutableList<Int>,
  onClick: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  MultiChoiceSegmentedButtonRow(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(MaterialTheme.spacing.medium),
  ) {
    choices.forEachIndexed { index, choice ->
      SegmentedButton(
        checked = selectedIndices.contains(index),
        onCheckedChange = { onClick(index) },
        shape = SegmentedButtonDefaults.itemShape(index = index, count = choices.size),
      ) {
        Text(text = choice)
      }
    }
  }
}
