package com.viceren.tplayer.ui.preferences

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Texture
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.DecoderPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.browser.components.BrowserTopBar
import com.viceren.tplayer.ui.player.Debanding
import com.viceren.tplayer.ui.player.MPVProfile
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
object DecoderPreferencesScreen : Screen {
  @Composable
  override fun Content() {
    val preferences = koinInject<DecoderPreferences>()
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val isVulkanSupported = remember { VulkanUtils.isVulkanSupported(context) }
    val videoDecoders = remember { queryVideoDecoders() }

    var showGpuNextWarning by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showDebandDialog by remember { mutableStateOf(false) }
    var showDecodersDialog by remember { mutableStateOf(false) }

    val tryHWDecoding by preferences.tryHWDecoding.collectAsState()
    val gpuNext by preferences.gpuNext.collectAsState()
    val useVulkan by preferences.useVulkan.collectAsState()
    val useSurfaceMode by preferences.useSurfaceMode.collectAsState()
    val useYUV420p by preferences.useYUV420P.collectAsState()
    val profileValue by preferences.profile.collectAsState()
    val debanding by preferences.debanding.collectAsState()
    val enableAnime4K by preferences.enableAnime4K.collectAsState()
    val equalizerEnabled by preferences.equalizerEnabled.collectAsState()

    var preampGain by remember { mutableFloatStateOf(preferences.equalizerPreamp.get()) }
    var equalizerBands by remember {
      mutableStateOf(parseEqualizerBands(preferences.equalizerBands.get()))
    }

    val currentProfile = MPVProfile.fromValue(profileValue)

    val setGpuNext: (Boolean) -> Unit = { enabled ->
      if (enabled && !gpuNext && !useVulkan) {
        showGpuNextWarning = true
      } else {
        preferences.gpuNext.set(enabled)
        if (enabled && !useVulkan) {
          preferences.enableAnime4K.set(false)
        }
      }
    }

    val setVulkan: (Boolean) -> Unit = { enabled ->
      preferences.useVulkan.set(enabled)
      if (!enabled) {
        val anime4kEnabled = preferences.enableAnime4K.get()
        val gpuNextEnabled = preferences.gpuNext.get()
        if (anime4kEnabled && gpuNextEnabled) {
          preferences.gpuNext.set(false)
        }
      }
    }

    Scaffold(
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.pref_decoder),
          isInSelectionMode = false,
          selectedCount = 0,
          totalCount = 0,
          onCancelSelection = { },
          onBackClick = backstack::removeLastOrNull,
        )
      },
    ) { padding ->
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding),
        contentPadding = PaddingValues(bottom = 32.dp),
      ) {
        item { NeoSectionHeader(stringResource(R.string.pref_decoder_category)) }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Memory,
            title = stringResource(R.string.pref_decoder_kernel_title),
            summary = "MPV",
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Tune,
            title = stringResource(R.string.pref_decoder_profile_title),
            summary = currentProfile.displayName,
            onClick = { showProfileDialog = true },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Bolt,
            title = stringResource(R.string.pref_decoder_try_hw_dec_title),
            onClick = { preferences.tryHWDecoding.set(!tryHWDecoding) },
            trailing = {
              Switch(
                checked = tryHWDecoding,
                onCheckedChange = { preferences.tryHWDecoding.set(it) },
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Info,
            title = stringResource(R.string.pref_decoder_device_decoders_title),
            summary = stringResource(R.string.pref_decoder_device_decoders_summary),
            onClick = { showDecodersDialog = true },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.RocketLaunch,
            title = stringResource(R.string.pref_decoder_gpu_next_title),
            summary = stringResource(R.string.pref_decoder_gpu_next_summary),
            onClick = { setGpuNext(!gpuNext) },
            trailing = {
              Switch(
                checked = gpuNext,
                onCheckedChange = setGpuNext,
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Monitor,
            title = stringResource(R.string.pref_decoder_surface_title),
            summary = stringResource(R.string.pref_decoder_surface_summary),
            onClick = { preferences.useSurfaceMode.set(!useSurfaceMode) },
            trailing = {
              Switch(
                checked = useSurfaceMode,
                onCheckedChange = { preferences.useSurfaceMode.set(it) },
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Layers,
            title = stringResource(R.string.pref_decoder_vulkan_title),
            summary = stringResource(
              if (isVulkanSupported) R.string.pref_decoder_vulkan_summary
              else R.string.pref_decoder_vulkan_not_supported
            ),
            onClick = if (isVulkanSupported) {
              { setVulkan(!useVulkan) }
            } else {
              null
            },
            trailing = {
              Switch(
                checked = useVulkan,
                enabled = isVulkanSupported,
                onCheckedChange = setVulkan,
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Texture,
            title = stringResource(R.string.pref_decoder_debanding_title),
            summary = stringResource(debanding.titleRes),
            onClick = { showDebandDialog = true },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Palette,
            title = stringResource(R.string.pref_decoder_yuv420p_title),
            summary = stringResource(R.string.pref_decoder_yuv420p_summary),
            onClick = { preferences.useYUV420P.set(!useYUV420p) },
            trailing = {
              Switch(
                checked = useYUV420p,
                onCheckedChange = { preferences.useYUV420P.set(it) },
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.AutoAwesome,
            title = stringResource(R.string.pref_anime4k_title),
            onClick = {
              preferences.enableAnime4K.set(!enableAnime4K)
              if (!enableAnime4K && !useVulkan) {
                preferences.gpuNext.set(false)
              }
            },
            summaryContent = {
              Column {
                Text(
                  text = stringResource(R.string.pref_anime4k_summary),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "github.com/bloc97/Anime4K",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.primary,
                  textDecoration = TextDecoration.Underline,
                  modifier = Modifier.clickable {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/bloc97/Anime4K"))
                    context.startActivity(intent)
                  },
                )
              }
            },
            trailing = {
              Switch(
                checked = enableAnime4K,
                onCheckedChange = { enabled ->
                  preferences.enableAnime4K.set(enabled)
                  if (enabled && !useVulkan) {
                    preferences.gpuNext.set(false)
                  }
                },
              )
            },
          )
        }

        item { NeoSectionHeader(stringResource(R.string.pref_decoder_section_audio)) }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Equalizer,
            title = stringResource(R.string.pref_equalizer_category),
            summary = stringResource(R.string.pref_equalizer_enabled_summary),
            onClick = { preferences.equalizerEnabled.set(!equalizerEnabled) },
            trailing = {
              Switch(
                checked = equalizerEnabled,
                onCheckedChange = { preferences.equalizerEnabled.set(it) },
              )
            },
          )
        }

        if (equalizerEnabled) {
          item { NeoSettingDivider() }

          item {
            EqualizerSliderRow(
              title = stringResource(R.string.pref_equalizer_preamp_title),
              value = preampGain,
              onValueChange = { preampGain = it },
              onValueChangeFinished = { preferences.equalizerPreamp.set(preampGain) },
            )
          }

          EQUALIZER_FREQUENCIES.forEach { freq ->
            item { NeoSettingDivider() }
            item {
              EqualizerSliderRow(
                title = equalizerBandLabel(freq),
                value = equalizerBands[freq] ?: 0f,
                onValueChange = { equalizerBands = equalizerBands + (freq to it) },
                onValueChangeFinished = {
                  preferences.equalizerBands.set(encodeEqualizerBands(equalizerBands))
                },
              )
            }
          }
        }
      }
    }

    if (showProfileDialog) {
      NeoChoiceDialog(
        title = stringResource(R.string.pref_decoder_profile_title),
        options = MPVProfile.entries.map { it.displayName to it.ordinal.toLong() },
        selectedValue = currentProfile.ordinal.toLong(),
        onSelect = {
          preferences.profile.set(MPVProfile.entries[it.toInt()].value)
          showProfileDialog = false
        },
        onDismiss = { showProfileDialog = false },
      )
    }

    if (showDebandDialog) {
      NeoChoiceDialog(
        title = stringResource(R.string.pref_decoder_debanding_title),
        options = Debanding.entries.map {
          stringResource(it.titleRes) to it.ordinal.toLong()
        },
        selectedValue = debanding.ordinal.toLong(),
        onSelect = {
          preferences.debanding.set(Debanding.entries[it.toInt()])
          showDebandDialog = false
        },
        onDismiss = { showDebandDialog = false },
      )
    }

    if (showDecodersDialog) {
      DeviceDecodersDialog(
        decoders = videoDecoders,
        onDismiss = { showDecodersDialog = false },
      )
    }

    if (showGpuNextWarning) {
      AlertDialog(
        onDismissRequest = { showGpuNextWarning = false },
        title = { Text(stringResource(R.string.pref_decoder_gpu_next_enable_title)) },
        text = {
          Column {
            Text(stringResource(R.string.pref_decoder_gpu_next_warning))
            Text(stringResource(R.string.pref_decoder_gpu_next_purple_screen_fix))
            Surface(
              modifier = Modifier.padding(top = 8.dp),
              color = MaterialTheme.colorScheme.errorContainer,
              shape = MaterialTheme.shapes.small,
            ) {
              Column(modifier = Modifier.padding(8.dp)) {
                Text(
                  text = stringResource(R.string.pref_anime4k_incompatibility),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                  text = stringResource(R.string.pref_anime4k_gpu_next_error),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
              }
            }
          }
        },
        confirmButton = {
          Button(
            onClick = {
              preferences.gpuNext.set(true)
              preferences.enableAnime4K.set(false)
              showGpuNextWarning = false
            },
          ) {
            Text(stringResource(R.string.pref_decoder_gpu_next_enable_anyway))
          }
        },
        dismissButton = {
          TextButton(onClick = { showGpuNextWarning = false }) {
            Text(stringResource(R.string.generic_cancel))
          }
        },
      )
    }
  }
}

private data class VideoDecoderInfo(
  val name: String,
  val isHardware: Boolean,
  val types: List<String>,
)

private fun queryVideoDecoders(): List<VideoDecoderInfo> {
  return try {
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
      .asSequence()
      .filter { !it.isEncoder }
      .mapNotNull { info ->
        val videoTypes = info.supportedTypes.filter { it.startsWith("video/") }
        if (videoTypes.isEmpty()) {
          null
        } else {
          VideoDecoderInfo(
            name = info.name,
            isHardware = info.isHardwareAccelerated,
            types = videoTypes,
          )
        }
      }
      .distinctBy { it.name }
      .sortedWith(compareByDescending<VideoDecoderInfo> { it.isHardware }.thenBy { it.name })
      .toList()
  } catch (e: Exception) {
    Log.e("DecoderPreferences", "Failed to query video decoders", e)
    emptyList()
  }
}

@Composable
private fun DeviceDecodersDialog(
  decoders: List<VideoDecoderInfo>,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.pref_decoder_device_decoders_title)) },
    text = {
      Column(
        modifier = Modifier
          .heightIn(max = 420.dp)
          .verticalScroll(rememberScrollState()),
      ) {
        if (decoders.isEmpty()) {
          Text(stringResource(R.string.pref_decoder_device_decoders_empty))
        } else {
          decoders.forEach { decoder ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                  text = decoder.name,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = decoder.types.joinToString(", "),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = stringResource(
                  if (decoder.isHardware) R.string.pref_decoder_decoder_hw
                  else R.string.pref_decoder_decoder_sw
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (decoder.isHardware) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                  .padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.generic_done))
      }
    },
  )
}

object VulkanUtils {
  private const val TAG = "VulkanUtils"

  /**
   * Checks if the device supports Vulkan for MPV rendering
   *
   * Requirements for MPV androidvk context:
   * - Android 13 (API 33) minimum for Vulkan 1.3
   * - Vulkan 1.3 (0x00403000) hardware version
   * - GPU must also support OpenGL ES 3.1 or higher
   *
   * @return true if Vulkan 1.3+ is supported for MPV, false otherwise
   */
  fun isVulkanSupported(context: Context): Boolean {
    try {
      // Vulkan 1.3 requires Android 13 (API 33) minimum
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Log.d(TAG, "Vulkan not supported: Android version ${Build.VERSION.SDK_INT} < 33 (Tiramisu)")
        return false
      }

      val packageManager = context.packageManager

      // Check for OpenGL ES 3.1+ support (required by Android for Vulkan)
      val configInfo = packageManager.systemAvailableFeatures
        .firstOrNull { it.name == null }

      val glesVersion = configInfo?.reqGlEsVersion ?: 0
      val glesMajor = glesVersion shr 16
      val glesMinor = glesVersion and 0xFFFF

      Log.d(TAG, "Device OpenGL ES version: $glesMajor.$glesMinor (raw: 0x${glesVersion.toString(16)})")

      // OpenGL ES 3.1 = 0x00030001
      if (glesVersion < 0x00030001) {
        Log.d(TAG, "Vulkan not supported: OpenGL ES $glesMajor.$glesMinor < 3.1")
        return false
      }

      // Check for Vulkan 1.3 hardware version (required for proper MPV support)
      if (packageManager.hasSystemFeature(
          PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,
          0x00403000, // Vulkan 1.3
        )
      ) {
        Log.d(TAG, "Vulkan 1.3 supported ✓")
        return true
      }

      Log.d(TAG, "Vulkan not supported: Vulkan 1.3 not available")
      return false
    } catch (e: Exception) {
      Log.e(TAG, "Error checking Vulkan support", e)
      return false
    }
  }
}

