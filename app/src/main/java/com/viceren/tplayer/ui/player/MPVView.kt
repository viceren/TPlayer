package com.viceren.tplayer.ui.player

import android.content.Context
import android.os.Environment
import android.util.AttributeSet

import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.viceren.tplayer.preferences.AdvancedPreferences
import com.viceren.tplayer.preferences.AudioPreferences
import com.viceren.tplayer.preferences.DecoderPreferences
import com.viceren.tplayer.preferences.PlayerPreferences
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.domain.anime4k.Anime4KManager
import com.viceren.tplayer.ui.player.PlayerActivity.Companion.TAG
import com.viceren.tplayer.ui.player.controls.components.panels.toColorHexString
import `is`.xyz.mpv.BaseMPVView
import `is`.xyz.mpv.KeyMapping
import `is`.xyz.mpv.MPVLib
import com.viceren.tplayer.ui.player.MpvGateway
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.reflect.KProperty

class MPVView(
  context: Context,
  attributes: AttributeSet,
) : BaseMPVView(context, attributes),
  KoinComponent {
  private val audioPreferences: AudioPreferences by inject()
  private val playerPreferences: PlayerPreferences by inject()
  private val decoderPreferences: DecoderPreferences by inject()
  private val advancedPreferences: AdvancedPreferences by inject()
  private val subtitlesPreferences: SubtitlesPreferences by inject()
  private val anime4kManager: Anime4KManager by inject()
  private val mpv: MpvGateway by inject()

  var isExiting = false

  fun getVideoOutAspect(): Double? {
    // Try to get aspect from video-params/aspect first
    val rawAspect = mpv.getPropertyDouble("video-params/aspect")
    val rotate = mpv.getPropertyInt("video-params/rotate") ?: 0

    // If aspect is not available or 0, calculate from width and height
    val finalAspect = if (rawAspect == null || rawAspect < 0.001) {
      val width = runCatching {
        mpv.getPropertyInt("width") ?: mpv.getPropertyInt("video-params/w") ?: 0
      }.getOrDefault(0)

      val height = runCatching {
        mpv.getPropertyInt("height") ?: mpv.getPropertyInt("video-params/h") ?: 0
      }.getOrDefault(0)

      if (width > 0 && height > 0) {
        width.toDouble() / height.toDouble()
      } else {
        null
      }
    } else {
      rawAspect
    }

    return finalAspect?.let { aspect ->
      if (aspect <= 0.001) {
        return null
      }
      val isRotated = (rotate % 180 == 90)
      val correctedAspect = if (isRotated) 1.0 / aspect else aspect
      correctedAspect
    }
  }

  class TrackDelegate(
    private val name: String,
    private val mpv: MpvGateway,
  ) {
    operator fun getValue(
      thisRef: Any?,
      property: KProperty<*>,
    ): Int {
      val v = mpv.getPropertyString(name)
      // we can get null here for "no" or other invalid value
      return v?.toIntOrNull() ?: -1
    }

    operator fun setValue(
      thisRef: Any?,
      property: KProperty<*>,
      value: Int,
    ) {
      if (value == -1) mpv.setPropertyString(name, "no") else mpv.setPropertyInt(name, value)
    }
  }

  var sid: Int by TrackDelegate("sid", mpv)
  var secondarySid: Int by TrackDelegate("secondary-sid", mpv)
  var aid: Int by TrackDelegate("aid", mpv)

  override fun initOptions() {
    applyMpvProfile(MPVProfile.fromValue(decoderPreferences.profile.get()))
    setVo(if (decoderPreferences.gpuNext.get()) "gpu-next" else "gpu")
    
    // Set GPU API context (Vulkan or zero-copy Android surface)
    if (decoderPreferences.useVulkan.get()) {
      mpv.setOptionString("gpu-context", "androidvk")
    } else if (decoderPreferences.useSurfaceMode.get()) {
      // Render directly into the ANativeWindow for zero-copy output.
      mpv.setOptionString("gpu-context", "android")
    }

    // Set hwdec with fallback order: HW+ (mediacodec) -> HW (mediacodec-copy) -> SW (no)
    mpv.setOptionString(
      "hwdec",
      if (decoderPreferences.tryHWDecoding.get()) "mediacodec,mediacodec-copy,no" else "no",
    )
    mpv.setOptionString("hwdec-codecs", "all")

    if (decoderPreferences.useYUV420P.get()) {
      mpv.setOptionString("vf", "format=yuv420p")
    }
    
    // Cap demuxer cache for mobile to prevent memory issues
    val cacheMegs = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) 64 else 32
    mpv.setOptionString("demuxer-max-bytes", "${cacheMegs * 1024 * 1024}")
    mpv.setOptionString("demuxer-max-back-bytes", "${cacheMegs * 1024 * 1024}")
    
    val logLevel = if (advancedPreferences.verboseLogging.get()) "v" else "warn"
    mpv.setOptionString("msg-level", "all=$logLevel")

    mpv.setPropertyBoolean("keep-open", true)
    mpv.setPropertyBoolean("input-default-bindings", true)

    mpv.setOptionString("tls-verify", "yes")
    mpv.setOptionString("tls-ca-file", "${context.filesDir.path}/cacert.pem")

    val screenshotDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
    screenshotDir.mkdirs()
    mpv.setOptionString("screenshot-directory", screenshotDir.path)

    VideoFilters.entries.forEach {
      mpv.setOptionString(it.mpvProperty, it.preference(decoderPreferences).get().toString())
    }

    mpv.setOptionString("speed", playerPreferences.defaultSpeed.get().toString())
    mpv.setOptionString("vd-lavc-film-grain", "cpu")

    val preciseSeek = playerPreferences.usePreciseSeeking.get()
    mpv.setOptionString("hr-seek", if (preciseSeek) "yes" else "no")
    mpv.setOptionString("hr-seek-framedrop", if (preciseSeek) "no" else "yes")

    // Anime4K shader initialization (MUST be in initOptions, not after file load!)
    applyAnime4KShaders()

    setupPlugins()
    setupSubtitlesOptions()
    setupAudioOptions()
  }

  /**
   * Applies the selected playback profile.
   *
   * "fast", "gpu-hq" and "sw-fast" are mpv built-in profiles. The remaining
   * presets are expanded into explicit options so every entry has an effect
   * (mpv has no built-in "default", "high-quality" or "low-latency" profiles).
   */
  private fun applyMpvProfile(profile: MPVProfile) {
    when (profile) {
      MPVProfile.Default -> Unit
      MPVProfile.Fast -> mpv.setOptionString("profile", "fast")
      MPVProfile.GpuHQ -> mpv.setOptionString("profile", "gpu-hq")
      MPVProfile.SwFast -> mpv.setOptionString("profile", "sw-fast")
      MPVProfile.HighQuality -> {
        mpv.setOptionString("profile", "gpu-hq")
        mpv.setOptionString("scale", "ewa_lanczossharp")
        mpv.setOptionString("cscale", "ewa_lanczossharp")
        mpv.setOptionString("dscale", "mitchell")
        mpv.setOptionString("scale-antiring", "0.7")
        mpv.setOptionString("cscale-antiring", "0.7")
        mpv.setOptionString("dither-depth", "auto")
        mpv.setOptionString("correct-downscaling", "yes")
        mpv.setOptionString("linear-downscaling", "yes")
        mpv.setOptionString("sigmoid-upscaling", "yes")
      }
      MPVProfile.LowLatency -> {
        mpv.setOptionString("audio-buffer", "0.1")
        mpv.setOptionString("demuxer-readahead-secs", "0")
        mpv.setOptionString("video-sync", "audio")
      }
    }
  }

  /**
   * Applies plugin / Lua script preferences (P2-4).
   *
   * MPV loads scripts placed in <files-dir>/scripts automatically. This method:
   * - disables script loading entirely when plugins are turned off
   * - adds extra user script search directories
   * - injects custom script-opts (key=value lines)
   */
  private fun setupPlugins() {
    try {
      if (!advancedPreferences.pluginsEnabled.get()) {
        mpv.setOptionString("load-scripts", "no")
        mpv.setOptionString("load-auto-profiles", "no")
        return
      }

      // Extra script directories (one per line), relative entries resolved against filesDir
      val extraDirs =
        advancedPreferences.scriptSearchDirs
          .get()
          .lineSequence()
          .map { it.trim() }
          .filter { it.isNotEmpty() }
          .map { path ->
            if (path.startsWith("/")) path else "${context.filesDir.path}/$path"
          }.toList()

      val bundledDir = "${context.filesDir.path}/scripts"
      val allDirs = (listOf(bundledDir) + extraDirs).joinToString(";")
      mpv.setOptionString("script-search-dirs", allDirs)

      // Custom script-opts: merge into the script-opts folder file MPV reads automatically
      val customOpts = advancedPreferences.scriptOpts.get().trim()
      if (customOpts.isNotEmpty()) {
        val optsDir = java.io.File(context.filesDir, "script-opts").apply { mkdirs() }
        java.io.File(optsDir, "custom.conf").writeText(customOpts)
      }
    } catch (e: Exception) {
      android.util.Log.e("MPVView", "Error applying plugin options", e)
    }
  }

  override fun observeProperties() {
    for ((name, format) in observedProps) mpv.observeProperty(name, format)
  }

  override fun postInitOptions() {
    when (decoderPreferences.debanding.get()) {
      Debanding.None -> {}
      Debanding.CPU -> mpv.command("vf", "add", "@deband:gradfun=radius=12")
      Debanding.GPU -> mpv.setOptionString("deband", "yes")
    }

    advancedPreferences.enabledStatisticsPage.get().let {
      if (it != 0) {
        mpv.command("script-binding", "stats/display-stats-toggle")
        mpv.command("script-binding", "stats/display-page-$it")
      }
    }
  }

  @Suppress("ReturnCount", "DEPRECATION")
  fun onKey(event: KeyEvent): Boolean {
    if (event.action == KeyEvent.ACTION_MULTIPLE || KeyEvent.isModifierKey(event.keyCode)) {
      return false
    }

    var mapped = KeyMapping[event.keyCode]
    if (mapped == null) {
      // Fallback to produced glyph
      if (!event.isPrintingKey) {
        return false
      }

      val ch = event.unicodeChar
      if (ch.and(KeyCharacterMap.COMBINING_ACCENT) != 0) {
        return false // dead key
      }
      mapped = ch.toChar().toString()
    }

    if (event.repeatCount > 0) {
      return true
    }

    val mod: MutableList<String> = mutableListOf()
    event.isShiftPressed && mod.add("shift")
    event.isCtrlPressed && mod.add("ctrl")
    event.isAltPressed && mod.add("alt")
    event.isMetaPressed && mod.add("meta")

    val action = if (event.action == KeyEvent.ACTION_DOWN) "keydown" else "keyup"
    mod.add(mapped)
    mpv.command(action, mod.joinToString("+"))

    return true
  }

  private val observedProps =
    mapOf(
      "pause" to mpv.formatFlag(),
      "paused-for-cache" to mpv.formatFlag(),
      "video-params/aspect" to mpv.formatDouble(),
      "video-params/w" to mpv.formatInt64(),
      "video-params/h" to mpv.formatInt64(),
      "eof-reached" to mpv.formatFlag(),
      "user-data/mpvex/show_text" to mpv.formatString(),
      "user-data/mpvex/toggle_ui" to mpv.formatString(),
      "user-data/mpvex/show_panel" to mpv.formatString(),
      "user-data/mpvex/set_button_title" to mpv.formatString(),
      "user-data/mpvex/reset_button_title" to mpv.formatString(),
      "user-data/mpvex/toggle_button" to mpv.formatString(),
      "user-data/mpvex/seek_by" to mpv.formatString(),
      "user-data/mpvex/seek_to" to mpv.formatString(),
      "user-data/mpvex/seek_by_with_text" to mpv.formatString(),
      "user-data/mpvex/seek_to_with_text" to mpv.formatString(),
      "user-data/mpvex/software_keyboard" to mpv.formatString(),
    )

  private fun setupAudioOptions() {
    // Disable MPV's automatic audio selection
    // App will handle track selection manually via TrackSelector to respect user choices
    mpv.setOptionString("alang", "")
    mpv.setOptionString("audio-delay", (audioPreferences.defaultAudioDelay.get() / 1000.0).toString())
    mpv.setOptionString("audio-pitch-correction", audioPreferences.audioPitchCorrection.get().toString())
    mpv.setOptionString("volume-max", (audioPreferences.volumeBoostCap.get() + 100).toString())
    
    // Volume normalization using dynamic audio normalization filter
    val audioFilters = mutableListOf<String>()
    if (audioPreferences.volumeNormalization.get()) {
      audioFilters += "dynaudnorm"
    }
    buildEqualizerFilters()?.let { audioFilters += it }
    if (audioFilters.isNotEmpty()) {
      mpv.setOptionString("af", audioFilters.joinToString(","))
    }
  }

  /**
   * Builds an FFmpeg equalizer filter chain from the saved band gains.
   * Bands are stored as JSON: [{"freq": 60, "gain": 3.0}, ...]
   */
  private fun buildEqualizerFilters(): String? {
    if (!decoderPreferences.equalizerEnabled.get()) return null

    val parts = mutableListOf<String>()
    val preamp = decoderPreferences.equalizerPreamp.get()
    if (preamp != 0f) {
      parts += "lavfi=[volume=${preamp}dB]"
    }

    val bandsJson = decoderPreferences.equalizerBands.get()
    if (bandsJson.isNotBlank()) {
      try {
        val bands = org.json.JSONArray(bandsJson)
        for (i in 0 until bands.length()) {
          val band = bands.getJSONObject(i)
          val freq = band.optInt("freq")
          val gain = band.optDouble("gain", 0.0)
          if (freq > 0 && gain != 0.0) {
            parts += "lavfi=[equalizer=f=$freq:t=q:w=1:g=$gain]"
          }
        }
      } catch (e: Exception) {
        android.util.Log.e("MPVView", "Failed to parse equalizer bands", e)
      }
    }

    return parts.takeIf { it.isNotEmpty() }?.joinToString(",")
  }

  // Setup
  private fun setupSubtitlesOptions() {
    // Disable MPV's automatic subtitle selection
    // App will handle track selection manually via TrackSelector to respect user choices
    mpv.setOptionString("slang", "")
    mpv.setOptionString("sub-auto", "no")
    mpv.setOptionString("sub-file-paths", "")
    mpv.setOptionString("subs-fallback", "no")

    val fontsDirPath = "${context.filesDir.path}/fonts/"
    mpv.setOptionString("sub-fonts-dir", fontsDirPath)
    
    // Delay and speed for both primary and secondary
    val subDelay = (subtitlesPreferences.defaultSubDelay.get() / 1000.0).toString()
    val subSpeed = subtitlesPreferences.defaultSubSpeed.get().toString()
    mpv.setOptionString("sub-delay", subDelay)
    mpv.setOptionString("sub-speed", subSpeed)
    mpv.setOptionString("secondary-sub-delay", subDelay)
    mpv.setOptionString("secondary-sub-speed", subSpeed)

    val preferredFont = subtitlesPreferences.font.get()
    if (preferredFont.isNotBlank()) {
      mpv.setOptionString("sub-font", preferredFont)
      mpv.setOptionString("secondary-sub-font", preferredFont)
    }
    // If blank, MPV uses its default font

    if (subtitlesPreferences.overrideAssSubs.get()) {
      mpv.setOptionString("sub-ass-override", "force")
      mpv.setOptionString("sub-ass-justify", "yes")
      mpv.setOptionString("secondary-sub-ass-override", "force")
    } else {
      mpv.setOptionString("sub-ass-override", "no")
      mpv.setOptionString("secondary-sub-ass-override", "no")
    }

    // Typography and styling for both primary and secondary
    val fontSize = subtitlesPreferences.fontSize.get().toString()
    val bold = if (subtitlesPreferences.bold.get()) "yes" else "no"
    val italic = if (subtitlesPreferences.italic.get()) "yes" else "no"
    val justify = subtitlesPreferences.justification.get().value
    val textColor = subtitlesPreferences.textColor.get().toColorHexString()
    val backgroundColor = subtitlesPreferences.backgroundColor.get().toColorHexString()
    val borderColor = subtitlesPreferences.borderColor.get().toColorHexString()
    val borderSize = subtitlesPreferences.borderSize.get().toString()
    val borderStyle = subtitlesPreferences.borderStyle.get().value
    val shadowOffset = subtitlesPreferences.shadowOffset.get().toString()
    val subPos = subtitlesPreferences.subPos.get().toString()
    val subScale = subtitlesPreferences.subScale.get().toString()

    mpv.setOptionString("sub-font-size", fontSize)
    mpv.setOptionString("sub-bold", bold)
    mpv.setOptionString("sub-italic", italic)
    mpv.setOptionString("sub-justify", justify)
    mpv.setOptionString("sub-color", textColor)
    mpv.setOptionString("sub-back-color", backgroundColor)
    mpv.setOptionString("sub-border-color", borderColor)
    mpv.setOptionString("sub-border-size", borderSize)
    mpv.setOptionString("sub-border-style", borderStyle)
    mpv.setOptionString("sub-shadow-offset", shadowOffset)
    mpv.setOptionString("sub-scale", subScale)
    mpv.setOptionString("sub-pos", subPos)
    
    mpv.setOptionString("secondary-sub-font-size", fontSize)
    mpv.setOptionString("secondary-sub-bold", bold)
    mpv.setOptionString("secondary-sub-italic", italic)
    mpv.setOptionString("secondary-sub-justify", justify)
    mpv.setOptionString("secondary-sub-color", textColor)
    mpv.setOptionString("secondary-sub-back-color", backgroundColor)
    mpv.setOptionString("secondary-sub-border-color", borderColor)
    mpv.setOptionString("secondary-sub-border-size", borderSize)
    mpv.setOptionString("secondary-sub-border-style", borderStyle)
    mpv.setOptionString("secondary-sub-shadow-offset", shadowOffset)
    mpv.setOptionString("secondary-sub-scale", subScale)
    // Position secondary subtitle at top (10) instead of bottom to avoid overlap with primary
    mpv.setOptionString("secondary-sub-pos", "10")

    val scaleByWindow = if (subtitlesPreferences.scaleByWindow.get()) "yes" else "no"
    mpv.setOptionString("sub-scale-by-window", scaleByWindow)
    mpv.setOptionString("sub-use-margins", scaleByWindow)
    mpv.setOptionString("secondary-sub-scale-by-window", scaleByWindow)
    mpv.setOptionString("secondary-sub-use-margins", scaleByWindow)
  }


  fun applyAnime4KShaders() {
    runCatching {
      val enabled = decoderPreferences.enableAnime4K.get()
      if (!enabled) {
        return
      }
      
      // Anime4K requires the legacy GPU path unless gpu-next is running on Vulkan.
      val gpuNextActive = decoderPreferences.gpuNext.get()
      val useVulkan = decoderPreferences.useVulkan.get()
      if (gpuNextActive && !useVulkan) {
        return  // Abort shader loading to prevent incompatible state
      }
      
      // Initialize shader files if needed - THIS IS CRITICAL!
      if (!anime4kManager.initialize()) {
        return
      }
      
      // Get preferences
      val modeStr = decoderPreferences.anime4kMode.get()
      
      // Check if mode is OFF - if so, don't apply any shaders
      if (modeStr == "OFF") {
        return  // Exit early - user wants it OFF
      }
      
      // Parse user's selected mode
      val mode = try {
          Anime4KManager.Mode.valueOf(modeStr)
      } catch (e: IllegalArgumentException) {
          Anime4KManager.Mode.OFF
      }
      
      val qualityStr = decoderPreferences.anime4kQuality.get()
      val quality = try {
        Anime4KManager.Quality.valueOf(qualityStr)
      } catch (e: IllegalArgumentException) {
        Anime4KManager.Quality.BALANCED
      }
      
      // Get shader chain from manager
      val shaderChain = anime4kManager.getShaderChain(mode, quality)
      
      if (shaderChain.isNotEmpty()) {
        // OpenGL-only tuning should not be pushed onto the Vulkan backend.
        if (!useVulkan) {
          mpv.setOptionString("opengl-pbo", "yes")
          mpv.setOptionString("opengl-early-flush", "no")
        }
        mpv.setOptionString("vd-lavc-dr", "yes")
        
        // Apply shaders (MUST use setOptionString in initOptions!)
        mpv.setOptionString("glsl-shaders", shaderChain)
      }
    }.onFailure {
      // Don't crash - just continue without shaders
    }
  }
}
