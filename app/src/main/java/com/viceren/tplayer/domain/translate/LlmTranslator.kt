package com.viceren.tplayer.domain.translate

import android.util.Log
import com.viceren.tplayer.preferences.SubtitlesPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地 GGUF 大模型翻译（自编译 llama.cpp JNI）。
 *
 * 默认模型：腾讯 Hy-MT2-1.8B 1.25-bit（Muum 同款，约 440MB），
 * 也支持任意指令跟随的 GGUF 模型（含 Q4_K_M / 7B 备选）。
 * 完全离线运行，并把前几行原文作为上下文一起送入模型，提升字幕连贯性。
 */
class LlmTranslator(
  private val preferences: SubtitlesPreferences,
  private val context: android.content.Context,
) : SubtitleTranslator {
  private val mutex = Mutex()

  @Volatile
  private var loadedPath: String? = null

  @Volatile
  private var handle: Long = 0L

  @Volatile
  private var loadFailed = false

  override suspend fun prepare(sourceLang: String, targetLang: String) {
    withContext(Dispatchers.IO) { ensureLoaded() }
  }

  override suspend fun translateBatch(
    texts: List<String>,
    sourceLang: String,
    targetLang: String,
    context: List<String>,
    after: List<String>,
  ): List<String> = withContext(Dispatchers.IO) {
    if (texts.isEmpty()) return@withContext emptyList()
    mutex.withLock {
      // 模型不可用返回空串：调用方计入失败并回退原文，同时暴露失败，
      // 而不是静默输出原文让人误以为翻译生效。
      if (!ensureLoaded()) return@withLock List(texts.size) { "" }
      runCatching {
        translateInternal(texts, sourceLang, targetLang, context, after)
      }.getOrElse {
        Log.w("LlmTranslator", "translate failed: ${it.message}")
        texts
      }
    }
  }

  private fun translateInternal(
    texts: List<String>,
    sourceLang: String,
    targetLang: String,
    context: List<String>,
    after: List<String> = emptyList(),
  ): List<String> {
    val contextLines = context
      .filter { it.isNotBlank() }
      .takeLast(preferences.llmContextLines.get().coerceIn(0, 10))

    val sourceName = languageName(sourceLang)
    val targetName = languageName(targetLang)
    val system = buildString {
      append("You are a professional subtitle translator. ")
      append("Translate dialogue lines from $sourceName to $targetName. ")
      append("Keep the original meaning, tone and names. Do not add explanations. ")
      append("Preserve the exact number of lines and their order. ")
      append("Output only the translated lines, one per line, without numbering or quotes.")
    }
    val window = preferences.llmContextLines.get().coerceIn(0, 10)
    val afterLines = after
      .filter { it.isNotBlank() }
      .take(window)
    val contextBlock = buildString {
      if (contextLines.isNotEmpty()) {
        append("Previous dialogue for context (do not translate it):").append("\n")
        contextLines.forEach { append("- ").append(it).append("\n") }
      }
      if (afterLines.isNotEmpty()) {
        append("Following dialogue for context (do not translate it):").append("\n")
        afterLines.forEach { append("- ").append(it).append("\n") }
      }
    }.trimEnd()
    val user = buildString {
      if (contextBlock.isNotEmpty()) {
        append(contextBlock).append("\n\n")
      }
      append("Translate the following ${texts.size} subtitle line(s) into $targetName.\n")
      append("Return exactly ${texts.size} line(s), one translation per line, no numbering.\n\n")
      texts.forEachIndexed { index, line ->
        append(index + 1).append(". ").append(line).append('\n')
      }
    }

    val raw = LlamaNative.generate(
      handle = handle,
      system = system,
      user = user,
      maxTokens = preferences.llmMaxTokens.get().coerceIn(32, 2048),
      temperature = preferences.llmTemperature.get().coerceIn(0f, 1.5f),
      topK = 40,
      topP = 0.9f,
      repeatPenalty = 1.05f,
    ).trim()
      .removePrefix("```")
      .removeSuffix("```")
      .trim()

    if (raw.isEmpty()) {
      Log.w("LlmTranslator", "empty model output")
      return texts
    }

    val parsed = parseNumbered(raw, texts.size)
    if (parsed != null) return parsed

    // 没按编号输出时，按行读取；行数一致才采用，否则退回原文避免错位
    val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.size == texts.size) return lines

    Log.w("LlmTranslator", "line count mismatch: expected ${texts.size}, got ${lines.size}")
    return texts
  }

  /** 解析 “1. 译文” 这种编号输出；数量不匹配返回 null。 */
  private fun parseNumbered(raw: String, expected: Int): List<String>? {
    val regex = Regex("""^\s*(\d+)\s*[.)、:：]\s*(.*)$""")
    val items = mutableListOf<String>()
    for (line in raw.lines()) {
      val match = regex.find(line) ?: continue
      items.add(match.groupValues[2].trim())
    }
    if (items.size != expected) return null
    return items.map { it.ifBlank { "" } }
  }

  /** 在模型目录（filesDir/llm）中寻找可用的 GGUF：默认预设优先，其次按体积取最大。 */
  private fun discoverModelFile(): File? {
    val dir = File(context.filesDir, "llm")
    if (!dir.isDirectory) return null
    val defaultName = LlmModelStore.DEFAULT_FILE_NAME
    val defaultFile = File(dir, defaultName)
    if (defaultFile.isFile && defaultFile.length() >= 100L * 1024 * 1024) return defaultFile
    return runCatching {
      dir.listFiles { f -> f.isFile && f.name.endsWith(".gguf", true) }
        ?.filter { it.length() >= 100L * 1024 * 1024 && it.name != defaultName }
        ?.maxByOrNull { it.length() }
    }.getOrNull()
  }

  private fun ensureLoaded(): Boolean {
    var path = preferences.llmModelPath.get()
    // 模型路径为空时自动发现：默认预设文件（如 1.25Bit）优先，其次是目录里
    // 已下载的 GGUF（含旧版 Q4 模型）。避免"已下载模型但翻译不生效"。
    if (path.isBlank()) {
      val discovered = discoverModelFile()
      if (discovered != null) {
        path = discovered.absolutePath
        preferences.llmModelPath.set(path)
        preferences.llmModelName.set(discovered.name)
        Log.i("LlmTranslator", "auto-discovered model: ${discovered.name}")
      }
    }
    if (path.isBlank()) {
      Log.w("LlmTranslator", "no translation model configured or found")
      loadFailed = true
      return false
    }
    if (path == loadedPath && handle != 0L && !loadFailed) return true
    if (!File(path).isFile) {
      Log.w("LlmTranslator", "model file not found: $path")
      loadFailed = true
      return false
    }
    // 加载前探测 GGUF 头：超出预编译内核支持范围（llama.cpp PR #22836 + STQ1_0=42）的
    // 张量类型提前失败并给出明确原因，而不是让原生层静默返回 0。
    GgufProbe.probe(File(path))?.let { p ->
      if (p.valid && !p.compatible) {
        Log.e(
          "LlmTranslator",
          "model format not supported: arch=${p.arch}, tensorTypes=${p.tensorTypes} " +
            "(unsupported=${p.unsupportedTypes}); kernel supports ${GgufProbe.SUPPORTED_TYPES}",
        )
        loadFailed = true
        return false
      }
    }
    if (!LlamaNative.isAvailable()) {
      Log.e("LlmTranslator", "libtplayer_llm.so not available")
      loadFailed = true
      return false
    }
    return runCatching {
      if (handle != 0L) {
        LlamaNative.free(handle)
        handle = 0L
      }
      val threads = preferences.llmThreads.get().coerceIn(1, 8)
      // 自动 GPU / 强制 CPU 由偏好控制；GPU 加载失败时下方会回退到 CPU
      val gpuLayers = if (!preferences.llmForceCpu.get() && LlamaNative.supportsGpu()) 99 else 0
      var newHandle = LlamaNative.load(
        modelPath = path,
        threads = threads,
        contextSize = 4096,
        flashAttention = true,
        gpuLayers = gpuLayers,
      )
      if (newHandle == 0L && gpuLayers != 0) {
        Log.w("LlmTranslator", "GPU offload failed, retrying on CPU")
        newHandle = LlamaNative.load(
          modelPath = path,
          threads = threads,
          contextSize = 4096,
          flashAttention = true,
          gpuLayers = 0,
        )
      }
      if (newHandle == 0L) {
        loadFailed = true
        return false
      }
      handle = newHandle
      loadedPath = path
      loadFailed = false
      Log.i("LlmTranslator", "loaded ${LlamaNative.modelInfo(newHandle)} threads=${preferences.llmThreads.get()}")
      true
    }.getOrElse {
      Log.e("LlmTranslator", "failed to load ${File(path).name}: ${it.message}")
      loadFailed = true
      false
    }
  }

  private fun languageName(code: String): String = when (code.lowercase()) {
    "auto", "" -> "the detected source language"
    "zh", "zh-cn", "zh-hans" -> "Simplified Chinese"
    "zh-tw", "zh-hant", "zh-hk" -> "Traditional Chinese"
    "en" -> "English"
    "ja" -> "Japanese"
    "ko" -> "Korean"
    "fr" -> "French"
    "de" -> "German"
    "es" -> "Spanish"
    "ru" -> "Russian"
    "pt" -> "Portuguese"
    "it" -> "Italian"
    "ar" -> "Arabic"
    "th" -> "Thai"
    "vi" -> "Vietnamese"
    else -> code
  }

  override fun close() {
    if (handle != 0L) {
      LlamaNative.free(handle)
      handle = 0L
    }
    loadedPath = null
  }
}
