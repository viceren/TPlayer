package com.viceren.tplayer.ui.player.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.preferences.PlayerPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import `is`.xyz.mpv.MPVLib
import org.koin.compose.koinInject
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Developer debug overlay (P2-7).
 *
 * Rendered on top of the player controls when developer mode + debug overlay are
 * enabled. Samples MPV state plus process memory once per second instead of
 * observing the demuxer node, which avoided registering an extra observer on a
 * frequently changing property.
 */
@Composable
fun DebugOverlay(modifier: Modifier = Modifier) {
  val prefs = koinInject<PlayerPreferences>()
  val developerMode by prefs.developerMode.collectAsState()
  val showOverlay by prefs.showDebugOverlay.collectAsState()

  if (!developerMode || !showOverlay) return

  var fps by remember { mutableStateOf("--") }
  var dropped by remember { mutableStateOf("--") }
  var cache by remember { mutableStateOf("--") }
  var memory by remember { mutableStateOf("--") }
  var speed by remember { mutableStateOf("--") }
  var decoder by remember { mutableStateOf("--") }

  LaunchedEffect(Unit) {
    val runtime = Runtime.getRuntime()
    while (true) {
      runCatching {
        val estimated = MPVLib.getPropertyDouble("estimated-vf-fps")
          ?: MPVLib.getPropertyDouble("container-fps")
        fps = estimated?.let { String.format(Locale.US, "%.1f", it) } ?: "--"

        dropped = MPVLib.getPropertyInt("frame-drop-count")?.toString() ?: "--"
        speed = MPVLib.getPropertyDouble("speed")
          ?.let { String.format(Locale.US, "%.2fx", it) } ?: "--"

        val cacheSecs = MPVLib.getPropertyDouble("demuxer-cache-duration")
        cache = cacheSecs?.let { String.format(Locale.US, "%.1fs", it) } ?: "--"

        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMb = runtime.maxMemory() / (1024 * 1024)
        memory = "$usedMb/$maxMb MB"

        decoder = MPVLib.getPropertyString("hwdec-current") ?: "sw"
      }
      delay(1000)
    }
  }

  Column(
    modifier =
      modifier
        .padding(12.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(Color.Black.copy(alpha = 0.6f))
        .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    OverlayRow("FPS", fps)
    OverlayRow("Dropped", dropped)
    OverlayRow("Cache", cache)
    OverlayRow("Memory", memory)
    OverlayRow("Speed", speed)
    OverlayRow("Decoder", decoder)
  }
}

@Composable
private fun OverlayRow(
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      color = Color.White.copy(alpha = 0.7f),
      style = MaterialTheme.typography.labelSmall,
      fontFamily = FontFamily.Monospace,
    )
    Text(
      text = value,
      color = Color.White,
      style = MaterialTheme.typography.labelSmall,
      fontFamily = FontFamily.Monospace,
    )
  }
}
