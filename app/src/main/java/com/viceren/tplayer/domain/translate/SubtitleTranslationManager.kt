package com.viceren.tplayer.domain.translate

import com.viceren.tplayer.domain.ai.AiSubtitleTranscriber
import com.viceren.tplayer.domain.ai.SubtitleCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * 字幕翻译调度器（P2）。
 *
 * 负责：读取字幕文件 → 解析为 cue 列表 → 按批调用翻译引擎 → 写回新字幕文件。
 * 支持 SRT / VTT / ASS 的读取与写出；翻译时保留时间轴与序号，只替换文本。
 */
class SubtitleTranslationManager(
  private val mlKitTranslator: MlKitTranslator,
  private val googleTranslator: GoogleTranslator,
  private val bingTranslator: BingTranslator,
  private val llmTranslator: LlmTranslator,
) {
  companion object {
    private const val TAG = "SubtitleTranslation"
  }

  /** 翻译进度：stage = prepare / translate / write */
  data class Progress(val stage: String, val done: Int, val total: Int) {
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
  }

  private fun translatorFor(engine: String): SubtitleTranslator = when (engine.uppercase(Locale.US)) {
    "GOOGLE" -> googleTranslator
    "BING" -> bingTranslator
    "LLM" -> llmTranslator
    else -> mlKitTranslator
  }

  /**
   * 翻译字幕文件。
   *
   * @param sourceFile 原字幕文件
   * @param targetLang 目标语言（ISO 639-1）
   * @param engine     MLKIT / GOOGLE / BING
   * @param sourceLang 源语言，"auto" 自动
   * @param targetFile 输出文件；null 时放在同目录同名 .<lang>.srt
   */
  suspend fun translate(
    sourceFile: File,
    targetLang: String,
    engine: String,
    sourceLang: String = "auto",
    targetFile: File? = null,
    batchSize: Int = 40,
    onProgress: (Progress) -> Unit = {},
  ): Result<File> = withContext(Dispatchers.IO) {
    try {
      if (!sourceFile.exists()) {
        return@withContext Result.failure(IllegalStateException("Subtitle file not found"))
      }
      val raw = sourceFile.readText()
      val ext = sourceFile.extension.lowercase(Locale.US)
      val doc = SubtitleDocument.parse(raw, ext)
        ?: return@withContext Result.failure(IllegalStateException("Unsupported subtitle format: $ext"))
      if (doc.cues.isEmpty()) {
        return@withContext Result.failure(IllegalStateException("No subtitle lines found"))
      }

      val translator = translatorFor(engine)
      onProgress(Progress("prepare", 0, doc.cues.size))
      translator.prepare(sourceLang, targetLang)

      // 只翻译有文本的行，空行原样保留
      val translatable = doc.cues.withIndex().filter { it.value.text.isNotBlank() }
      val total = translatable.size
      val translatedTexts = ArrayList<String>(total)
      var done = 0
      // 上下文窗口：前 5 行 + 后 5 行（Muum 同款 Previous/Following dialogue），
      // 让引擎理解对话语境，人称与语气翻译更稳定。
      val window = 5
      var cursor = 0
      val step = batchSize.coerceIn(5, 200)
      while (cursor < translatable.size) {
        currentCoroutineContext().ensureActive()
        val end = (cursor + step).coerceAtMost(translatable.size)
        val batch = translatable.subList(cursor, end).toList()
        val before = translatable
          .subList((cursor - window).coerceAtLeast(0), cursor)
          .map { it.value.text }
        val afterList = translatable
          .subList(end, (end + window).coerceAtMost(translatable.size))
          .map { it.value.text }
        val result = runCatching {
          translator.translateBatch(
            batch.map { it.value.text },
            sourceLang,
            targetLang,
            context = before,
            after = afterList,
          )
        }.getOrElse { List(batch.size) { "" } }
        translatedTexts.addAll(result)
        cursor = end
        done += batch.size
        onProgress(Progress("translate", done, total))
      }

      // 按原始顺序回填
      val outCues = ArrayList<SubtitleCue>(doc.cues.size)
      var ti = 0
      for (cue in doc.cues) {
        if (cue.text.isBlank()) {
          outCues.add(cue)
        } else {
          val translated = translatedTexts.getOrNull(ti).orEmpty()
          ti++
          outCues.add(cue.copy(text = translated.ifBlank { cue.text }))
        }
      }

      val out = targetFile ?: File(
        sourceFile.parentFile,
        "${sourceFile.nameWithoutExtension}.$targetLang." +
          (if (ext == "vtt" || ext == "ass") ext else "srt"),
      )
      val text = serialize(outCues, ext, doc.assHeader)
      out.writeText(text)
      onProgress(Progress("write", total, total))
      Result.success(out)
    } catch (e: Exception) {
      android.util.Log.e(TAG, "translate failed: ${e.message}", e)
      Result.failure(e)
    }
  }

  /**
   * 流式翻译：只翻译新产生的 cue，返回与输入等长的译文 cue（时间轴不变）。
   * 供“边转写边翻译”使用，避免整片转完再翻译。
   */
  suspend fun translateCues(
    cues: List<SubtitleCue>,
    targetLang: String,
    engine: String,
    sourceLang: String = "auto",
    context: List<String> = emptyList(),
    after: List<String> = emptyList(),
  ): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
    try {
      if (cues.isEmpty()) return@withContext Result.success(emptyList())
      val translator = translatorFor(engine)
      translator.prepare(sourceLang, targetLang)
      val translatable = cues.withIndex().filter { it.value.text.isNotBlank() }
      if (translatable.isEmpty()) return@withContext Result.success(cues)
      val translated = runCatching {
        translator.translateBatch(
          translatable.map { it.value.text },
          sourceLang,
          targetLang,
          context = context,
          after = after,
        )
      }.getOrElse { List(translatable.size) { "" } }
      var i = 0
      val out = cues.map { cue ->
        if (cue.text.isBlank()) {
          cue
        } else {
          val text = translated.getOrNull(i).orEmpty().ifBlank { cue.text }
          i++
          cue.copy(text = text)
        }
      }
      Result.success(out)
    } catch (e: Exception) {
      android.util.Log.e(TAG, "translateCues failed: ${e.message}", e)
      Result.failure(e)
    }
  }

  /** 按目标容器格式序列化；ASS 保留原文件头部样式。 */
  fun serialize(
    cues: List<SubtitleCue>,
    format: String,
    assHeader: String? = null,
  ): String = SubtitleSerializer.serialize(cues, format, assHeader)
}

