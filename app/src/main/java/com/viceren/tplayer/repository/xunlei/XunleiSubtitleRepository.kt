package com.viceren.tplayer.repository.xunlei

import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.utils.media.ChecksumUtils
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipInputStream

@Serializable
data class XunleiResult(
    val gcid: String? = null,
    val cid: String? = null,
    val url: String? = null,
    val ext: String? = null,
    val name: String? = null,
    @SerialName("simple_name") val simpleName: String? = null,
    val languages: List<String>? = null,
    @SerialName("extra_name") val author: String? = null
) {
    // 展示名优先使用简洁名（如 "简体[SRT]阿凡达"），回退到原始文件名
    val displayName: String
        get() = simpleName?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: url?.substringAfterLast("/")
            ?: "Unknown Subtitle"
    val displayLanguage: String
        get() = languages?.firstOrNull { it.isNotBlank() } ?: "Unknown"
}

@Serializable
data class XunleiSearchResponse(
    val code: Int = -1,
    val data: List<XunleiResult>? = null
)

/**
 * 迅雷在线字幕源。
 * 移植自 NeoPlayer (live.alist.mpv.domain.subtitle.repository.XunleiRepository)，
 * 接口为免密钥直连：GET http://api-shoulei-ssl.xunlei.com/oracle/subtitle?name=<片名>
 */
class XunleiSubtitleRepository(
    private val context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val preferences: SubtitlesPreferences,
    /**
     * API 根地址（#32 测试可注入化）。默认直连迅雷官方域名；
     * 单元测试传入 MockWebServer 地址，避免硬编码 DNS 依赖。
     */
    private val baseUrl: String = DEFAULT_BASE_URL
) {
    companion object {
        private const val TAG = "XunleiSubtitleRepository"
        const val DEFAULT_BASE_URL = "http://api-shoulei-ssl.xunlei.com"
        private val SUBTITLE_EXTENSIONS = setOf("srt", "ass", "ssa", "vtt", "sub")
        private val FILENAME_SANITIZE_REGEX = Regex("[^a-zA-Z0-9._-]")
    }

    /**
     * 按片名搜索字幕。季播剧建议传入带 SxxExx 的名称以获得准确匹配。
     */
    suspend fun search(name: String): Result<List<XunleiResult>> = withContext(Dispatchers.IO) {
        try {
            val url = "$baseUrl/oracle/subtitle?name=${Uri.encode(name)}"
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("Search failed: HTTP ${response.code}"))
                }
                return@withContext try {
                    val parsed = json.decodeFromString<XunleiSearchResponse>(body)
                    val data = parsed.data
                    if (parsed.code == 0 && !data.isNullOrEmpty()) {
                        Result.success(data)
                    } else {
                        Result.failure(IOException("No subtitles found (code=${parsed.code})"))
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse response: $body", e)
                    Result.failure(e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Search failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * 下载字幕并保存到用户目录（SAF）或应用外部目录，返回可直接加载的 Uri。
     * 下载内容可能是 zip 压缩包（取其中第一个字幕条目）或直接字幕文件。
     */
    suspend fun download(result: XunleiResult, mediaTitle: String): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val downloadUrl = result.url
                ?: return@withContext Result.failure(IOException("Subtitle has no download url"))

            val response = client.newCall(Request.Builder().url(downloadUrl).build()).execute()
            if (!response.isSuccessful) {
                return@withContext Result.failure(IOException("Download failed: HTTP ${response.code}"))
            }
            val bytes = response.body?.bytes() ?: return@withContext Result.failure(IOException("Empty body"))

            val fallbackExtension = resolveSubtitleExtension(result, downloadUrl)
            val (content, extension) = extractSubtitleFromZip(bytes) ?: bytes to fallbackExtension

            val fullTitle = mediaTitle.substringBeforeLast(".")
            val langTag = resolveLanguageTag(result)
            val folderName = ChecksumUtils.getCRC32(mediaTitle)
            val fileName = "$fullTitle.$langTag.$extension"

            val saveFolderUri = preferences.subtitleSaveFolder.get()
            if (saveFolderUri.isNotBlank()) {
                val parentDir = DocumentFile.fromTreeUri(context, saveFolderUri.toUri())
                if (parentDir?.exists() == true) {
                    var movieDir = parentDir.findFile(folderName) ?: parentDir.createDirectory(folderName)
                    if (movieDir != null) {
                        val subFile = movieDir.findFile(fileName)
                            ?: movieDir.createFile("application/octet-stream", fileName)
                        if (subFile != null) {
                            context.contentResolver.openOutputStream(subFile.uri)?.use { it.write(content) }
                            return@withContext Result.success(subFile.uri)
                        }
                    }
                }
            }

            val internalMoviesDir = File(context.getExternalFilesDir(null), "Movies")
            val movieDir = File(internalMoviesDir, folderName).apply { if (!exists()) mkdirs() }
            val file = File(movieDir, fileName)
            FileOutputStream(file).use { it.write(content) }
            Result.success(Uri.fromFile(file))
        } catch (e: Exception) {
            Log.e(TAG, "Download failed", e)
            Result.failure(e)
        }
    }

    /** 从 zip 中提取第一个字幕条目；非 zip 返回 null。 */
    private fun extractSubtitleFromZip(bytes: ByteArray): Pair<ByteArray, String>? {
        return try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    if (!entry.isDirectory) {
                        val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        if (SUBTITLE_EXTENSIONS.contains(ext)) {
                            val out = ByteArrayOutputStream()
                            zip.copyTo(out)
                            zip.closeEntry()
                            return Pair(out.toByteArray(), ext)
                        } else {
                            zip.closeEntry()
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "Not a subtitle zip or failed to read: ${e.message}")
            null
        }
    }

    /** 语言标签解析（用于文件名），与上游 XunleiRepository.resolveLanguageTag 一致。 */
    private fun resolveLanguageTag(result: XunleiResult): String {
        val raw = result.languages?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
        if (raw.isEmpty()) return "zh"
        return when {
            raw.contains("english", true) || raw.contains("英") -> "en"
            raw.contains("japanese", true) || raw.contains("日") -> "ja"
            raw.contains("korean", true) || raw.contains("韓") || raw.contains("韩") -> "ko"
            raw.contains("chinese", true) || raw.contains("中") ||
                raw.contains("简") || raw.contains("繁") -> "zh"
            else -> {
                val sanitized = FILENAME_SANITIZE_REGEX.replace(raw, "").lowercase(Locale.ROOT)
                sanitized.ifEmpty { "zh" }
            }
        }
    }

    /** 扩展名解析：优先 ext 字段，其次文件名/URL 中的扩展名，兜底 srt。 */
    private fun resolveSubtitleExtension(result: XunleiResult, url: String): String {
        val candidates = listOfNotNull(
            result.ext,
            result.name?.substringAfterLast('.', ""),
            url.substringBefore('?').substringAfterLast('.', "").ifEmpty { null }
        )
        return candidates.firstOrNull { it.isNotBlank() && SUBTITLE_EXTENSIONS.contains(it.lowercase(Locale.ROOT)) }
            ?.lowercase(Locale.ROOT)
            ?: "srt"
    }
}
