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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `is`.xyz.mpv.MPVLib
import com.viceren.tplayer.R
import android.util.Log
import com.viceren.tplayer.domain.ai.AiSubtitleService
import com.viceren.tplayer.preferences.SubtitlesPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
  // 临时轨是否已添加存放在服务状态里：面板会随控制区自动隐藏而销毁重建，
  // 用 remember 会丢失，导致重复 sub-add。
  // 实时字幕统一显示在视频画面内（不进黑边区）并缩小字号，结束后恢复用户设置
  var savedSubStyle by remember { mutableStateOf<Map<String, String>?>(null) }
  // 被 AI 实时轨临时覆盖的字幕属性
  val overridableProps = listOf(
    "sub-font-size",
    "sub-pos",
    "sub-use-margins",
    "sub-visibility",
    "secondary-sub-font-size",
    "secondary-sub-use-margins",
  )

  fun restoreSubtitleStyle() {
    savedSubStyle?.forEach { (key, value) ->
      if (value.isNotEmpty()) runCatching { MPVLib.setPropertyString(key, value) }
    }
    savedSubStyle = null
  }

  fun applyLiveAiSubtitleStyle() {
    if (savedSubStyle == null) {
      savedSubStyle = overridableProps.associateWith { MPVLib.getPropertyString(it).orEmpty() }
    }
    val base = savedSubStyle?.get("sub-font-size")?.toFloatOrNull() ?: 55f
    // 与成品轨一致：用户字号的 80%（默认 55 → 44），上限 50、下限 28，
    // 明显小于默认大字号又不至于影响阅读
    val size = (base * 0.8f).toInt().coerceIn(28, 50).toString()
    runCatching {
      MPVLib.setPropertyString("sub-font-size", size)
      MPVLib.setPropertyString("sub-pos", "94")
      // 字幕贴视频画面底部，不进黑边区
      MPVLib.setPropertyString("sub-use-margins", "no")
      // 用户可能手动关过字幕显示（sid=no / visibility=no），AI 实时轨必须显式打开，
      // 否则轨加上了也看不见——这正是"有进度无字幕"的隐蔽原因之一
      MPVLib.setPropertyString("sub-visibility", "yes")
      MPVLib.setPropertyString("secondary-sub-font-size", size)
      MPVLib.setPropertyString("secondary-sub-use-margins", "no")
    }
  }

  /** MPV 是否还保有 AI 实时轨（换文件/重载后旧轨可能已被丢弃） */
  fun liveTrackExists(): Boolean = runCatching {
    val count = MPVLib.getPropertyString("track-list/count")?.toIntOrNull() ?: 0
    (0 until count).any { i ->
      MPVLib.getPropertyString("track-list/$i/external-filename")
        ?.contains("ai_live_display") == true
    }
  }.getOrDefault(false)

  // 原文 / 译文 / 双语三种模式都使用画面内样式
  LaunchedEffect(mode, state.running) { applyLiveAiSubtitleStyle() }

  DisposableEffect(Unit) {
    onDispose {
      // 生成仍在进行或临时轨还在：恢复用户字幕偏好（面板重建后会重新应用画面内样式）；
      // 生成已结束且临时轨被成品流程移除：样式由 Activity 的成品轨接管，不要恢复
      val s = AiSubtitleService.state.value
      if (liveTrackExists() || s.running) restoreSubtitleStyle()
    }
  }

  /** 记录 AI 实时轨在下拉框中的 sid */
  fun rememberLiveSid() {
    val count = MPVLib.getPropertyString("track-list/count")?.toIntOrNull() ?: return
    for (i in 0 until count) {
      val filename = MPVLib.getPropertyString("track-list/$i/external-filename") ?: continue
      if (!filename.contains("ai_live_display")) continue
      val id = MPVLib.getPropertyString("track-list/$i/id")?.toIntOrNull() ?: return
      AiSubtitleService.updateLiveSid(id)
      return
    }
  }

  /** 按字幕轨名称查找 sid；找不到返回 -1 */
  fun findSubtitleIdByName(name: String): Int {
    val count = MPVLib.getPropertyString("track-list/count")?.toIntOrNull() ?: return -1
    for (i in 0 until count) {
      val type = MPVLib.getPropertyString("track-list/$i/type") ?: continue
      if (type != "sub") continue
      val title = MPVLib.getPropertyString("track-list/$i/title")
      if (title == name) {
        return MPVLib.getPropertyString("track-list/$i/id")?.toIntOrNull() ?: -1
      }
    }
    return -1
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

  // 选取第一个已有内容的文件：翻译批次完成前 combined/translated 还是空文件，
  // 先回退显示原文，避免画面长时间无字幕
  fun pickReady(vararg files: File?): File? =
    files.filterNotNull().firstOrNull { it.isFile && it.length() > 0L }

  // 双语成品（原文+译文两行）是否已就绪
  val combinedReady = state.combinedFile?.let { it.isFile && it.length() > 0L } == true

  val source = when (mode) {
    0 -> pickReady(state.partialFile)
    1 -> pickReady(state.translatedFile, state.partialFile)
    else -> pickReady(state.combinedFile, state.partialFile)
  }

  // 边生成边写文件会高频更新进度回调；每个回调都复制文件 + sub-reload 会让
  // MPV 反复重新解析整条字幕轨，表现为字幕持续闪烁。
  // 改为固定间隔轮询文件长度：仅内容真正变化才刷新，mode 切换（source 变化）时立即生效。
  LaunchedEffect(source) {
    var lastLength = -1L
    while (true) {
      val src = source
      val justAdded = !AiSubtitleService.state.value.liveTrackAdded
      val ready = src != null && src.isFile && src.length() > 0L
      val length = if (ready) src!!.length() else -1L
      // 轨道可能被 MPV 丢弃（换文件/重载），此时即使内容没变也要补挂，否则画面无字幕
      val trackMissing = ready && !liveTrackExists()
      if (ready && (justAdded || length != lastLength || trackMissing)) {
        val target = File(context.cacheDir, "ai_live_display.srt")
        withContext(Dispatchers.IO) {
          runCatching {
            val tmp = File(context.cacheDir, "ai_live_display.tmp")
            src!!.copyTo(tmp, overwrite = true)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
          }
        }
        if (target.isFile) {
          if (justAdded || trackMissing) {
            runCatching { MPVLib.command("sub-add", target.absolutePath, "select", "AI") }
            AiSubtitleService.markLiveTrackAdded()
            // 新增轨道后需要等 MPV 更新 track-list，再记录 sid 供双语模式选轨
            withContext(Dispatchers.IO) {
              delay(300)
              rememberLiveSid()
              // 诊断：确认 MPV 真的收到了这条轨（排查"文件在写但画面无字幕"）
              val count = runCatching { MPVLib.getPropertyString("track-list/count") }.getOrNull()
              val sid = AiSubtitleService.state.value.liveSid
              Log.i("AiSubtitleLivePanel", "live track added: file=${target.name} tracks=$count sid=$sid bytes=${target.length()}")
            }
          } else {
            runCatching { MPVLib.command("sub-reload") }
          }
        }
        lastLength = length
      } else if (length <= 0L) {
        lastLength = -1L
      }
      delay(1200)
    }
  }

  /** 关闭译文次字幕（仅在已开启时写入，避免重复设置同一值触发重渲染） */
  fun disableSecondarySubtitle() {
    val current = runCatching { MPVLib.getPropertyInt("secondary-sid") }.getOrNull()
    if (current != null && current > 0) {
      runCatching { MPVLib.setPropertyString("secondary-sid", "no") }
    }
  }

  // 双语显示：AI 实时轨为主，译文轨为次；关闭后恢复单轨
  // 顺序跟随偏好：译文在上时次字幕贴顶显示
  val translationFirst = preferences.bilingualOrder.get() ==
    SubtitlesPreferences.BilingualOrder.TranslationFirst
  LaunchedEffect(mode, state.liveSid, state.originalProgress, state.translationProgress, translationFirst, combinedReady) {
    var liveSid = state.liveSid
    // liveSid 只在实际取到后才纠正选中轨；轨道刚添加时 MPV 可能还没更新
    // track-list（大文件/慢设备），此时周期性重试，避免 sid 永远为 -1
    // 导致主字幕轨不被选中、画面无字幕。
    var sidRetries = 0
    while (liveSid < 0 && sidRetries < 20) {
      if (sidRetries > 0) delay(500)
      sidRetries++
      rememberLiveSid()
      liveSid = AiSubtitleService.state.value.liveSid
    }
    // 无论哪种模式，主轨都必须指向 AI 实时轨；控制区重建或切换成品字幕
    // 都会把 sid 改掉，这里持续纠正，否则画面看不到字幕。
    // 重复 setPropertyInt("sid") 会让 MPV 重置字幕渲染导致闪烁，
    // 因此先读当前值，只有确实不同才写。
    if (liveSid >= 0) {
      val current = runCatching { MPVLib.getPropertyInt("sid") }.getOrNull()
      if (current != liveSid) runCatching { MPVLib.setPropertyInt("sid", liveSid) }
    }
    if (mode != 2) {
      disableSecondarySubtitle()
      return@LaunchedEffect
    }
    // 双语成品本身已含原文+译文两行，就绪后关闭次字幕，避免译文重复显示
    if (combinedReady) {
      disableSecondarySubtitle()
      return@LaunchedEffect
    }
    val transSid = findSubtitleIdByName("AI-Trans")
    if (liveSid < 0 || transSid < 0) return@LaunchedEffect
    // 主字幕固定为 AI 实时轨（当前模式的内容），译文轨作为次字幕叠加
    val currentSecondary = runCatching { MPVLib.getPropertyInt("secondary-sid") }.getOrNull()
    if (currentSecondary != transSid) {
      runCatching {
        MPVLib.setPropertyInt("secondary-sid", transSid)
        MPVLib.setPropertyString("secondary-sub-visibility", "yes")
        MPVLib.setPropertyInt("secondary-sub-pos", if (translationFirst) 0 else 100)
      }
    }
  }

  // 译文轨仅在双语叠加阶段需要；同样按文件长度变化节流刷新，避免高频 sub-reload 闪烁
  LaunchedEffect(mode, combinedReady) {
    var lastTransLength = -1L
    while (true) {
      val needSecondary = mode == 2 && !combinedReady
      if (!needSecondary) {
        lastTransLength = -1L
        delay(1200)
        continue
      }
      val transFile = AiSubtitleService.state.value.translatedFile
      val length = if (transFile != null && transFile.isFile) transFile.length() else -1L
      if (length > 0L && length != lastTransLength) {
        if (findSubtitleIdByName("AI-Trans") < 0) {
          withContext(Dispatchers.IO) {
            runCatching { MPVLib.command("sub-add", transFile!!.absolutePath, "auto", "AI-Trans") }
          }
        } else {
          runCatching { MPVLib.command("sub-reload") }
        }
        lastTransLength = length
      }
      delay(1200)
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
        if (state.translationEnabled) {
          ModeChip("双语", mode == 2) { mode = 2 }
        }
        Spacer(Modifier.weight(1f))
        // 生成中临时切换同步翻译：改偏好后下次生成生效，此处提示当前状态
        TextButton(
          onClick = { preferences.translateDuringGeneration.set(!preferences.translateDuringGeneration.get()) },
        ) {
          Text(
            if (state.translationEnabled) "翻译：开" else "翻译：关",
            color = if (state.translationEnabled) Color(0xFF8AF5A8) else Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelMedium,
          )
        }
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
          Text(
            stringResource(R.string.stop),
            color = Color(0xFFFF8A80),
            style = MaterialTheme.typography.labelMedium,
          )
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
        // 翻译进度在走但一条都没译出来：引擎/模型不可用，明确提示而不是
        // 让用户看着"双语"模式干等（LLM 需先在设置里下载模型）
        if (state.translatedCues == 0 && state.translationProgress > 0.05f) {
          Text(
            "译文尚未生效：请检查翻译引擎（本地 LLM 需先下载模型）",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFFB74D),
          )
        }
        // 转写早已开始、译文还是 0 且一条都没译出来：本地 LLM 首次调用要加载
        // 数百 MB 模型，这一步可能要好几分钟；明确告知而不是显示 0% 让人以为坏了
        val startedFor = System.currentTimeMillis() - state.startedAtMs
        if (state.translatedCues == 0 && state.translationProgress <= 0.001f &&
            startedFor > 20_000L
        ) {
          Text(
            "翻译引擎准备中（本地模型首次加载较慢）或未生效，请检查翻译设置",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFFB74D),
          )
        }
      }
      // 转写在跑但连续多块没有字幕产出：音轨/模型/语种问题，提前暴露
      state.noSpeechWarning?.let { warning ->
        Text(
          warning,
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFFFF8A80),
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