/** SRT / VTT / ASS 输出格式，独立于翻译引擎，便于本地单元测试。 */
object SubtitleSerializer {
    fun serialize(
      cues: List<SubtitleCue>,
      format: String,
      assHeader: String? = null,
    ): String = when (format.lowercase(Locale.US)) {
      "vtt" -> buildVtt(cues)
      "ass", "ssa" -> buildAss(cues, assHeader)
      else -> buildSrt(cues)
    }

    private fun buildVtt(cues: List<SubtitleCue>): String = buildString {
    append("WEBVTT\n\n")
    cues.forEach { c ->
      append(tsVtt(c.startMs)).append(" --> ").append(tsVtt(c.endMs)).append('\n')
      append(c.text).append("\n\n")
    }
  }

  fun buildSrt(cues: List<SubtitleCue>): String = buildString {
    cues.forEachIndexed { i, cue ->
      append(i + 1).append('\n')
      append(tsSrt(cue.startMs)).append(" --> ").append(tsSrt(cue.endMs)).append('\n')
      append(cue.text).append("\n\n")
    }
  }

  private fun tsSrt(ms: Long): String =
    String.format(Locale.US, "%02d:%02d:%02d,%03d", ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, ms % 1000)

  private fun buildAss(cues: List<SubtitleCue>, header: String?): String = buildString {
    if (!header.isNullOrBlank()) {
      append(header)
      if (!header.endsWith("\n")) append('\n')
      append("[Events]\n")
      append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
    } else {
      append("[Script Info]\nScriptType: v4.00+\nPlayResX: 1920\nPlayResY: 1080\n\n")
      append("[V4+ Styles]\n")
      append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
      append("Style: Default,Arial,64,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,60,60,40,1\n\n")
      append("[Events]\n")
      append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
    }
    cues.forEach { c ->
      append("Dialogue: 0,").append(tsAss(c.startMs)).append(',').append(tsAss(c.endMs))
      append(",Default,,0,0,0,,").append(c.text).append('\n')
    }
  }

