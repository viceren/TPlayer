package com.viceren.tplayer.domain.translate

import android.util.Log
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import com.viceren.tplayer.preferences.SubtitlesPreferences
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

/** 翻译引擎抽象：把一批短文本从 [sourceLang]（"auto" 表示自动）翻译到 [targetLang]。 */interface SubtitleTranslator {
  /**
   * 批量翻译，返回与输入等长的结果列表。
   * 任一元素为空串时，调用方保留原文。
   *
   * [context] 前文 / [after] 后文：仅供理解语境的参考行（不翻译、不输出），
   * 对齐 Muum Player 的 "Previous dialogue / Following dialogue" 上下文机制。
   */
  suspend fun translateBatch(
    texts: List<String>,
    sourceLang: String,
    targetLang: String,
    context: List<String> = emptyList(),
    after: List<String> = emptyList(),
  ): List<String>

  /** 可能抛出异常前的准备（如 ML Kit 下载语言包） */
  suspend fun prepare(sourceLang: String, targetLang: String) = Unit

  fun close() = Unit
}

/**
 * ML Kit 离线翻译（P2）。
 *
 * 首次使用需下载语言包（约 30MB/语言），下载后完全离线可用。
 */
class MlKitTranslator(
  private val client: OkHttpClient? = null,
) : SubtitleTranslator {
  private val translators = mutableMapOf<String, Translator>()
  private val languageIdentifier by lazy { LanguageIdentification.getClient() }

  /** ML Kit 不支持的语言必须显式失败，不能静默替换成英语造成错译。 */
  private fun mlKitCode(lang: String): String =
    TranslateLanguage.fromLanguageTag(lang.lowercase().substringBefore('-'))
      ?: throw IllegalArgumentException("ML Kit unsupported language: $lang")

  private suspend fun detectSourceLanguage(texts: List<String>): String {
    val sample = texts.filter { it.isNotBlank() }.take(8).joinToString("\n")
    if (sample.isBlank()) return "und"
    val detected = suspendCancellableCoroutine<String> { cont ->
      languageIdentifier.identifyLanguage(sample)
        .addOnSuccessListener { code -> if (cont.isActive) cont.resume(code) }
        .addOnFailureListener { e -> if (cont.isActive) cont.cancel(e) }
    }
    if (detected == "und") {
      throw IllegalStateException("Cannot detect source language; please select it manually")
    }
    return detected
  }

  private fun getOrCreate(sourceLang: String, targetLang: String): Translator {
    val src = mlKitCode(sourceLang)
    val tgt = mlKitCode(targetLang)
    val key = "$src->$tgt"
    return translators.getOrPut(key) {
      Translation.getClient(
        TranslatorOptions.Builder()
          .setSourceLanguage(src)
          .setTargetLanguage(tgt)
          .build(),
      )
    }
  }

  override suspend fun prepare(sourceLang: String, targetLang: String) {
    if (sourceLang == "auto") {
      // prepare 没有文本可用于识别；真正的语种检测在 translateBatch 中完成。
      // 这里只校验目标语言，避免把 auto 当作非法源语言提前失败。
      mlKitCode(targetLang)
      return
    }
    val translator = getOrCreate(sourceLang, targetLang)
    // 不限制 Wi-Fi，允许蜂窝网络下载语言包；失败由调用方处理
    val conditions = DownloadConditions.Builder().build()
    suspendCancellableCoroutine<Unit> { cont ->
      translator.downloadModelIfNeeded(conditions)
        .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
        .addOnFailureListener { if (cont.isActive) cont.cancel(it) }
        .addOnCanceledListener { if (cont.isActive) cont.cancel() }
    }
  }

  override suspend fun translateBatch(
    texts: List<String>,
    sourceLang: String,
    targetLang: String,
    context: List<String>,
    after: List<String>,
  ): List<String> {
    if (texts.isEmpty()) return emptyList()
    val resolvedSource = if (sourceLang == "auto") {
      detectSourceLanguage(texts).also { prepare(it, targetLang) }
    } else {
      sourceLang
    }
    val translator = getOrCreate(resolvedSource, targetLang)
    return texts.map { text ->
      // ML Kit 单条接口；空行直接返回避免请求
      if (text.isBlank()) {
        ""
      } else {
        runCatching { translator.translate(text).awaitTask() }
          .getOrElse {
            Log.w("MlKitTranslator", "translate failed: ${it.message}")
            ""
          }
      }
    }
  }

  override fun close() {
    translators.values.forEach { it.close() }
    translators.clear()
    runCatching { languageIdentifier.close() }
  }
}

