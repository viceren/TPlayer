package com.viceren.tplayer.repository.wyzie

import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.utils.media.ChecksumUtils
import com.viceren.tplayer.utils.media.MediaInfoParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder

@Serializable
data class WyzieSubtitle(
    val id: String? = null,
    val url: String,
    val flagUrl: String? = null,
    val format: String? = null,
    val encoding: String? = null,
    val display: String? = null,
    val language: String? = null,
    val media: String? = null,
    val isHearingImpaired: Boolean = false,
    val source: String? = null,
    val release: String? = null,
    val releases: List<String> = emptyList(),
    val origin: String? = null,
    val fileName: String? = null,
    val matchedRelease: String? = null,
    val matchedFilter: String? = null,
    val downloadCount: Int? = null
) {
    val displayName: String get() = fileName ?: release ?: media ?: "Unknown Subtitle"
    val displayLanguage: String get() = display ?: language ?: "Unknown"
}


@Serializable
data class WyzieTmdbResult(
    val id: Int,
    val mediaType: String,
    val title: String,
    val releaseYear: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val overview: String? = null
)

@Serializable
data class WyzieTmdbResponse(
    val results: List<WyzieTmdbResult>
)

@Serializable
data class WyzieSeason(
    val id: Int? = null,
    val name: String? = null,
    val season_number: Int,
    val episode_count: Int? = null,
    val poster_path: String? = null,
    val overview: String? = null
)

@Serializable
data class WyzieEpisode(
    val id: Int? = null,
    val name: String? = null,
    val episode_number: Int,
    val season_number: Int,
    val still_path: String? = null,
    val overview: String? = null
)

@Serializable
data class WyzieTvShowDetails(
    val id: Int,
    val name: String,
    val seasons: List<WyzieSeason> = emptyList()
)

@Serializable
data class WyzieSeasonDetails(
    val id: String? = null,
    val season_number: Int,
    val episodes: List<WyzieEpisode> = emptyList()
)

object WyzieSources {
    val ALL = mapOf(
        "all" to "全部",
        "subdl" to "SubDL",
        "subf2m" to "Subf2m",
        "opensubtitles" to "OpenSubtitles",
        "podnapisi" to "Podnapisi",
        "gestdown" to "Gestdown",
        "animetosho" to "AnimeTosho"
    )
}

object WyzieFormats {
    val ALL = mapOf(
        "srt" to "SRT",
        "ass" to "ASS",
        "ssa" to "SSA",
        "vtt" to "VTT",
        "sub" to "SUB"
    )
}

object WyzieEncodings {
    val ALL = mapOf(
        "iso-8859-6" to "阿拉伯语 (ISO-8859-6)",
        "cp1256" to "阿拉伯语 (Cp1256)",
        "cp1257" to "波罗的语 (Cp1257)",
        "iso-8859-13" to "波罗的语 (ISO-8859-13)",
        "iso-8859-4" to "波罗的语、斯堪的纳维亚语 (ISO-8859-4)",
        "iso-8859-14" to "凯尔特语 (ISO-8859-14)",
        "iso-8859-2" to "中欧语、斯拉夫语 (ISO-8859-2)",
        "ms936" to "简体中文 (MS936)",
        "gb18030" to "简体中文 (GB18030)",
        "euc_cn" to "简体中文 (EUC_CN)",
        "gbk" to "简体中文 (GBK)",
        "iso-2022-cn" to "简体中文 (ISO-2022-CN)",
        "ms950" to "繁体中文 (MS950)",
        "ms950_hkscs" to "繁体中文（香港） (MS950_HKSCS)",
        "big5" to "繁体中文 (Big5)",
        "big5-hkscs" to "繁体中文（香港） (Big5-HKSCS)",
        "cp1251" to "西里尔字母 (Cp1251)",
        "iso-8859-5" to "西里尔字母 (ISO-8859-5)",
        "cp1250" to "东欧语 (Cp1250)",
        "cp1253" to "希腊语 (Cp1253)",
        "iso-8859-7" to "希腊语 (ISO-8859-7)",
        "iso-8859-8" to "希伯来语 (ISO-8859-8)",
        "cp1255" to "希伯来语 (Cp1255)",
        "iscii91" to "印度语系文字 (ISCII91)",
        "ms932" to "日语 (MS932)",
        "euc_jp" to "日语 (EUC_JP)",
        "shift_jis" to "日语 (Shift_JIS)",
        "iso-2022-jp" to "日语 (ISO-2022-JP)",
        "ms949" to "韩语 (MS949)",
        "euc_kr" to "韩语 (EUC_KR)",
        "iso-2022-kr" to "韩语 (ISO-2022-KR)",
        "iso-8859-10" to "北欧语 (ISO-8859-10)",
        "iso-8859-16" to "罗马尼亚语 (ISO-8859-16)",
        "koi8_r" to "俄语 (KOI8_R)",
        "iso-8859-3" to "南欧语 (ISO-8859-3)",
        "tis-620" to "泰语 (TIS-620)",
        "iso-8859-11" to "泰语 (ISO-8859-11)",
        "cp1254" to "土耳其语 (Cp1254)",
        "iso-8859-9" to "土耳其语 (ISO-8859-9)",
        "utf-8" to "Unicode (UTF-8)",
        "utf-16" to "Unicode (UTF-16)",
        "utf-16be" to "Unicode (UTF-16BE)",
        "utf-16le" to "Unicode (UTF-16LE)",
        "utf-32" to "Unicode (UTF-32)",
        "utf-32be" to "Unicode (UTF-32BE)",
        "utf-32le" to "Unicode (UTF-32LE)",
        "us-ascii" to "(US-ASCII)",
        "cp1258" to "越南语 (Cp1258)",
        "iso-8859-1" to "西欧语 (ISO-8859-1)",
        "iso-8859-15" to "西欧语 (ISO-8859-15)",
        "cp1252" to "西欧语（ANSI） (Cp1252)"
    )
}

