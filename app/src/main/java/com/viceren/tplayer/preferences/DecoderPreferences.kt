package com.viceren.tplayer.preferences

import com.viceren.tplayer.preferences.preference.PreferenceStore
import com.viceren.tplayer.preferences.preference.getEnum
import com.viceren.tplayer.ui.player.Debanding

class DecoderPreferences(
  preferenceStore: PreferenceStore,
) {
  val profile = preferenceStore.getString("mpv_profile", "fast")
  val tryHWDecoding = preferenceStore.getBoolean("try_hw_dec", true)
  val hwDecodingCodec = preferenceStore.getString("hw_decoding_codec", "") // auto, mediacodec, mediacodec-copy
  val gpuNext = preferenceStore.getBoolean("gpu_next")
  val useVulkan = preferenceStore.getBoolean("use_vulkan", false)
  val useSurfaceMode = preferenceStore.getBoolean("use_surface_mode", false)
  val useYUV420P = preferenceStore.getBoolean("use_yuv420p", false)

  val debanding = preferenceStore.getEnum("debanding", Debanding.None)
  val debandIterations = preferenceStore.getInt("deband_iterations", 1)
  val debandThreshold = preferenceStore.getInt("deband_threshold", 48)
  val debandRange = preferenceStore.getInt("deband_range", 16)
  val debandGrain = preferenceStore.getInt("deband_grain", 32)

  val brightnessFilter = preferenceStore.getInt("filter_brightness")
  val saturationFilter = preferenceStore.getInt("filter_saturation")
  val gammaFilter = preferenceStore.getInt("filter_gamma")
  val contrastFilter = preferenceStore.getInt("filter_contrast")
  val hueFilter = preferenceStore.getInt("filter_hue")
  val sharpnessFilter = preferenceStore.getInt("filter_sharpness")

  // Anime4K Preferences
  val enableAnime4K = preferenceStore.getBoolean("enable_anime4k", false)
  val anime4kMode = preferenceStore.getString("anime4k_mode", "OFF")
  val anime4kQuality = preferenceStore.getString("anime4k_quality", "FAST")

  // Audio Equalizer (P1-2)
  val equalizerEnabled = preferenceStore.getBoolean("equalizer_enabled", false)
  val equalizerBands = preferenceStore.getString("equalizer_bands", "") // JSON: [{"freq": 60, "gain": 0}, ...]
  val equalizerPreamp = preferenceStore.getFloat("equalizer_preamp", 0f)
}