/** 把 Task 转为可挂起调用 */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T =
  suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
    addOnFailureListener { e -> if (cont.isActive) cont.cancel(e) }
    addOnCanceledListener { if (cont.isActive) cont.cancel() }
  }

/**
 * Google 免费翻译接口（translate.googleapis.com/translate_a/single）。
 * 免 Key，多端点回退：googleapis.com → google.cn。
 */
class GoogleTranslator(
  private val client: OkHttpClient,
  /**
   * 翻译端点列表，按顺序 failover（#32 测试可注入化）。
   * 默认走 googleapis.com 与 google.cn——后者在国内可达性更好。
   */
  private val endpoints: List<String> = DEFAULT_ENDPOINTS,
) : SubtitleTranslator {
  private companion object {
    val DEFAULT_ENDPOINTS =
      listOf(
        "https://translate.googleapis.com/translate_a/single",
        "https://translate.google.cn/translate_a/single",
      )
  }

  override suspend fun translateBatch(
    texts: List<String>,
    sourceLang: String,
    targetLang: String,
    context: List<String>,
    after: List<String>,
  ): List<String> = withContext(Dispatchers.IO) {
    if (texts.isEmpty()) return@withContext emptyList()
    // 用换行符把多行合并成一次请求，减少网络往返
    val contextLines = context.filter { it.isNotBlank() }.takeLast(3)
    val all = contextLines + texts
    val joined = all.joinToString("\n")
    val translated = translateBlock(joined, sourceLang, targetLang)
      ?: return@withContext texts
    val parts = translated.split("\n")
    // 行数不一致时（接口合并/丢弃空行）回退原文，避免错位
    if (parts.size != all.size) {
      texts
    } else {
      parts.takeLast(texts.size)
    }
  }

  private fun translateBlock(text: String, sourceLang: String, targetLang: String): String? {
    val sl = if (sourceLang == "auto") "auto" else sourceLang
    for (base in endpoints) {
      val url = "$base?client=gtx&dt=t&sl=$sl&tl=$targetLang&q=${java.net.URLEncoder.encode(text, "UTF-8")}"
      val result = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
          if (!resp.isSuccessful) return@runCatching null
          val body = resp.body?.string() ?: return@runCatching null
          val arr = JSONArray(body)
          val segments = arr.optJSONArray(0) ?: return@runCatching null
          buildString {
            for (i in 0 until segments.length()) {
              val seg = segments.optJSONArray(i) ?: continue
              append(seg.optString(0, ""))
            }
          }
        }
      }.onFailure { Log.w("GoogleTranslator", "$base failed: ${it.message}") }.getOrNull()
      if (!result.isNullOrBlank()) return result
    }
    return null
  }
}

/**
 * Bing 免密翻译。
 *
 * 通过 bing.com/translator 页面获取带鉴权的 token 与 IG、IID，再调用
 * api.cognitive.microsofttranslator.com 批量翻译。token 有缓存。
 */