object WyzieLanguages {
    val ALL = mapOf(
        "en" to "English", "es" to "Spanish", "fr" to "French", "de" to "German",
        "it" to "Italian", "pt" to "Portuguese", "ru" to "Russian", "zh" to "Chinese",
        "ja" to "Japanese", "ko" to "Korean", "ar" to "Arabic", "hi" to "Hindi",
        "bn" to "Bengali", "pa" to "Punjabi", "jv" to "Javanese", "vi" to "Vietnamese",
        "te" to "Telugu", "mr" to "Marathi", "ta" to "Tamil", "ur" to "Urdu",
        "tr" to "Turkish", "pl" to "Polish", "uk" to "Ukrainian", "nl" to "Dutch",
        "el" to "Greek", "hu" to "Hungarian", "sv" to "Swedish", "cs" to "Czech",
        "ro" to "Romanian", "da" to "Danish", "fi" to "Finnish", "no" to "Norwegian",
        "he" to "Hebrew", "id" to "Indonesian", "ms" to "Malay", "th" to "Thai",
        "fa" to "Persian", "sk" to "Slovak", "bg" to "Bulgarian", "hr" to "Croatian",
        "sr" to "Serbian", "sl" to "Slovenian", "et" to "Estonian", "lv" to "Latvian",
        "lt" to "Lithuanian", "af" to "Afrikaans", "sq" to "Albanian", "am" to "Amharic",
        "hy" to "Armenian", "az" to "Azerbaijani", "eu" to "Basque", "be" to "Belarusian",
        "bs" to "Bosnian", "ca" to "Catalan", "cy" to "Welsh", "eo" to "Esperanto",
        "ga" to "Irish", "gl" to "Galician", "ka" to "Georgian", "gu" to "Gujarati",
        "ht" to "Haitian Creole", "is" to "Icelandic", "kn" to "Kannada", "kk" to "Kazakh",
        "km" to "Khmer", "ky" to "Kyrgyz", "lo" to "Lao", "mk" to "Macedonian",
        "mg" to "Malagasy", "mt" to "Maltese", "mi" to "Maori", "mn" to "Mongolian",
        "ne" to "Nepali", "ps" to "Pashto", "si" to "Sinhala", "sw" to "Swahili",
        "tg" to "Tajik", "tt" to "Tatar", "uz" to "Uzbek", "yi" to "Yiddish",
        "yo" to "Yoruba", "zu" to "Zulu"
    )
    val SORTED = ALL.toList().sortedBy { it.second }.toMap()
}

