
package com.viceren.tplayer.preferences

import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.preference.PreferenceStore
import com.viceren.tplayer.preferences.preference.getEnum
import com.viceren.tplayer.ui.player.PlayerOrientation
import com.viceren.tplayer.ui.player.RepeatMode
import com.viceren.tplayer.ui.player.VideoAspect

class PlayerPreferences(
  preferenceStore: PreferenceStore,
) {
  val orientation = preferenceStore.getEnum("player_orientation", PlayerOrientation.Video)
  val invertDuration = preferenceStore.getBoolean("invert_duration")
  val holdForMultipleSpeed = preferenceStore.getFloat("hold_for_multiple_speed", 2f)
  val showDynamicSpeedOverlay = preferenceStore.getBoolean("show_dynamic_speed_overlay", true)
  val showDoubleTapOvals = preferenceStore.getBoolean("show_double_tap_ovals", true)
  val showSeekTimeWhileSeeking = preferenceStore.getBoolean("show_seek_time_while_seeking", true)
  val usePreciseSeeking = preferenceStore.getBoolean("use_precise_seeking", false)

  val brightnessGesture = preferenceStore.getBoolean("gestures_brightness", true)
  val volumeGesture = preferenceStore.getBoolean("volume_brightness", true)
  val pinchToZoomGesture = preferenceStore.getBoolean("pinch_to_zoom_gesture", true)
  val horizontalSwipeToSeek = preferenceStore.getBoolean("horizontal_swipe_to_seek", true)
  val horizontalSwipeSensitivity = preferenceStore.getFloat("horizontal_swipe_sensitivity", 0.05f)

  val customAspectRatios = preferenceStore.getStringSet("custom_aspect_ratios", emptySet())

  val defaultSpeed = preferenceStore.getFloat("default_speed", 1f)
  val speedPresets =
    preferenceStore.getStringSet(
      "default_speed_presets",
      setOf("0.25", "0.5", "0.75", "1.0", "1.25", "1.5", "1.75", "2.0", "2.5", "3.0", "3.5", "4.0"),
    )
  val displayVolumeAsPercentage = preferenceStore.getBoolean("display_volume_as_percentage", true)
  val swapVolumeAndBrightness = preferenceStore.getBoolean("display_volume_on_right")
  val showLoadingCircle = preferenceStore.getBoolean("show_loading_circle", true)
  val savePositionOnQuit = preferenceStore.getBoolean("save_position", true)

  val closeAfterReachingEndOfVideo = preferenceStore.getBoolean("close_after_eof", true)

  val rememberBrightness = preferenceStore.getBoolean("remember_brightness")
  val defaultBrightness = preferenceStore.getFloat("default_brightness", -1f)

  val allowGesturesInPanels = preferenceStore.getBoolean("allow_gestures_in_panels")
  val showSystemStatusBar = preferenceStore.getBoolean("show_system_status_bar")
  val showSystemNavigationBar = preferenceStore.getBoolean("show_system_navigation_bar")
  val reduceMotion = preferenceStore.getBoolean("reduce_motion", true)
  val playerTimeToDisappear = preferenceStore.getInt("player_time_to_disappear", 4000)

  val defaultVideoZoom = preferenceStore.getFloat("default_video_zoom", 0f)
  val panAndZoomEnabled = preferenceStore.getBoolean("pan_and_zoom_enabled", false)

  val includeSubtitlesInSnapshot = preferenceStore.getBoolean("include_subtitles_in_snapshot", false)

  // Screenshot preferences (P0)
  val screenshotFormat = preferenceStore.getEnum("screenshot_format", ScreenshotFormat.PNG)
  val screenshotJpegQuality = preferenceStore.getInt("screenshot_jpeg_quality", 90)
  val screenshotPngCompression = preferenceStore.getInt("screenshot_png_compression", 3)
  val screenshotWebpLossless = preferenceStore.getBoolean("screenshot_webp_lossless", true)
  val screenshotFilenameTemplate = preferenceStore.getString("screenshot_filename_template", "mpv_snapshot_{timestamp}")

  val playlistMode = preferenceStore.getBoolean("playlist_mode", true)
  val playlistViewMode = preferenceStore.getBoolean("playlist_view_mode_list", true) // true = list, false = grid

  val useWavySeekbar = preferenceStore.getBoolean("use_wavy_seekbar", true)

  val customSkipDuration = preferenceStore.getInt("custom_skip_duration", 90)

  val repeatMode = preferenceStore.getEnum("repeat_mode", RepeatMode.OFF)
  val shuffleEnabled = preferenceStore.getBoolean("shuffle_enabled", false)

  // New: autoplay next video when current file ends
  val autoplayNextVideo = preferenceStore.getBoolean("autoplay_next_video", true)

  val autoPiPOnNavigation = preferenceStore.getBoolean("auto_pip_on_navigation", false)

  val keepScreenOnWhenPaused = preferenceStore.getBoolean("keep_screen_on_when_paused", false)

  // Persist aspect ratio setting (default to Fit)
  val defaultVideoAspect = preferenceStore.getEnum("default_video_aspect", VideoAspect.Fit)
  val defaultCustomAspectRatio = preferenceStore.getObject(
    key = "default_custom_aspect_ratio",
    defaultValue = -1.0,
    serializer = { it.toString() },
    deserializer = { it.toDoubleOrNull() ?: -1.0 }
  )

  // Screenshot format enum
  enum class ScreenshotFormat(
    val mimeType: String,
    val extension: String,
    val titleRes: Int,
  ) {
    PNG("image/png", "png", R.string.pref_screenshot_format_png),
    JPEG("image/jpeg", "jpg", R.string.pref_screenshot_format_jpeg),
    WEBP("image/webp", "webp", R.string.pref_screenshot_format_webp),
  }

  // Skip intro/outro (P0)
  val skipIntroEnabled = preferenceStore.getBoolean("skip_intro_enabled", false)
  val skipIntroDuration = preferenceStore.getInt("skip_intro_duration", 90) // seconds
  val skipOutroEnabled = preferenceStore.getBoolean("skip_outro_enabled", false)
  val skipOutroDuration = preferenceStore.getInt("skip_outro_duration", 60) // seconds
  val skipIntroOutroPerFolder = preferenceStore.getBoolean("skip_intro_outro_per_folder", true)

  // Exit confirmation (P0)
  val exitConfirmationEnabled = preferenceStore.getBoolean("exit_confirmation_enabled", true)
  val exitConfirmationOnBack = preferenceStore.getBoolean("exit_confirmation_on_back", true)

  // Auto-play next on unlock (P0)
  val autoPlayNextOnUnlock = preferenceStore.getBoolean("auto_play_next_on_unlock", true)

  // P1-1: Playback enhancements
  val preferredAudioCodec = preferenceStore.getString("preferred_audio_codec", "")
  val preferredSubtitleCodec = preferenceStore.getString("preferred_subtitle_codec", "")
  val subDelayStep = preferenceStore.getFloat("sub_delay_step", 0.1f) // seconds per step
  val audioDelayStep = preferenceStore.getFloat("audio_delay_step", 0.1f)
  val speedStep = preferenceStore.getFloat("speed_step", 0.1f)
  val showSpeedInPercent = preferenceStore.getBoolean("show_speed_in_percent", false)
  val keepAspectRatio = preferenceStore.getBoolean("keep_aspect_ratio", true)
  val rotateOnOrientationChange = preferenceStore.getBoolean("rotate_on_orientation_change", false)
  val sleepTimerEnabled = preferenceStore.getBoolean("sleep_timer_enabled", false)
  val sleepTimerDuration = preferenceStore.getInt("sleep_timer_duration", 30) // minutes

  // Network buffer (P1-2)
  val networkBufferSize = preferenceStore.getInt("network_buffer_size", 2048) // KB
  val networkBufferDuration = preferenceStore.getInt("network_buffer_duration", 10) // seconds
  val networkTimeout = preferenceStore.getInt("network_timeout", 30) // seconds
  val networkUserAgent = preferenceStore.getString("network_user_agent", "mpv")

  // Playlist (P1-2) - already have repeatMode, shuffleEnabled, autoplayNextVideo

  // P2: Portrait playback UI optimizations
  val portraitImmersiveMode = preferenceStore.getBoolean("portrait_immersive_mode", true)
  val portraitControlsAutoHide = preferenceStore.getBoolean("portrait_controls_auto_hide", true)
  val portraitControlsPosition = preferenceStore.getEnum("portrait_controls_position", PortraitControlsPosition.Bottom)
  val portraitGestureSeekSensitivity = preferenceStore.getFloat("portrait_gesture_seek_sensitivity", 0.05f)
  val portraitGestureVolumeSensitivity = preferenceStore.getFloat("portrait_gesture_volume_sensitivity", 0.03f)
  val portraitGestureBrightnessSensitivity = preferenceStore.getFloat("portrait_gesture_brightness_sensitivity", 0.03f)
  val portraitShowSeekTime = preferenceStore.getBoolean("portrait_show_seek_time", true)
  val portraitDoubleTapSeek = preferenceStore.getBoolean("portrait_double_tap_seek", true)
  val portraitSwipeToDismiss = preferenceStore.getBoolean("portrait_swipe_to_dismiss", true)

  // P2: Picture-in-Picture enhancements
  val pipAutoEnterOnHome = preferenceStore.getBoolean("pip_auto_enter_on_home", false)
  val pipResizeEnabled = preferenceStore.getBoolean("pip_resize_enabled", true)
  val pipMoveEnabled = preferenceStore.getBoolean("pip_move_enabled", true)
  val pipAspectRatio = preferenceStore.getEnum("pip_aspect_ratio", PipAspectRatio.Video)

  // P2: Cast/Remote playback
  val castEnabled = preferenceStore.getBoolean("cast_enabled", true)
  val castAutoConnect = preferenceStore.getBoolean("cast_auto_connect", false)
  val castShowControls = preferenceStore.getBoolean("cast_show_controls", true)

  // P2: Developer options
  val developerMode = preferenceStore.getBoolean("developer_mode", false)
  val showDebugOverlay = preferenceStore.getBoolean("show_debug_overlay", false)
  val logLevel = preferenceStore.getEnum("log_level", LogLevel.Info)
  val enablePerformanceMetrics = preferenceStore.getBoolean("enable_performance_metrics", false)

  // Portrait controls position enum
  enum class PortraitControlsPosition(
    val titleRes: Int,
  ) {
    Top(R.string.pref_portrait_controls_top),
    Bottom(R.string.pref_portrait_controls_bottom),
    Floating(R.string.pref_portrait_controls_floating),
  }

  // Pip aspect ratio enum
  enum class PipAspectRatio(
    val titleRes: Int,
  ) {
    Video(R.string.pref_pip_aspect_video),
    Fixed16_9(R.string.pref_pip_aspect_16_9),
    Fixed4_3(R.string.pref_pip_aspect_4_3),
    Square(R.string.pref_pip_aspect_square),
  }

  // Log level enum
  enum class LogLevel(
    val titleRes: Int,
  ) {
    Verbose(R.string.pref_log_verbose),
    Debug(R.string.pref_log_debug),
    Info(R.string.pref_log_info),
    Warn(R.string.pref_log_warn),
    Error(R.string.pref_log_error),
  }
}

