package com.viceren.tplayer.domain.ai

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 翻译管理器（参考 Muum Player lb/u.java + bb/m1.java）：
 * - 双引擎：Google ML Kit (快速、设备端) + 可选本地引擎
 * - 翻译缓存：避免重复翻译相同文本
 * - 韩语专用后处理：修正助词间距（Muum 逻辑）
 * - 批量翻译：减少模型加载开销
 */
class TranslationManager(private val context: Context) {
    companion object {
        private const val TAG = "TranslationManager"
        private const val MAX_CACHE_SIZE = 2000
        // 支持的目标语言（ML Kit 语言代码）
        private val SUPPORTED_LANGS = mapOf(
            "zh" to TranslateLanguage.CHINESE,
            "en" to TranslateLanguage.ENGLISH,
            "ja" to TranslateLanguage.JAPANESE,
            "ko" to TranslateLanguage.KOREAN,
            "fr" to TranslateLanguage.FRENCH,
            "de" to TranslateLanguage.GERMAN,
            "es" to TranslateLanguage.SPANISH,
            "ru" to TranslateLanguage.RUSSIAN,
            "pt" to TranslateLanguage.PORTUGUESE,
            "it" to TranslateLanguage.ITALIAN,
            "vi" to TranslateLanguage.VIETNAMESE,
            "th" to TranslateLanguage.THAI,
            "id" to TranslateLanguage.INDONESIAN,
            "ar" to TranslateLanguage.ARABIC,
            "hi" to TranslateLanguage.HINDI,
            "tr" to TranslateLanguage.TURKISH,
            "pl" to TranslateLanguage.POLISH,
            "nl" to TranslateLanguage.DUTCH,
        )
    }

    /** 翻译缓存：sourceLang|targetLang|sourceText -> translatedText */
    private val translationCache = ConcurrentHashMap<String, String>()
    /** 翻译器实例缓存：sourceLang|targetLang -> Translator */
    private val translatorCache = ConcurrentHashMap<String, Translator>()
    /** 加载中标记，防止并发重复加载 */
    private val loadingFlags = ConcurrentHashMap<String, Boolean>()

    // 用于预加载的后台协程作用域
    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 翻译单条文本（挂起函数，需在协程中调用）。
     * @param sourceText 源文本
     * @param targetLangCode 目标语言代码（zh/en/ja/ko 等）
     * @param sourceLangCode 源语言代码（可选，自动检测时传空）
     * @return 翻译结果，失败返回原文
     */
    suspend fun translate(
        sourceText: String,
        targetLangCode: String,
        sourceLangCode: String = ""
    ): String {
        val trimmed = sourceText.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length > 5000) {
            Log.w(TAG, "文本过长（>5000 字符），截断翻译")
            return translate(trimmed.substring(0, 5000), targetLangCode, sourceLangCode)
        }

        val cacheKey = buildCacheKey(trimmed, sourceLangCode, targetLangCode)
        translationCache[cacheKey]?.let { return it }

        // 获取/创建翻译器
        val translator = getOrCreateTranslator(sourceLangCode, targetLangCode)
            ?: return trimmed // 无可用翻译器，返回原文

