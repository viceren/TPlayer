package com.viceren.tplayer.preferences

import com.viceren.tplayer.preferences.preference.PreferenceStore
import com.viceren.tplayer.preferences.preference.getEnum
import com.viceren.tplayer.ui.player.SingleActionGesture

class GesturePreferences(
  preferenceStore: PreferenceStore,
) {
  val doubleTapToSeekDuration = preferenceStore.getInt("double_tap_to_seek_duration", 10)
  val doubleTapSeekAreaWidth = preferenceStore.getInt("double_tap_seek_area_width", 35)
  val leftSingleActionGesture = preferenceStore.getEnum("left_double_tap_gesture", SingleActionGesture.Seek)
  val centerSingleActionGesture = preferenceStore.getEnum("center_drag_gesture", SingleActionGesture.PlayPause)
  val rightSingleActionGesture = preferenceStore.getEnum("right_drag_gesture", SingleActionGesture.Seek)
  val useSingleTapForCenter = preferenceStore.getBoolean("use_single_tap_for_center", false)
  val mediaPreviousGesture = preferenceStore.getEnum("meda_previous_gesture", SingleActionGesture.Seek)
  val mediaPlayGesture = preferenceStore.getEnum("media_play_gesture", SingleActionGesture.PlayPause)
  val mediaNextGesture = preferenceStore.getEnum("media_next_gesture", SingleActionGesture.Seek)
  val tapThumbnailToSelect = preferenceStore.getBoolean("tap_thumbnail_to_select", false)

  // Gesture details (P0)
  val verticalSliderWidth = preferenceStore.getInt("gesture_vertical_slider_width", 60) // dp
  val showSeekTime = preferenceStore.getBoolean("gesture_show_seek_time", true)
  val doubleTapLeftAreaAction = preferenceStore.getEnum("gesture_double_tap_left_area", SingleActionGesture.Seek)
  val doubleTapRightAreaAction = preferenceStore.getEnum("gesture_double_tap_right_area", SingleActionGesture.Seek)
  val swipeToDismissEnabled = preferenceStore.getBoolean("gesture_swipe_to_dismiss", false)
  val pinchToZoomEnabled = preferenceStore.getBoolean("gesture_pinch_to_zoom", true)
}
