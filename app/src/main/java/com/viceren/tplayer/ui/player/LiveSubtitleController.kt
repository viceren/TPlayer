package com.viceren.tplayer.ui.player

import android.content.Context
import android.net.Uri
import android.util.Log
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.viceren.tplayer.domain.ai.AiSubtitleTranscriber
import com.viceren.tplayer.domain.ai.OnlineAsrClient
import com.viceren.tplayer.domain.ai.SubtitleCue
import java.io.File

/**
 * 实时字幕控制器。
 *
 * 播放过程中每隔固定时间抽取最近一段音频，调用本地/在线 ASR 识别，
 * 把增量结果写入一份字幕文件，再交给 MPV 作为外挂字幕加载。
 *
 * 延迟约为“窗口时长 + 识别耗时”，适合本地文件；网络流每次重开抽流较慢。
 */
class LiveSubtitleController(
  private val context: Context,
  private val transcriber: AiSubtitleTranscriber,
) {
  companion object {
    private const val TAG = "LiveSubtitleController"
  }

  private var job: Job? = null
  private var subtitleFile: File? = null
  private val cues = mutableListOf<SubtitleCue>()
  private var writtenCueCount = 0

  /** 字幕文件首次生成或内容更新时回调（UI 负责 sub-add / sub-reload） */
  var onFileUpdated: ((File) -> Unit)? = null
  var onError: ((String) -> Unit)? = null

  val isRunning: Boolean get() = job?.isActive == true

  fun start(
    scope: CoroutineScope,
    videoUri: Uri,
    modelId: String,
    onlineConfig: OnlineAsrClient.Config?,
    windowSeconds: Int,
    language: String = "auto",
  ) {
    stop()
    cues.clear()
    writtenCueCount = 0
    val file = File(context.cacheDir, "live_sub_${System.currentTimeMillis()}.srt")
    runCatching { file.writeText("") }
    subtitleFile = file

    job = scope.launch(Dispatchers.IO) {
      // 打开一次会话后常驻复用：不为每个窗口重新 open 媒体 / 加载模型。
      val opened = transcriber.openSession(videoUri, modelId, onlineConfig, language)
        .getOrElse { e ->
          Log.w(TAG, "open session failed: ${e.message}")
          withContext(Dispatchers.Main) { onError?.invoke(e.message ?: "Realtime subtitle failed") }
          return@launch
        }
      try {
        var cursorMs = currentPositionMs()
        var lastPositionMs = cursorMs
        var lastWallMs = System.currentTimeMillis()
        var wasPaused = isPaused()
        val windowMs = windowSeconds.coerceIn(1, 30) * 1000L
        while (isActive) {
          // 短轮询用于及时发现暂停/seek；实际识别仍按窗口长度触发。
          delay(500L)
          val nowWallMs = System.currentTimeMillis()
          val wallDelta = (nowWallMs - lastWallMs).coerceAtLeast(0L)
          val posMs = currentPositionMs()
          val paused = isPaused()

          // 暂停、恢复或用户拖动进度后，旧游标已失去意义。直接从当前位置开始，
          // 不补读暂停期间或 seek 跨越的几分钟音频。识别耗时很长时，播放位置也会
          // 正常前进，因此用墙上时间估算合理位移，避免把识别期间的推进误判为 seek。
          val expectedAdvance = if (wasPaused) 0L else wallDelta
          val positionDelta = posMs - lastPositionMs
          val seekJump = kotlin.math.abs(positionDelta - expectedAdvance) > 5_000L
          if (seekJump || wasPaused != paused) {
            cursorMs = (posMs - 300L).coerceAtLeast(0L)
            lastPositionMs = posMs
            lastWallMs = nowWallMs
            wasPaused = paused
            continue
          }
          lastPositionMs = posMs
          lastWallMs = nowWallMs
          if (paused) continue
          if (posMs - cursorMs < windowMs) continue

          // 识别速度跟不上播放时丢弃过期窗口，优先处理当前语音，避免越追越远。
          if (posMs - cursorMs > windowMs * 3) {
            cursorMs = (posMs - windowMs).coerceAtLeast(0L)
          }
          val toMs = (posMs - 300L).coerceAtLeast(cursorMs + 500L)
          val fromMs = cursorMs

          runCatching {
            val samples = opened.readWindow(fromMs, toMs)
              ?: return@runCatching emptyList<SubtitleCue>()
            opened.recognizeWindow(samples, fromMs, toMs)
          }.onSuccess { newCues ->
            if (newCues.isNotEmpty()) {
              cues += newCues
              runCatching {
                file.appendText(transcriber.buildSrt(newCues, startIndex = writtenCueCount))
                writtenCueCount += newCues.size
              }.onFailure { Log.w(TAG, "write live subtitle failed: ${it.message}") }
              withContext(Dispatchers.Main) { onFileUpdated?.invoke(file) }
            }
          }.onFailure { e ->
            Log.w(TAG, "live window failed: ${e.message}")
            withContext(Dispatchers.Main) { onError?.invoke(e.message ?: "Realtime subtitle failed") }
          }
          cursorMs = toMs
        }
      } finally {
        runCatching { opened.close() }
      }
    }
  }

  fun stop() {
    job?.cancel()
    job = null
  }

  fun release() {
    stop()
    subtitleFile?.delete()
    subtitleFile = null
    cues.clear()
    onFileUpdated = null
    onError = null
  }

  private fun currentPositionMs(): Long =
    ((MPVLib.getPropertyString("time-pos")?.toDoubleOrNull() ?: 0.0) * 1000L).toLong()

  private fun isPaused(): Boolean =
    MPVLib.getPropertyString("pause") == "yes"
}