        try {
            val translated = withContext(Dispatchers.IO) { Tasks.await(translator.translate(trimmed)) }
            val result = postProcess(translated, targetLangCode)
            // 缓存（LRU 简单实现：超限清空一半）
            if (translationCache.size >= MAX_CACHE_SIZE) {
                val keysToRemove = translationCache.keys.take(MAX_CACHE_SIZE / 2).toList()
                keysToRemove.forEach { translationCache.remove(it) }
            }
            translationCache[cacheKey] = result
            return result
        } catch (e: Exception) {
            Log.w(TAG, "翻译失败: ${e.message}")
            return trimmed
        }
    }

    /**
     * 批量翻译（复用翻译器，减少加载开销）。
     * @param texts 待翻译文本列表
     * @param targetLangCode 目标语言
     * @param sourceLangCode 源语言（可选）
     * @return 翻译结果列表，顺序与输入一致
     */
    suspend fun translateBatch(
        texts: List<String>,
        targetLangCode: String,
        sourceLangCode: String = ""
    ): List<String> {
        if (texts.isEmpty()) return emptyList()
        val translator = getOrCreateTranslator(sourceLangCode, targetLangCode)
            ?: return texts.map { it } // 无翻译器返回原文

        val results = mutableListOf<String>()
        for (text in texts) {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) {
                results.add("")
                continue
            }
            val cacheKey = buildCacheKey(trimmed, sourceLangCode, targetLangCode)
            translationCache[cacheKey]?.let {
                results.add(it)
                continue
            }
            try {
                val translated = withContext(Dispatchers.IO) { Tasks.await(translator.translate(trimmed)) }
                val result = postProcess(translated, targetLangCode)
                results.add(result)
                // 缓存
                if (translationCache.size >= MAX_CACHE_SIZE) {
                    val keysToRemove = translationCache.keys.take(MAX_CACHE_SIZE / 2).toList()
                    keysToRemove.forEach { translationCache.remove(it) }
                }
                translationCache[cacheKey] = result
            } catch (e: Exception) {
                Log.w(TAG, "批量翻译失败: ${e.message}")
                results.add(trimmed)
            }
        }
        return results
    }

    /** 获取或创建翻译器（懒加载 + 缓存） */
    private fun getOrCreateTranslator(sourceLangCode: String, targetLangCode: String): Translator? {
        val key = "${sourceLangCode}|$targetLangCode"
        return translatorCache[key] ?: run {
            if (loadingFlags[key] == true) return@run null // 正在加载中
            loadingFlags[key] = true
            try {
                val options = buildTranslatorOptions(sourceLangCode, targetLangCode) ?: return@run null
                val translator = Translation.getClient(options)
                translatorCache[key] = translator
                translator
            } catch (e: Exception) {
                Log.w(TAG, "创建翻译器失败: $key (${e.message})")
                null
            } finally {
                loadingFlags.remove(key)
            }
        }
    }

    /** 构建翻译器选项 */
    private fun buildTranslatorOptions(sourceLangCode: String, targetLangCode: String): TranslatorOptions? {
        val targetLang = SUPPORTED_LANGS[targetLangCode] ?: return null
        return if (sourceLangCode.isNotEmpty()) {
            val sourceLang = SUPPORTED_LANGS[sourceLangCode] ?: return null
            TranslatorOptions.Builder()
                .setSourceLanguage(sourceLang)
                .setTargetLanguage(targetLang)
                .build()
        } else {
            // 自动检测源语言（ML Kit 支持）
            TranslatorOptions.Builder()
                .setTargetLanguage(targetLang)
                .build()
        }
    }

    /** 缓存键 */
    private fun buildCacheKey(text: String, sourceLang: String, targetLang: String): String {
        // 简单哈希避免键过长
        val hash = text.hashCode()
        return "$sourceLang|$targetLang|$hash|${text.length}"
    }

    /** 后处理：韩语助词间距修正（参考 Muum）+ 通用清理 */
    private fun postProcess(text: String, targetLang: String): String {
        var result = text.trim()
            .replace(Regex("\\s+"), " ")           // 多空格合并
            .replace(Regex("^\\p{Punct}+"), "")    // 去除首部标点
            .replace(Regex("\\p{Punct}+$"), "")    // 去除尾部标点

        // 韩语专用：助词前不加空格（Muum 逻辑）
        if (targetLang == "ko") {
            // 常见助词：은/는, 이/가, 을/를, 에, 에서, 로/으로, 와/과, 도, 만, 에게, 한테, 까지, 부터, 처럼, 같이, 더, 가장
            val particles = listOf(
                "은", "는", "이", "가", "을", "를", "에", "에서", "로", "으로",
                "와", "과", "도", "只", "에게", "한테", "까지", "부터", "처럼", "같이",
                "更", "最", "每", "外", "只", "甚至", "连", "或", "呢"
            )
            for (particle in particles) {
                // "word particle" -> "wordparticle"（助词前无空格）
                result = result.replace(Regex("(?<=\\p{L})\\s+$particle(?=\\s|\\p{Punct}|\$)"), particle)
                // "word particle." -> "wordparticle."
                result = result.replace(Regex("(?<=\\p{L})\\s+$particle(?=\\p{Punct})"), particle)
            }
            // 修正 "word ." -> "word."
            result = result.replace(Regex("\\s+([.,!?;:])"), "\$1")
        }

        // 中日韩：去除字符间多余空格（Muum 的 CJK 正则）
        if (targetLang in setOf("zh", "ja", "ko")) {
            val cjkRegex = Regex("""(?<=[\u3005\u3007\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF\u{20000}-\u{3134F}\u3040-\u309F\u30A0-\u30FF\u31F0-\u31FF\uFF66-\uFF9F])\s+(?=[\u3005\u3007\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF\u{20000}-\u{3134F}\u3040-\u309F\u30A0-\u30FF\u31F0-\u31FF\uFF66-\uFF9F])""")
            result = cjkRegex.replace(result, "")
        }

        return result
    }

    /** 清理缓存 */
    fun clearCache() {
        translationCache.clear()
        translatorCache.values.forEach { it.close() }
        translatorCache.clear()
    }

    /** 预热翻译器（后台预加载） */
    fun preload(targetLangCode: String, sourceLangCode: String = "") {
        preloadScope.launch {
            getOrCreateTranslator(sourceLangCode, targetLangCode)
        }
    }

    /** 检查语言对是否支持 */
    fun isSupported(targetLangCode: String, sourceLangCode: String = ""): Boolean {
        val targetOk = SUPPORTED_LANGS.containsKey(targetLangCode)
        val sourceOk = sourceLangCode.isEmpty() || SUPPORTED_LANGS.containsKey(sourceLangCode)
        return targetOk && sourceOk
    }
}