class WyzieSearchRepository(
    private val context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val preferences: SubtitlesPreferences,
    /**
     * Wyzie API 根地址（#32 测试可注入化）。默认官方域名；
     * 单元测试传入 MockWebServer 地址，避免硬编码 DNS 依赖。
     */
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    // Wyzie 已迁移到 sub.wyzie.io，/search 端点必须携带 key 且要用 TMDb/IMDb id 检索

    companion object {
        const val DEFAULT_BASE_URL = "https://sub.wyzie.io"
    }

    suspend fun search(
        query: String,
        season: Int? = null,
        episode: Int? = null,
        year: String? = null
    ): Result<List<WyzieSubtitle>> = withContext(Dispatchers.IO) {
        try {
            if (preferences.wyzieApiKey.get().isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("Wyzie API key not configured"),
                )
            }
            var searchId = query
            if (!query.startsWith("tt", ignoreCase = true) && !query.all { it.isDigit() }) {
                val tmdbResults = tmdbSearch(query)
                // TMDb 搜索是模糊匹配：查询 "JUR-775" 会返回 Jurassic Park 等无关结果。
                // 只有当候选标题与查询词足够相似时才采用其 ID，否则明确告知用户需手动选择片名。
                val normalizedQuery = normalizeForMatch(query)
                val result = if (year != null) {
                    tmdbResults.firstOrNull { it.releaseYear == year && isRelevant(normalizedQuery, it) }
                        ?: tmdbResults.firstOrNull {
                            it.releaseYear?.startsWith(year.take(3)) == true && isRelevant(normalizedQuery, it)
                        }
                        ?: tmdbResults.firstOrNull { isRelevant(normalizedQuery, it) }
                } else {
                    tmdbResults.firstOrNull { isRelevant(normalizedQuery, it) }
                }
                if (result != null) {
                    searchId = result.id.toString()
                } else {
                    return@withContext Result.failure(
                        Exception("No matching title on TMDb for '$query'. Pick the correct title from the list first."),
                    )
                }
            }

            val selectedLangsRaw = preferences.subdlLanguages.get()
            val languages = if (selectedLangsRaw.isNotEmpty() && !selectedLangsRaw.contains("all")) {
                selectedLangsRaw.joinToString(",").lowercase()
            } else null

            val sources = preferences.wyzieSources.get()
            val sourceParam = if (sources.isEmpty() || sources.contains("all")) "all" else sources.joinToString(",").lowercase()
            
            val formats = preferences.wyzieFormats.get()
            val formatParam = if (formats.isNotEmpty() && !formats.contains("all")) formats.joinToString(",").lowercase() else null
            
            val encodings = preferences.wyzieEncodings.get()
            val encodingParam = if (encodings.isNotEmpty() && !encodings.contains("all")) encodings.joinToString(",").lowercase() else null
            
            val hearingImpaired = preferences.wyzieHearingImpaired.get()

            val results = fetchSubtitles(
                id = searchId,
                season = season,
                episode = episode,
                language = languages,
                format = formatParam,
                encoding = encodingParam,
                source = sourceParam,
                hi = if (hearingImpaired) true else null
            )
            
            // The Wyzie API often returns all languages regardless of query parameters.
            // We must strictly filter the results locally based on selected languages.
            val filteredResults = if (languages != null && languages != "all") {
                val allowedLangs = languages.split(",").map { it.trim() }
                results.filter { sub -> 
                    // Map the subtitle language code (which is sometimes lowercase, sometimes not)
                    val subLangCode = WyzieLanguages.ALL.entries.find { 
                        it.value.equals(sub.language, ignoreCase = true) 
                    }?.key ?: sub.language?.lowercase()
                    
                    allowedLangs.contains(subLangCode)
                }
            } else {
                results
            }
            
            val sortedResults = filteredResults.sortedWith(compareByDescending<WyzieSubtitle> { sub ->
                val name = sub.displayName.lowercase()
                val q = query.lowercase()
                var score = 0
                if (name.contains(q)) score += 100
                if (name.contains("720p") || name.contains("1080p") || name.contains("2160p")) score += 50
                if (name.contains("web-dl") || name.contains("webrip") || name.contains("bluray")) score += 40
                if (name.contains("yify") || name.contains("sparks") || name.contains("rarbg")) score += 30
                score
            }.thenByDescending { it.displayName.length })

            Result.success(sortedResults)
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Search failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /** 掩码 URL 中的 API Key（&key=...），避免凭据进入 logcat 与异常文案 */
    private fun redactApiKey(url: String): String =
        url.replace(Regex("([?&]key=)[^&]*"), "$1***")

    private fun fetchSubtitles(
        id: String,
        season: Int? = null,
        episode: Int? = null,
        language: String? = null,
        format: String? = null,
        encoding: String? = null,
        source: String = "all",
        hi: Boolean? = null
    ): List<WyzieSubtitle> {
        fun encode(s: String) = URLEncoder.encode(s, "UTF-8")
        
        val url = StringBuilder("$baseUrl/search?id=${encode(id)}")
            .apply {
                preferences.wyzieApiKey.get().takeIf { it.isNotBlank() }?.let { append("&key=${encode(it)}") }
                if (season != null && episode != null) {
                    append("&season=$season")
                    append("&episode=$episode")
                }
                
                // Wyzie API language format: single or multiple language codes are comma separated: `language=en,es`
                language?.filter { !it.isWhitespace() }?.let { append("&language=${encode(it)}") }
                
                // Format and Encoding parameters
                format?.split(",")?.filter { it.isNotBlank() }?.forEach { append("&${encode(it.trim())}=true") }
                encoding?.split(",")?.filter { it.isNotBlank() }?.forEach { append("&${encode(it.trim())}=true") }
                
                // Source is a special case, "all" defaults to all sources implicitly, but adding specific sources works like `opensubtitles=true`
                if (source != "all") {
                   source.split(",").filter { it.isNotBlank() }.forEach { append("&${encode(it.trim())}=true") }
                }

                append("&unzip=true")
                hi?.let { append("&hi=$it") }
            }.toString()

        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            val responseBodyString = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                // Wyzie API returns 400 when no subtitles are found for valid parameters
                if (response.code == 400 && responseBodyString.contains("No subtitles found", ignoreCase = true)) {
                    return emptyList()
                }
                
                if (response.code == 400 && responseBodyString.contains("season and episode", ignoreCase = true)) {
                    throw IOException("Please select both a Season and an Episode.")
                }
                // URL 含 &key=<API Key>，不能原样写入 logcat / 抛到 UI（SettingsManager
                // 的 SENSITIVE_KEYS 同样把 wyzie_api_key 排除出导出，此处保持一致）
                val safeUrl = redactApiKey(url)
                val errorMsg = "Search failed: HTTP ${response.code} for URL: $safeUrl | Body: $responseBodyString"
                Log.e("WyzieSearchRepository", errorMsg)
                throw IOException(errorMsg)
            }
            return try {
                json.decodeFromString<List<WyzieSubtitle>>(responseBodyString)
            } catch (e: Exception) {
                Log.e("WyzieSearchRepository", "Failed to parse response: $responseBodyString", e)
                emptyList()
            }
        }
    }

    suspend fun download(subtitle: WyzieSubtitle, mediaTitle: String): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            // Response 必须关闭：失败/异常路径下未关闭的 body 会占住连接池连接，
            // 弱网反复重试时可能耗尽 OkHttp 连接（同文件其他调用均已 .use {}）。
            val response = client.newCall(Request.Builder().url(subtitle.url).build()).execute()
            try {
            if (!response.isSuccessful) return@withContext Result.failure(Exception("Download failed: ${response.code}"))

            val bytes = response.body?.bytes() ?: return@withContext Result.failure(Exception("Empty body"))
            val urlExtension = subtitle.url.substringAfterLast("/", "").substringBefore("?").substringAfterLast(".", "")
            val extension = subtitle.format?.lowercase() ?: urlExtension.takeIf { it.isNotEmpty() } ?: "srt"
            
            val saveFolderUri = preferences.subtitleSaveFolder.get()
            // Use CRC32 checksum of mediaTitle for the folder name
            val folderName = ChecksumUtils.getCRC32(mediaTitle)
            val fullTitle = mediaTitle.substringBeforeLast(".")
            val langCode = subtitle.language ?: "en"
            val subFileName = "${fullTitle}.${langCode}.$extension"

            if (saveFolderUri.isNotBlank()) {
                val parentDir = DocumentFile.fromTreeUri(context, saveFolderUri.toUri())
                if (parentDir?.exists() == true) {
                    var movieDir = parentDir.findFile(folderName) ?: parentDir.createDirectory(folderName)
                    if (movieDir != null) {
                        // Check for existing file or create new one
                        val subFile = movieDir.findFile(subFileName) ?: movieDir.createFile("application/octet-stream", subFileName)
                        if (subFile != null) {
                            context.contentResolver.openOutputStream(subFile.uri)?.use { it.write(bytes) }
                            return@withContext Result.success(subFile.uri)
                        }
                    }
                }
            }

            val internalMoviesDir = File(context.getExternalFilesDir(null), "Movies")
            val movieDir = File(internalMoviesDir, folderName).apply { if (!exists()) mkdirs() }
            val file = File(movieDir, subFileName)
            FileOutputStream(file).use { it.write(bytes) }
            Result.success(Uri.fromFile(file))
            } finally {
              response.close()
            }
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Download failed", e)
            Result.failure(e)
        }
    }

    /**
     * 归一化用于相似度比较：转小写、去掉所有非字母数字字符。
     *
     * 这样 "JUR-775" → "jur775"、"Spider-Man" → "spiderman"，便于跨标点比较。
     */
    private fun normalizeForMatch(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9\\u4e00-\\u9fff]"), "")

    /** 同义词扩展：部分常见缩写与实际片名差异较大 */
    private fun expandAliases(text: String): List<String> {
        val lower = text.lowercase()
        val aliases = mutableListOf(lower)
        when {
            lower.contains("one piece") -> aliases += "海贼王"
            lower.contains("attack on titan") -> aliases += "进击的巨人"
            lower.contains("demon slayer") -> aliases += "鬼灭之刃"
        }
        return aliases
    }

    /**
     * 判断 TMDb 候选是否与查询词相关。
     *
     * 判定标准（满足其一）：
     * 1. 归一化后完全相等；
     * 2. 一方完整包含另一方（处理副标题差异，如 "Journey to the West" vs "Journey to the West 2"）；
     * 3. 最长公共前缀长度占比 ≥ 0.75 且长度差不大（处理轻微拼写差异）。
     *
     * 目的：避免 "JUR-775" 被模糊匹配到 "Jurassic Park" 这类完全无关的结果。
     */
    private fun isRelevant(normalizedQuery: String, candidate: WyzieTmdbResult): Boolean {
        if (normalizedQuery.length < 3) return false
        for (alias in expandAliases(normalizedQuery)) {
            val normalizedTitle = normalizeForMatch(candidate.title)
            if (normalizedTitle.isBlank()) continue
            if (normalizedTitle == alias) return true
            if (normalizedTitle.contains(alias) || alias.contains(normalizedTitle)) return true
            val prefixLength = commonPrefixLength(alias, normalizedTitle)
            val ratio = prefixLength.toFloat() / minOf(alias.length, normalizedTitle.length)
            val lengthGap = kotlin.math.abs(alias.length - normalizedTitle.length)
            if (ratio >= 0.75f && lengthGap <= maxOf(3, alias.length / 3)) return true
        }
        return false
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return i
    }

    suspend fun searchMedia(query: String): Result<List<WyzieTmdbResult>> = withContext(Dispatchers.IO) {
        try {
            Result.success(tmdbSearch(query))
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Media search failed", e)
            Result.failure(e)
        }
    }

    suspend fun getTvShowDetails(id: Int): Result<WyzieTvShowDetails> = withContext(Dispatchers.IO) {
        try {
            val url = "$baseUrl/api/tmdb/tv/$id"
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Failed to get TV show details: ${response.code}")
                val body = response.body?.string() ?: throw IOException("Empty body from $url")
                Result.success(json.decodeFromString<WyzieTvShowDetails>(body))
            }
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Failed to get TV show details", e)
            Result.failure(e)
        }
    }

    suspend fun getSeasonEpisodes(id: Int, season: Int): Result<List<WyzieEpisode>> = withContext(Dispatchers.IO) {
        try {
            val url = "$baseUrl/api/tmdb/tv/$id/$season"
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Failed to get season episodes: ${response.code}")
                val body = response.body?.string() ?: throw IOException("Empty body from $url")
                Result.success(json.decodeFromString<WyzieSeasonDetails>(body).episodes)
            }
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Failed to get season episodes", e)
            Result.failure(e)
        }
    }

    private fun tmdbSearch(query: String): List<WyzieTmdbResult> {
        val url = "$baseUrl/api/tmdb/search?q=${URLEncoder.encode(query, "UTF-8")}"
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("TMDb search failed: ${response.code}")
            val body = response.body?.string() ?: throw IOException("Empty body")
            return json.decodeFromString<WyzieTmdbResponse>(body).results
        }
    }

    suspend fun deleteSubtitleFile(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = if (uri.scheme == "content") DocumentFile.fromSingleUri(context, uri) else DocumentFile.fromFile(File(uri.path ?: uri.toString()))
            if (file == null || !file.exists()) return@withContext false
            val deleted = file.delete()
            if (deleted) {
                preferences.subtitleSaveFolder.get().takeIf { it.isNotBlank() }?.let { cleanupEmptyFolders(it.toUri()) }
            }
            deleted
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Delete failed", e)
            false
        }
    }

    private fun cleanupEmptyFolders(saveFolderUri: Uri) {
        try {
            val root = DocumentFile.fromTreeUri(context, saveFolderUri) ?: return
            root.listFiles().forEach { if (it.isDirectory && it.listFiles()?.isEmpty() == true) it.delete() }
        } catch (e: Exception) {
            Log.e("WyzieSearchRepository", "Cleanup failed", e)
        }
    }
}
