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
import com.viceren.tplayer.domain.ai.SubtitleSegment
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
        while (isActive) {
          delay(windowSeconds.coerceIn(5, 30) * 1000L)
          if (isPaused()) continue
          val posMs = currentPositionMs()
          if (posMs - cursorMs < 3_000L) continue
          val toMs = (posMs - 400L).coerceAtLeast(cursorMs + 1_000L)

          val result: Result<List<SubtitleSegment>> = runCatching {
            val samples = opened.readWindow(cursorMs, toMs)
            if (samples == null) emptyList<SubtitleSegment>() else opened.recognizeWindowWithTokens(samples, cursorMs, toMs)
          }
          result.onSuccess { newSegments ->
            val newCues = newSegments.map { it.toCue() }
            if (newCues.isNotEmpty()) {
              cues += newCues
              runCatching { file.writeText(transcriber.buildSrt(cues)) }
                .onFailure { Log.w(TAG, "write live subtitle failed: ${it.message}") }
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
