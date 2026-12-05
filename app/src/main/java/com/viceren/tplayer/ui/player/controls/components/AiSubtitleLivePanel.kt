package com.viceren.tplayer.ui.player.controls.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `is`.xyz.mpv.MPVLib
import com.viceren.tplayer.domain.ai.AiSubtitleService
import com.viceren.tplayer.preferences.SubtitlesPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import java.io.File

/**
 * 播放器内的 AI 字幕实时面板。
 *
 * 生成任务每完成一块就刷新部分字幕文件；这里把当前选择的轨道
 * （原文 / 译文 / 双语）复制到固定文件并交给 MPV，实现边生成边显示。
 */
@Composable
fun AiSubtitleLivePanel(modifier: Modifier = Modifier) {
  val state by AiSubtitleService.state.collectAsState()
  if (!state.running || state.partialFile == null) return

  val context = LocalContext.current
  val preferences = koinInject<SubtitlesPreferences>()

  var mode by remember { mutableIntStateOf(2) }
  var added by remember(state.videoUri) { mutableStateOf(false) }
  // 双语时临时缩小字号并上移，结束后恢复用户设置
  var savedFontSize by remember { mutableStateOf<String?>(null) }
  var savedSubPos by remember { mutableStateOf<String?>(null) }

  fun restoreSubtitleStyle() {
    savedFontSize?.let { runCatching { MPVLib.setPropertyString("sub-font-size", it) } }
    savedSubPos?.let { runCatching { MPVLib.setPropertyString("sub-pos", it) } }
    savedFontSize = null
    savedSubPos = null
  }

  DisposableEffect(Unit) { onDispose { restoreSubtitleStyle() } }

  LaunchedEffect(mode) {
    if (mode != 2) {
      restoreSubtitleStyle()
      return@LaunchedEffect
    }
    if (savedFontSize == null) savedFontSize = MPVLib.getPropertyString("sub-font-size")
    if (savedSubPos == null) savedSubPos = MPVLib.getPropertyString("sub-pos")
    val base = savedFontSize?.toFloatOrNull() ?: 55f
    runCatching {
      MPVLib.setPropertyString(
        "sub-font-size",
        (base * 0.75f).coerceAtLeast(20f).toInt().toString(),
      )
      MPVLib.setPropertyString("sub-pos", "94")
    }
  }

  LaunchedEffect(state.videoUri, state.running) {
    if (state.running) {
      mode = when {
        !state.translationEnabled -> 0
        preferences.bilingualSubtitlesEnabled.get() -> 2
        else -> 1
      }
    }
  }

  val source = when (mode) {
    0 -> state.partialFile
    1 -> state.translatedFile ?: state.partialFile
    else -> state.combinedFile ?: state.translatedFile ?: state.partialFile
  }

  LaunchedEffect(source, state.originalProgress, state.translationProgress, state.translatedFile) {
    val src = source ?: return@LaunchedEffect
    if (!src.isFile || src.length() == 0L) return@LaunchedEffect
    val target = File(context.cacheDir, "ai_live_display.srt")
    withContext(Dispatchers.IO) {
      runCatching {
        val tmp = File(context.cacheDir, "ai_live_display.tmp")
        src.copyTo(tmp, overwrite = true)
        if (target.exists()) target.delete()
        tmp.renameTo(target)
      }
    }
    if (!target.isFile) return@LaunchedEffect
    if (!added) {
      runCatching { MPVLib.command("sub-add", target.absolutePath, "select", "AI") }
      added = true
    } else {
      runCatching { MPVLib.command("sub-reload") }
    }
  }

  Surface(
    modifier = modifier.widthIn(max = 340.dp),
    color = Color.Black.copy(alpha = 0.74f),
    contentColor = Color.White,
    shape = RoundedCornerShape(14.dp),
  ) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          "AI 字幕",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))
        Text(
          "${(state.progress * 100).toInt()}%",
          style = MaterialTheme.typography.labelMedium,
          color = Color.White.copy(alpha = 0.75f),
        )
      }

      Spacer(Modifier.height(6.dp))

      Row(verticalAlignment = Alignment.CenterVertically) {
        ModeChip("原文", mode == 0) { mode = 0 }
        ModeChip("译文", mode == 1) { mode = 1 }
        ModeChip("双语", mode == 2) { mode = 2 }
        Spacer(Modifier.weight(1f))
        TextButton(
          onClick = {
            runCatching {
              context.startService(
                Intent(context, AiSubtitleService::class.java)
                  .setAction(AiSubtitleService.ACTION_CANCEL),
              )
            }
          },
        ) {
          Text("停止", color = Color(0xFFFF8A80), style = MaterialTheme.typography.labelMedium)
        }
      }

      if (state.translationEnabled) {
        Text(
          "原文 ${(state.originalProgress * 100).toInt()}% · " +
            "译文 ${(state.translationProgress * 100).toInt()}% · " +
            "剩余 ${formatEta(state.etaMs)}",
          style = MaterialTheme.typography.labelSmall,
          color = Color.White.copy(alpha = 0.7f),
        )
      }

      Spacer(Modifier.height(6.dp))
      if (state.originalProgress <= 0.001f) {
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth(),
          color = MaterialTheme.colorScheme.primary,
        )
      } else {
        LinearProgressIndicator(
          progress = { state.progress },
          modifier = Modifier.fillMaxWidth(),
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun ModeChip(text: String, selected: Boolean, onClick: () -> Unit) {
  Text(
    text = text,
    modifier = Modifier
      .padding(end = 6.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(
        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else Color.White.copy(alpha = 0.08f),
      )
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 5.dp),
    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
    style = MaterialTheme.typography.labelMedium,
  )
}

private fun formatEta(ms: Long): String {
  if (ms <= 0L) return "--:--"
  val totalSeconds = (ms / 1000).coerceAtLeast(0)
  return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}