class BingTranslator(
  baseClient: OkHttpClient,
) : SubtitleTranslator {
  /** 页面会话 Cookie（cn.bing.com 的 ttranslatev3 依赖会话 Cookie） */
  private val cookieJar = object : okhttp3.CookieJar {
    private val store = mutableMapOf<String, MutableList<okhttp3.Cookie>>()
    override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) {
      store.getOrPut(url.host) { mutableListOf() }.apply {
        removeAll { old -> cookies.any { it.name == old.name } }
        addAll(cookies)
      }
    }
    override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> =
      store[url.host].orEmpty().filter { it.matches(url) }
  }
  private val client: OkHttpClient = baseClient.newBuilder().cookieJar(cookieJar).build()

  private data class Auth(val ig: String, val iid: String, val token: String, val key: String, val expiresAt: Long)

  private var auth: Auth? = null

  private suspend fun ensureAuth(): Auth = withContext(Dispatchers.IO) {
    auth?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { return@withContext it }

    val page = client.newCall(
      Request.Builder()
        .url("https://cn.bing.com/translator")
        .header(
          "User-Agent",
          "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        )
        .build(),
    ).execute().use { resp ->
      if (!resp.isSuccessful) error("Bing translator page HTTP ${resp.code}")
      resp.body?.string().orEmpty()
    }

    val ig = Regex("IG:\"([0-9A-Fa-f]+)\"").find(page)?.groupValues?.get(1)
      ?: error("Bing IG not found")
    val iid = Regex("data-iid=\"([^\"]+)\"").find(page)?.groupValues?.get(1)
      ?: Regex("_iid=([^&\"']+)").find(page)?.groupValues?.get(1)
      ?: error("Bing IID not found")
    // params_AbusePreventionHelper = [key, token, duration]
    val paramsMatch = Regex("params_AbusePreventionHelper\\s*=\\s*\\[([0-9]+),\"([^\"]+)\",([0-9]+)]").find(page)
      ?: error("Bing abuse params not found")
    val key = paramsMatch.groupValues[1]
    val token = paramsMatch.groupValues[2]
    val durationMs = paramsMatch.groupValues[3].toLongOrNull() ?: 3_600_000L

    Auth(ig, iid, token, key, System.currentTimeMillis() + durationMs - 60_000L).also { auth = it }
  }

  override suspend fun translateBatch(
    texts: List<String>,
    sourceLang: String,
    targetLang: String,
    context: List<String>,
    after: List<String>,
  ): List<String> = withContext(Dispatchers.IO) {
    if (texts.isEmpty()) return@withContext emptyList()
    val a = ensureAuth()
    val from = bingLang(sourceLang, forSource = true)
    val to = bingLang(targetLang, forSource = false)

    // ttranslatev3 支持同一请求多个 text 字段，但空行会打乱对齐；逐条翻译保持一一对应
    texts.map { t -> if (t.isBlank()) "" else translateSingle(t, from, to, a) }
  }

  private fun translateSingle(
    text: String,
    fromLang: String,
    toLang: String,
    a: Auth,
  ): String {
    val url = "https://cn.bing.com/ttranslatev3?isVertical=1&&IG=${a.ig}&IID=${a.iid}.1"
    val form = okhttp3.FormBody.Builder()
      .add("fromLang", fromLang)
      .add("text", text)
      .add("to", toLang)
      .add("token", a.token)
      .add("key", a.key)
      .build()

    val body = runCatching {
      client.newCall(
        Request.Builder()
          .url(url)
          .header(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
              "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
          )
          .header("Referer", "https://cn.bing.com/translator")
          .header("Origin", "https://cn.bing.com")
          .post(form)
          .build(),
      ).execute().use { resp ->
        if (!resp.isSuccessful) Log.w("BingTranslator", "translate failed HTTP ${resp.code}")
        resp.body?.string().orEmpty()
      }
    }.getOrElse {
      Log.w("BingTranslator", "network error: ${it.message}")
      return ""
    }

    return runCatching {
      JSONArray(body).optJSONObject(0)
        ?.optJSONArray("translations")
        ?.optJSONObject(0)
        ?.optString("text")
        .orEmpty()
    }.getOrDefault("")
  }

  /** Bing 使用 zh-Hans / zh-Hant 等代码，需从 ISO 639-1 映射 */
  private fun bingLang(code: String, forSource: Boolean): String = when (code) {
    "auto" -> if (forSource) "auto-detect" else "zh-Hans"
    "zh" -> "zh-Hans"
    "zh-CN" -> "zh-Hans"
    "zh-TW" -> "zh-Hant"
    "zh-HK" -> "zh-Hant"
    else -> code
  }
}