private val EQUALIZER_FREQUENCIES = listOf(60, 230, 910, 3600, 14000)

private fun equalizerBandLabel(freq: Int): String = when (freq) {
  60 -> "60 Hz"
  230 -> "230 Hz"
  910 -> "910 Hz"
  3600 -> "3.6 kHz"
  14000 -> "14 kHz"
  else -> if (freq >= 1000) "${freq / 1000} kHz" else "$freq Hz"
}

private fun parseEqualizerBands(json: String): Map<Int, Float> {
  val result = EQUALIZER_FREQUENCIES.associateWith { 0f }.toMutableMap()
  if (json.isBlank()) return result
  try {
    val bands = org.json.JSONArray(json)
    for (i in 0 until bands.length()) {
      val band = bands.getJSONObject(i)
      val freq = band.optInt("freq")
      if (freq in result) {
        result[freq] = band.optDouble("gain", 0.0).toFloat()
      }
    }
  } catch (_: Exception) {
    // Ignore malformed data and keep a flat response
  }
  return result
}

private fun encodeEqualizerBands(bands: Map<Int, Float>): String {
  val array = org.json.JSONArray()
  EQUALIZER_FREQUENCIES.forEach { freq ->
    array.put(
      org.json.JSONObject()
        .put("freq", freq)
        .put("gain", (bands[freq] ?: 0f).toDouble()),
    )
  }
  return array.toString()
}

private fun formatGain(value: Float): String {
  val rounded = kotlin.math.round(value).toInt()
  return if (rounded > 0) "+$rounded dB" else "$rounded dB"
}

@Composable
private fun EqualizerSliderRow(
  title: String,
  value: Float,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 4.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = formatGain(value),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      onValueChangeFinished = onValueChangeFinished,
      valueRange = -12f..12f,
      steps = 23,
    )
  }
}
