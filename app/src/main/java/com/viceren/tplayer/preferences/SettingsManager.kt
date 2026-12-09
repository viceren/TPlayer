package com.viceren.tplayer.preferences

import androidx.core.content.edit
import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.documentfile.provider.DocumentFile
import com.viceren.tplayer.database.MpvExDatabase
import com.viceren.tplayer.domain.network.NetworkConnection
import com.viceren.tplayer.domain.network.NetworkProtocol
import com.viceren.tplayer.preferences.preference.PreferenceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


class SettingsManager(
  private val context: Context,
  private val preferenceStore: PreferenceStore,
  private val database: MpvExDatabase,
  private val backupPreferences: BackupPreferences,
) {
  companion object {
    private const val TAG_ROOT = "mpvExSettings"
    private const val TAG_PREFERENCES = "preferences"
    private const val TAG_PREFERENCE = "preference"
    private const val TAG_DATABASE = "database"
    private const val TAG_NETWORK_CONNECTIONS = "networkConnections"
    private const val TAG_NETWORK_CONNECTION = "networkConnection"
    
    private const val ATTR_KEY = "key"
    private const val ATTR_TYPE = "type"
    private const val ATTR_VALUE = "value"
    private const val ATTR_EXPORT_DATE = "exportDate"
    private const val ATTR_VERSION = "version"

    private const val TYPE_STRING = "string"
    private const val TYPE_INT = "int"
    private const val TYPE_LONG = "long"
    private const val TYPE_FLOAT = "float"
    private const val TYPE_BOOLEAN = "boolean"
    private const val TYPE_STRING_SET = "stringSet"
    private const val STRING_SET_SEPARATOR = "|||"

    // Sensitive keys that should NOT be exported (security/privacy)
    // These contain API keys, passwords, tokens, PIN hashes, etc.
    private val SENSITIVE_KEYS = setOf(
      // API Keys
      "opensubtitles_api_key",
      "wyzie_api_key",
      "opensubtitles_user_agent",
      "subdl_api_key",
      "ai_openai_api_key",
      "ai_anthropic_api_key",
      "ai_groq_api_key",
      "ai_deepseek_api_key",
      "ai_glm_api_key",
      "ai_qwen_api_key",
      "ai_siliconflow_api_key",
      "ai_openrouter_api_key",
      "ai_opencode_api_key",
      "ai_together_api_key",
      "ai_custom_asr_api_key",
      "online_asr_api_key",
      "ai_custom_translation_api_key",
      "ai_deepl_api_key",
      // Proxy/Network
      "download_proxy_password",
      "download_proxy_username",
      "webdav_backup_path", // Contains credentials in URL sometimes
      // Private folder
      "private_folder_pin_hash",
      // Custom ASR/Translation endpoints with keys
      "ai_custom_asr_base_url",
      "ai_custom_translation_base_url",
      "ai_deepl_base_url",
    )

    // Sensitive key patterns (wildcard support)
    private val SENSITIVE_KEY_PATTERNS = listOf(
      "ai_subtitle_model_config_*",
    )

    private fun isSensitiveKey(key: String): Boolean {
      if (key in SENSITIVE_KEYS) return true
      for (pattern in SENSITIVE_KEY_PATTERNS) {
        if (pattern.endsWith("*")) {
          val prefix = pattern.substring(0, pattern.length - 1)
          if (key.startsWith(prefix)) return true
        } else if (key == pattern) {
          return true
        }
      }
      return false
    }

    /** Theme editor overrides, excluded when "include theme" is off. */
    private fun isThemeKey(key: String): Boolean =
      key.startsWith("theme_editor_")
  }


  suspend fun exportSettings(outputUri: Uri): Result<ExportStats> =
    withContext(Dispatchers.IO) {
      try {
        context.contentResolver.openOutputStream(outputUri)?.use { outputStream ->
          val stats = writeSettingsToXml(outputStream)
          Result.success(stats)
        } ?: Result.failure(Exception("Failed to open output stream"))
      } catch (e: Exception) {
        Result.failure(e)
      }
    }


  suspend fun importSettings(inputUri: Uri): Result<ImportStats> =
    withContext(Dispatchers.IO) {
      try {
        context.contentResolver.openInputStream(inputUri)?.use { inputStream ->
          val stats = readSettingsFromXml(inputStream)
          Result.success(stats)
        } ?: Result.failure(Exception("Failed to open input stream"))
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  /**
   * Writes a settings export into the folder selected for automatic backups,
   * named with a timestamp, then prunes older files beyond [keepCount].
   */
  suspend fun runAutoBackup(): Result<Uri> =
    withContext(Dispatchers.IO) {
      try {
        val folderUri = backupPreferences.autoBackupFolderUri.get()
        if (folderUri.isBlank()) return@withContext Result.failure(Exception("No backup folder configured"))

        val tree = DocumentFile.fromTreeUri(context, folderUri.toUri())
          ?: return@withContext Result.failure(Exception("Cannot access backup folder"))
        if (!tree.canWrite()) return@withContext Result.failure(Exception("Backup folder is not writable"))

        // #43：文件名必须是 ASCII。波斯/阿拉伯/印度等 locale 会用本地数字
        // （如 ۱۲۳ 或 ١٢٣）格式化日期，产出非 ASCII 文件名，导致后续
        // 分享/导入按路径查找失败。故固定 Locale.US。
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = tree.createFile("text/xml", "tplayer_backup_$stamp.xml")
          ?: return@withContext Result.failure(Exception("Failed to create backup file"))

        context.contentResolver.openOutputStream(file.uri)?.use { stream ->
          writeSettingsToXml(stream)
        } ?: return@withContext Result.failure(Exception("Failed to open backup output stream"))

        pruneOldBackups(tree, backupPreferences.autoBackupKeepCount.get())
        backupPreferences.lastBackupTime.set(System.currentTimeMillis())

        Result.success(file.uri)
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  private fun pruneOldBackups(
    tree: DocumentFile,
    keepCount: Int,
  ) {
    val backups = tree.listFiles()
      .filter { it.isFile && (it.name ?: "").startsWith("tplayer_backup_") }
      .sortedByDescending { it.name }
    backups.drop(keepCount.coerceAtLeast(1)).forEach { it.delete() }
  }


  private suspend fun writeSettingsToXml(outputStream: OutputStream): ExportStats {
    val serializer: XmlSerializer = Xml.newSerializer()
    serializer.setOutput(outputStream, "UTF-8")
    serializer.startDocument("UTF-8", true)
    serializer.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true)

    serializer.startTag(null, TAG_ROOT)
    serializer.attribute(
      null,
      ATTR_EXPORT_DATE,
      // #43：同文件名理由——导出日期写进 XML 属性，固定 ASCII 数字，
      // 保证任何 locale 下导入方都能按原样解析回读。
      SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()),
    )

    var exportedCount = 0
    val exportedKeys = mutableListOf<String>()

    serializer.startTag(null, TAG_PREFERENCES)
    if (backupPreferences.includePreferences.get()) {
      // Theme editor overrides are part of the appearance block; both are
      // controlled by includePreferences / includeTheme respectively.
      val includeTheme = backupPreferences.includeTheme.get()
      val allPreferences = preferenceStore.getAll()
      for ((key, value) in allPreferences) {
        if (value == null || isSensitiveKey(key)) continue
        if (!includeTheme && isThemeKey(key)) continue
        writePreference(serializer, key, value)
        exportedCount++
        exportedKeys.add("pref:$key")
      }
    }
    serializer.endTag(null, TAG_PREFERENCES)

    serializer.startTag(null, TAG_DATABASE)

    if (backupPreferences.includeNetworkConnections.get()) {
      val networkConnections = database.networkConnectionDao().getAllConnectionsList()
      serializer.startTag(null, TAG_NETWORK_CONNECTIONS)
      networkConnections.forEach { connection ->
        writeNetworkConnection(serializer, connection)
        exportedCount++
        exportedKeys.add("network:${connection.name}")
      }
      serializer.endTag(null, TAG_NETWORK_CONNECTIONS)
    }

    serializer.endTag(null, TAG_DATABASE)

    serializer.endTag(null, TAG_ROOT)
    serializer.endDocument()
    serializer.flush()

    return ExportStats(
      totalExported = exportedCount,
      exportedKeys = exportedKeys,
    )
  }


  private fun writePreference(
    serializer: XmlSerializer,
    key: String,
    value: Any,
  ) {
    serializer.startTag(null, TAG_PREFERENCE)
    serializer.attribute(null, ATTR_KEY, key)

    when (value) {
      is String -> {
        serializer.attribute(null, ATTR_TYPE, TYPE_STRING)
        serializer.attribute(null, ATTR_VALUE, value)
      }
      is Int -> {
        serializer.attribute(null, ATTR_TYPE, TYPE_INT)
        serializer.attribute(null, ATTR_VALUE, value.toString())
      }
      is Long -> {
        serializer.attribute(null, ATTR_TYPE, TYPE_LONG)
        serializer.attribute(null, ATTR_VALUE, value.toString())
      }
      is Float -> {
        serializer.attribute(null, ATTR_TYPE, TYPE_FLOAT)
        serializer.attribute(null, ATTR_VALUE, value.toString())
      }
      is Boolean -> {
        serializer.attribute(null, ATTR_TYPE, TYPE_BOOLEAN)
        serializer.attribute(null, ATTR_VALUE, value.toString())
      }
      is Set<*> -> {
        @Suppress("UNCHECKED_CAST")
        val stringSet = value as? Set<String>
        if (stringSet != null) {
          serializer.attribute(null, ATTR_TYPE, TYPE_STRING_SET)
          // Encode string set by joining with separator
          serializer.attribute(null, ATTR_VALUE, stringSet.joinToString(STRING_SET_SEPARATOR))
        }
      }
    }

    serializer.endTag(null, TAG_PREFERENCE)
  }


  private fun writeNetworkConnection(
    serializer: XmlSerializer,
    connection: NetworkConnection,
  ) {
    // 安全：username/password 属于凭据，与 SENSITIVE_KEYS 的处理保持一致，
    // 不写入导出 XML（导出文件可能落盘到云同步目录或被分享），导入端需用户重填。
    serializer.startTag(null, TAG_NETWORK_CONNECTION)
    serializer.attribute(null, "id", connection.id.toString())
    serializer.attribute(null, "name", connection.name)
    serializer.attribute(null, "protocol", connection.protocol.name)
    serializer.attribute(null, "host", connection.host)
    serializer.attribute(null, "port", connection.port.toString())
    serializer.attribute(null, "path", connection.path)
    serializer.attribute(null, "isAnonymous", connection.isAnonymous.toString())
    serializer.attribute(null, "lastConnected", connection.lastConnected.toString())
    serializer.attribute(null, "autoConnect", connection.autoConnect.toString())
    serializer.attribute(null, "useHttps", connection.useHttps.toString())
    serializer.endTag(null, TAG_NETWORK_CONNECTION)
  }

  private suspend fun readSettingsFromXml(inputStream: InputStream): ImportStats {
    val parser: XmlPullParser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(inputStream, "UTF-8")

    val stats = ImportStats()
    var eventType = parser.eventType

    val networkConnections = mutableListOf<NetworkConnection>()

    while (eventType != XmlPullParser.END_DOCUMENT) {
      when (eventType) {
        XmlPullParser.START_TAG -> {
          when (parser.name) {
            TAG_ROOT -> {
              val version = parser.getAttributeValue(null, ATTR_VERSION)
              stats.version = version ?: "unknown"
            }
            TAG_PREFERENCE -> {
              try {
                readPreference(parser)
                stats.imported++
              } catch (e: Exception) {
                stats.failed++
                stats.errors.add("Failed to import preference: ${e.message}")
              }
            }
            TAG_NETWORK_CONNECTION -> {
              try {
                networkConnections.add(readNetworkConnection(parser))
                stats.imported++
              } catch (e: Exception) {
                stats.failed++
                stats.errors.add("Failed to import network connection: ${e.message}")
              }
            }
          }
        }
      }
      eventType = parser.next()
    }

    // Insert all database data
    try {
      if (networkConnections.isNotEmpty()) {
        database.networkConnectionDao().insertAll(networkConnections)
      }
    } catch (e: Exception) {
      stats.failed++
      stats.errors.add("Failed to insert database data: ${e.message}")
    }

    return stats
  }


  private fun readPreference(parser: XmlPullParser) {
    val key = parser.getAttributeValue(null, ATTR_KEY) ?: return
    val type = parser.getAttributeValue(null, ATTR_TYPE) ?: return
    val valueStr = parser.getAttributeValue(null, ATTR_VALUE) ?: return

    // Get the SharedPreferences editor from the Android context
    // #37：替代 androidx.preference（已归档），文件名/模式保持一致
    // #43 UseKtx：改用 core-ktx 的 edit {}，其语义 = edit(){...}.apply()
    val sharedPrefs = com.viceren.tplayer.preferences.preference.defaultSharedPreferences(context)

    sharedPrefs.edit {
      when (type) {
        TYPE_STRING -> putString(key, valueStr)
        TYPE_INT -> putInt(key, valueStr.toIntOrNull() ?: 0)
        TYPE_LONG -> putLong(key, valueStr.toLongOrNull() ?: 0L)
        TYPE_FLOAT -> putFloat(key, valueStr.toFloatOrNull() ?: 0f)
        TYPE_BOOLEAN -> putBoolean(key, valueStr.toBoolean())
        TYPE_STRING_SET -> {
          val stringSet =
            if (valueStr.isEmpty()) {
              emptySet()
            } else {
              valueStr.split(STRING_SET_SEPARATOR).toSet()
            }
          putStringSet(key, stringSet)
        }
      }
    }
  }


  private fun readNetworkConnection(parser: XmlPullParser): NetworkConnection {
    return NetworkConnection(
      id = 0, // Will be auto-generated
      name = parser.getAttributeValue(null, "name") ?: "",
      protocol =
        NetworkProtocol.valueOf(
          parser.getAttributeValue(null, "protocol") ?: "SMB",
        ),
      host = parser.getAttributeValue(null, "host") ?: "",
      port = parser.getAttributeValue(null, "port")?.toIntOrNull() ?: 445,
      username = parser.getAttributeValue(null, "username") ?: "",
      password = parser.getAttributeValue(null, "password") ?: "",
      path = parser.getAttributeValue(null, "path") ?: "/",
      isAnonymous = parser.getAttributeValue(null, "isAnonymous")?.toBoolean() ?: false,
      lastConnected = parser.getAttributeValue(null, "lastConnected")?.toLongOrNull() ?: 0L,
      autoConnect = parser.getAttributeValue(null, "autoConnect")?.toBoolean() ?: false,
      // 旧版备份不含该属性时按 false 处理（HTTP），与 WebDavClient 默认值一致
      useHttps = parser.getAttributeValue(null, "useHttps")?.toBoolean() ?: false,
    )
  }

  fun getDefaultExportFilename(): String {
    // #43：文件名必须 ASCII。波斯/阿拉伯/印度等 locale 会用本地数字
    // 格式化日期，产出非 ASCII 文件名，导致按路径查找/分享失败。固定 Locale.US。
    val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    return "mpvEx_settings_${dateFormat.format(Date())}.xml"
  }

  data class ImportStats(
    var imported: Int = 0,
    var failed: Int = 0,
    var version: String = "unknown",
    val errors: MutableList<String> = mutableListOf(),
  )

  data class ExportStats(
    val totalExported: Int,
    val exportedKeys: List<String>,
  )
}