  private fun tsVtt(ms: Long): String =
    String.format(Locale.US, "%02d:%02d:%02d.%03d", ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, ms % 1000)

  private fun tsAss(ms: Long): String =
    String.format(Locale.US, "%d:%02d:%02d.%02d", ms / 3600000, (ms % 3600000) / 60000, (ms % 60000) / 1000, (ms % 1000) / 10)
}

/** 解析后的字幕文档（cue 列表 + ASS 头部原样保留） */
internal class SubtitleDocument(
  val cues: List<SubtitleCue>,
  val assHeader: String? = null,
) {
  companion object {
    private val SRT_TIME = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})")

    fun parse(raw: String, ext: String): SubtitleDocument? = when (ext) {
      "vtt" -> SubtitleDocument(parseVtt(raw))
      "ass", "ssa" -> parseAss(raw)
      else -> SubtitleDocument(parseSrt(raw))
    }

    private fun msOf(h: String, m: String, s: String, frac: String): Long {
      val f = frac.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
      return h.toLong() * 3600000 + m.toLong() * 60000 + s.toLong() * 1000 + f
    }

    private fun parseSrt(raw: String): List<SubtitleCue> {
      val cues = mutableListOf<SubtitleCue>()
      val blocks = raw.replace("\r\n", "\n").split(Regex("\n{2,}"))
      for (block in blocks) {
        val lines = block.trim().lines()
        if (lines.isEmpty()) continue
        val timeLineIdx = lines.indexOfFirst { SRT_TIME.containsMatchIn(it) }
        if (timeLineIdx < 0) continue
        val m = SRT_TIME.find(lines[timeLineIdx]) ?: continue
        val g = m.groupValues
        val start = msOf(g[1], g[2], g[3], g[4])
        val end = msOf(g[5], g[6], g[7], g[8])
        val text = lines.drop(timeLineIdx + 1).joinToString("\n").trim()
        cues.add(SubtitleCue(start, end, text))
      }
      return cues
    }

    private fun parseVtt(raw: String): List<SubtitleCue> {
      val cues = mutableListOf<SubtitleCue>()
      val body = raw.replace("\r\n", "\n").substringAfter("WEBVTT", "")
      for (block in body.split(Regex("\n{2,}"))) {
        val lines = block.trim().lines()
        val timeLineIdx = lines.indexOfFirst { it.contains("-->") }
        if (timeLineIdx < 0) continue
        val m = SRT_TIME.find(lines[timeLineIdx]) ?: continue
        val g = m.groupValues
        val start = msOf(g[1], g[2], g[3], g[4])
        val end = msOf(g[5], g[6], g[7], g[8])
        val text = lines.drop(timeLineIdx + 1).joinToString("\n").trim()
        cues.add(SubtitleCue(start, end, text))
      }
      return cues
    }

    private val ASS_TIME = Regex("(\\d+):(\\d{2}):(\\d{2})[.:](\\d{1,2})")

    private fun parseAss(raw: String): SubtitleDocument? {
      val normalized = raw.replace("\r\n", "\n")
      val eventsIdx = normalized.indexOf("[Events]")
      if (eventsIdx < 0) return SubtitleDocument(emptyList(), normalized)
      val header = normalized.substring(0, eventsIdx).trimEnd()
      val eventsBody = normalized.substring(eventsIdx + "[Events]".length)
      val cues = mutableListOf<SubtitleCue>()
      for (line in eventsBody.lines()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("Dialogue:", ignoreCase = true)) continue
        // Dialogue: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text
        val payload = trimmed.substringAfter(":").trim()
        val fields = payload.split(',', limit = 10)
        if (fields.size < 10) continue
        val startM = ASS_TIME.find(fields[1]) ?: continue
        val endM = ASS_TIME.find(fields[2]) ?: continue
        fun toMs(s: MatchResult): Long {
          val v = s.groupValues
          val cs = v[4].padEnd(2, '0').take(2).toLongOrNull() ?: 0L
          return v[1].toLong() * 3600000 + v[2].toLong() * 60000 + v[3].toLong() * 1000 + cs * 10
        }
        val text = fields[9].replace("\\N", "\n").trim()
        cues.add(SubtitleCue(toMs(startM), toMs(endM), text))
      }
      return SubtitleDocument(cues, header)
    }
  }
}
