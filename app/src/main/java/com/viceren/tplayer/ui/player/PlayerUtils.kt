package com.viceren.tplayer.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import com.viceren.tplayer.ui.player.PlayerActivity.Companion.TAG
import com.viceren.tplayer.utils.media.HttpUtils
import `is`.xyz.mpv.MPVNode
import `is`.xyz.mpv.Utils
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLDecoder

/**
 * Storage path constants for Android's various storage locations.
 */
private object StoragePaths {
  const val PRIMARY_PREFIX = "primary:"
  const val RAW_PREFIX = "raw:"
  const val PRIMARY_STORAGE = "/storage/emulated/0"
  const val EXTERNAL_STORAGE = "/storage"
  const val MEDIA_RW = "/mnt/media_rw"
}

/**
 * Resolves content:// URIs to paths MPV can play.
 *
 * Tries multiple resolution strategies because Android's storage system varies by:
 * - Android version (pre-10, 10+, 11+ with scoped storage)
 * - Storage type (internal, external SD, SAF documents)
 * - Content provider implementation
 *
 * Falls back to file descriptor if real path cannot be determined.
 */
internal fun Uri.openContentFd(context: Context): String? =
  tryFileDescriptorPath(context)
    ?: tryMediaStoreQuery(context)
    ?: tryDocumentUriParsing(context)
    ?: tryFileDescriptorFallback(context)

/**
 * Method 1: Extract real filesystem path from file descriptor.
 * Works best for most content URIs on modern Android.
 */
private fun Uri.tryFileDescriptorPath(context: Context): String? =
  runCatching {
    context.contentResolver.openFileDescriptor(this, "r")?.use { pfd ->
      Utils.findRealPath(pfd.fd)?.also {
        Log.d(TAG, "Resolved via file descriptor: $it")
      }
    }
  }.getOrNull()

/**
 * Method 2: Query MediaStore for direct file path.
 * Works for media files indexed by MediaStore (videos, music, images).
 */
private fun Uri.tryMediaStoreQuery(context: Context): String? =
  runCatching {
    context.contentResolver
      .query(this, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
      ?.use { cursor ->
        if (cursor.moveToFirst()) {
          val columnIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
          if (columnIndex != -1) {
            cursor
              .getString(columnIndex)
              ?.takeIf { path ->
                path.isNotBlank() && File(path).exists()
              }?.also {
                Log.d(TAG, "Resolved via MediaStore: $it")
              }
          } else {
            null
          }
        } else {
          null
        }
      }
  }.onFailure { e ->
    Log.d(TAG, "MediaStore query failed: ${e.message}")
  }.getOrNull()

/**
 * Method 3: Parse DocumentsContract URIs manually.
 *
 * Document IDs have format: "storageType:path"
 * Examples:
 * - "primary:DCIM/video.mp4" → /storage/emulated/0/DCIM/video.mp4
 * - "raw:/storage/1234-5678/Movies/file.mp4" → /storage/1234-5678/Movies/file.mp4
 * - "1234-5678:Movies/video.mp4" → External SD card path
 */
private fun Uri.tryDocumentUriParsing(context: Context): String? {
  if (!DocumentsContract.isDocumentUri(context, this)) return null

  return runCatching {
    val docId = DocumentsContract.getDocumentId(this)
    Log.d(TAG, "Parsing document ID: $docId")

    when {
      docId.startsWith(StoragePaths.PRIMARY_PREFIX) -> {
        tryPrimaryStoragePath(docId)
      }
      docId.startsWith(StoragePaths.RAW_PREFIX) -> {
        tryRawPath(docId)
      }

      docId.contains(":") -> {
        tryExternalStoragePaths(docId)
      }

      else -> null
    }
  }.onFailure { e ->
    Log.d(TAG, "Document URI parsing failed: ${e.message}")
  }.getOrNull()
}

private fun tryPrimaryStoragePath(docId: String): String? {
  val path = docId.substringAfter(StoragePaths.PRIMARY_PREFIX)
  val fullPath = "${StoragePaths.PRIMARY_STORAGE}/$path"
  return fullPath.takeIf { File(it).exists() }?.also {
    Log.d(TAG, "Resolved document URI to primary storage: $it")
  }
}

private fun tryRawPath(docId: String): String? {
  val rawPath = docId.substringAfter(StoragePaths.RAW_PREFIX)
  return rawPath.takeIf { File(it).exists() }?.also {
    Log.d(TAG, "Resolved document URI from raw path: $it")
  }
}

/**
 * Tries multiple common mount points for external storage.
 * External SD cards can be mounted at different locations depending on manufacturer.
 */
private fun tryExternalStoragePaths(docId: String): String? {
  val path = docId.substringAfter(":")
  val possiblePaths =
    listOf(
      "${StoragePaths.PRIMARY_STORAGE}/$path",
      "${StoragePaths.EXTERNAL_STORAGE}/$path",
      "${StoragePaths.MEDIA_RW}/$path",
    )

  return possiblePaths.firstOrNull { File(it).exists() }?.also {
    Log.d(TAG, "Resolved document URI to: $it")
  }
}

/**
 * Fallback: Return file descriptor URI.
 * MPV can play directly from fd:// when filesystem path is unavailable.
 * Common with scoped storage on Android 11+.
 */
@SuppressLint("Recycle")
private fun Uri.tryFileDescriptorFallback(context: Context): String? =
  runCatching {
    context.contentResolver.openFileDescriptor(this, "r")?.detachFd()?.let { fd ->
      "fd://$fd".also {
        Log.d(TAG, "Using file descriptor fallback: $it")
      }
    }
  }.getOrNull()

/**
 * Resolves any URI to a format MPV can play.
 *
 * Returns null if URI scheme is null or unsupported.
 */
internal fun Uri.resolveUri(context: Context): String? {
  if (scheme == null) {
    Log.e(TAG, "URI has null scheme: $this")
    return null
  }

  return when (scheme) {
    "file" -> path
    "content" -> openContentFd(context)
    "data" -> "data://$schemeSpecificPart"
    in Utils.PROTOCOLS -> toString()
    else -> {
      Log.e(TAG, "Unsupported URI scheme: $scheme")
      null
    }
  }
}

/**
 * Sanitizes JSON strings from MPV by fixing invalid escape sequences.
 * 
 * MPV's C library may generate JSON with unescaped backslashes (e.g., in file paths
 * like "Signs\Songs"). This function fixes invalid escape sequences by properly
 * escaping backslashes that aren't part of valid JSON escape sequences.
 * 
 * Valid JSON escape sequences: \" \\ \/ \b \f \n \r \t \uXXXX
 */
fun sanitizeJsonString(jsonString: String): String {
  val result = StringBuilder(jsonString.length)
  var i = 0
  var inString = false
  
  while (i < jsonString.length) {
    val char = jsonString[i]
    
    when {
      // Track if we're inside a string literal
      char == '"' && (i == 0 || jsonString[i - 1] != '\\') -> {
        inString = !inString
        result.append(char)
        i++
      }
      // Handle backslashes inside string literals
      char == '\\' && inString && i + 1 < jsonString.length -> {
        val nextChar = jsonString[i + 1]
        
        // Check if this is a valid escape sequence
        val isValidEscape = when (nextChar) {
          '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> true
          'u' -> i + 5 < jsonString.length // \uXXXX format
          else -> false
        }
        
        if (isValidEscape) {
          // Valid escape sequence, keep as-is
          result.append(char)
          i++
        } else {
          // Invalid escape sequence, escape the backslash
          result.append("\\\\")
          i++
        }
      }
      else -> {
        result.append(char)
        i++
      }
    }
  }
  
  return result.toString()
}

/**
 * Deserializes MPV's native node structure to Kotlin data classes.
 * MPV uses C-style tree structures (MPVNode) which we convert to typed objects.
 * 
 * Sanitizes the JSON before parsing to handle invalid escape sequences from MPV.
 */
inline fun <reified T> MPVNode.toObject(json: Json): T {
  val jsonString = toJson()
  val sanitizedJson = sanitizeJsonString(jsonString)
  return json.decodeFromString<T>(sanitizedJson)
}

// ==================== Intent / URI / 文件名解析（#38a：从 PlayerActivity 迁出） ====================
//
// 这一组函数只依赖传入的 Context 与 Intent/Uri，不触碰 Activity 的任何字段，
// 是从 PlayerActivity 中抽出的最完整自包含域（原 1418-1600 行）。

/**
 * 从 Intent 解析出文件路径（#38a）。
 *
 * 支持三种入口：VIEW（data）、SEND（EXTRA_STREAM 或 EXTRA_TEXT）、
 * 以及自定义的 "uri" extra。
 */
internal fun parsePathFromIntent(intent: Intent, context: Context): String? =
  when (intent.action) {
    Intent.ACTION_VIEW -> intent.data?.resolveUri(context)
    Intent.ACTION_SEND -> parsePathFromSendIntent(intent, context)
    else -> intent.getStringExtra("uri")
  }

/**
 * 从 SEND Intent 解析文件路径（#38a）。
 *
 * 优先 EXTRA_STREAM（Uri），其次 EXTRA_TEXT（可解析为层级化 URI 的文本）。
 */
internal fun parsePathFromSendIntent(intent: Intent, context: Context): String? =
  if (intent.hasExtra(Intent.EXTRA_STREAM)) {
    // minSdk 35 (>=TIRAMISU)：直接用带类型的 API，无需旧版分支
    val uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    uri?.resolveUri(context)
  } else {
    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
      val uri = text.trim().toUri()
      if (uri.isHierarchical && !uri.isRelative) {
        uri.resolveUri(context)
      } else {
        null
      }
    }
  }

/**
 * 从 Intent 提取并解析文件名（#38a）。
 *
 * 优先级：title extra → filename extra → content resolver 显示名 → URI 推断。
 * 都不可得时返回空串。
 */
internal fun getFileNameFromIntent(
  intent: Intent,
  context: Context,
  displayNameResolver: (Uri) -> String?,
): String {
  // First check if a custom title/filename was provided via intent extras
  intent.getStringExtra("title")?.let { return it }
  intent.getStringExtra("filename")?.let { return it }

  val uri = extractUriFromIntent(intent) ?: return ""

  // Try content resolver first for content:// URIs
  displayNameResolver(uri)?.let { return it }

  // Extract filename from URL/URI
  return extractFileNameFromUri(uri)
}

/**
 * 从 URI 推断文件名（#38a），正确处理 URL 编码与网络流。
 *
 * 网络流（http/https）会去掉 query/fragment；本地文件保留 `#`
 * （它可能是文件名的合法部分）。
 */
internal fun extractFileNameFromUri(uri: Uri): String {
  // For HTTP/HTTPS URLs, extract from path (will be updated async via HTTP headers)
  if (HttpUtils.isNetworkStream(uri)) {
    // Get the last path segment and decode URL encoding
    val path = uri.path ?: return uri.host ?: "Network Stream"
    val lastSegment = path.substringAfterLast("/")

    if (lastSegment.isNotBlank()) {
      // Decode URL encoding (e.g., %20 -> space)
      return try {
        URLDecoder.decode(lastSegment, "UTF-8")
          .substringBefore("?") // Remove query parameters
          .substringBefore("#") // Remove fragments (only for network streams)
          .takeIf { it.isNotBlank() } ?: uri.host ?: "Network Stream"
      } catch (e: Exception) {
        lastSegment
          .substringBefore("?")
          .substringBefore("#")
      }
    }

    // If no filename in path, use hostname
    return uri.host ?: "Network Stream"
  }

  // For file:// and content:// URIs - preserve # characters as they're part of the filename
  val lastSegment = uri.lastPathSegment?.substringAfterLast("/") ?: uri.path ?: "未知视频"

  // For local files, only decode URL encoding but preserve # characters
  return try {
    URLDecoder.decode(lastSegment, "UTF-8")
  } catch (e: Exception) {
    lastSegment
  }
}

/**
 * 从 Intent 提取 URI（#38a）。
 *
 * `text/plain` 类型取 EXTRA_TEXT 并解析；其余取 data 或 EXTRA_STREAM。
 */
internal fun extractUriFromIntent(intent: Intent): Uri? =
  if (intent.type == "text/plain") {
    intent.getStringExtra(Intent.EXTRA_TEXT)?.toUri()
  } else {
    // minSdk 35 (>=TIRAMISU)：带类型 API 恒定可用
    intent.data ?: intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
  }

/**
 * 通过 content resolver 查询 URI 的显示名（#38a）。
 *
 * 查询失败/无记录时返回 null，由调用方回退到 URI 推断。
 */
internal fun getDisplayNameFromUri(uri: Uri, context: Context): String? =
  runCatching {
    context.contentResolver
      .query(
        uri,
        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
        null,
        null,
        null,
      )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
  }.onFailure { e ->
    Log.e(TAG, "Error getting display name from URI", e)
  }.getOrNull()

/**
 * 把 Intent 的 URI 转成 MPV 可播放的字符串（#38a）。
 *
 * content:// 走 openContentFd 解析（可能得到 fd:// 或真实路径）；其余原样返回。
 */
internal fun getPlayableUriFromIntent(intent: Intent, context: Context): String? {
  val uri = parsePathFromIntent(intent, context) ?: return null
  return if (uri.startsWith("content://")) {
    uri.toUri().openContentFd(context)
  } else {
    uri
  }
}

/**
 * 选择播放历史键（#38：从 PlayerActivity.loadPlaylistItemInternal 抽出的纯逻辑）。
 *
 * 原实现是一个约 20 行的 when，横跨 MediaStore DATA 列查询、file:// 分支与
 * 兜底，内嵌在 Activity 里无法单测。
 *
 * **刻意不接 `android.net.Uri`** ：JVM 单测里 android.jar 是 stub，
 * `Uri.parse()` 直接返回 null（实测 NPE: parse(...) must not be null），
 * 传 Uri 的函数等于自弃测试能力。改为由调用方传入 scheme/path/uriString
 * 三个原始值，本函数只做"该用哪个"的决策。
 *
 * 优先级：MediaStore.DATA 列 → file:// 的 path → uri.toString() 兜底。
 * 注意 DATA 列在 API 29+ 对非本应用创建的 Uri 可能为 null 或空串，
 * 故必须有兜底，否则播放历史键为空。
 */
internal fun resolveFilePathForHistory(
  scheme: String?,
  path: String?,
  uriString: String,
  dataColumnValue: String?,
): String =
  when {
    !dataColumnValue.isNullOrBlank() -> dataColumnValue
    scheme == "file" -> path ?: uriString
    else -> uriString
  }

/**
 * 播放进度百分比（0–100，已 clamp）（#38：抽自
 * `PlayerViewModel.getPlaylistData` 的内联计算）。
 *
 * 三条边界：duration <= 0（未知）返回 0；pos 超界时 clamp 到 0~100；
 * pos/duration 均为 Int，除法前必须转 Float 否则整除得 0。
 *
 * @param currentPos 当前位置（秒）
 * @param duration 总时长（秒）；<= 0 返回 0
 */
internal fun computeProgressPercent(currentPos: Int, duration: Int): Float {
  if (duration <= 0) return 0f
  return ((currentPos.toFloat() / duration.toFloat()) * 100f).coerceIn(0f, 100f)
}

/**
 * 视频输出宽高比计算（#38：抽自 `MPVView.getVideoOutAspect` 的核心计算部分）。
 *
 * 原实现的 mpv 属性读取与计算逻辑混在一起，无法测试；这里把三个输入作为
 * 参数传入（调用方负责读 mpv），计算本身可测。
 *
 * 规则（三条都是易错边界，各有单测固定）：
 * 1. rawAspect 无效（null 或 < 0.001）时，退回用 width/height 计算；
 *    width/height 任一 <= 0 则无解（返回 null）
 * 2. 最终宽高比 <= 0.001 视为无解（**注意**：原实现里这个 return null 是
 *    `?.let { return null }` 的 non-local return，语义就是整个函数返回 null）
 * 3. `rotate % 180 == 90`（即 90/270 度）时宽高比取倒数——手机竖拍视频
 *    带旋转元数据的场景，不纠正会显示成横向拉伸
 *
 * @param rawAspect mpv 的 `video-params/aspect`；null 表示无该属性
 * @param width 视频宽（px）；<= 0 表示未知
 * @param height 视频高（px）；<= 0 表示未知
 * @param rotate mpv 的 `video-params/rotate`
 */
internal fun computeVideoOutAspect(
  rawAspect: Double?,
  width: Int,
  height: Int,
  rotate: Int,
): Double? {
  val aspect = if (rawAspect == null || rawAspect < 0.001) {
    if (width > 0 && height > 0) width.toDouble() / height.toDouble() else null
  } else {
    rawAspect
  }

  if (aspect == null || aspect <= 0.001) return null

  val isRotated = (rotate % 180 == 90)
  return if (isRotated) 1.0 / aspect else aspect
}

/**
 * 判断该 URI 是否 M3U/M3U8 播放列表流（#38）。
 *
 * 原实现有三处几乎相同的重复判断，且写法是
 * `lower.contains(".m3u8") || lower.contains(".m3u")`：
 * - 冗余：contains 已涵盖 endsWith，`contains || endsWith` 是重复判断
 * - 误判：路径中段出现扩展名（目录名 `.m3u-backup`、文件名
 *   `my.m3u.recording.mp4`）会被判成 M3U 流，后果是 MPV 不设
 *   force-media-title、媒体标题显示异常
 *
 * 现统一为"扩展名必须在末尾，或紧跟查询串之前"。
 * 大小写不敏感：HTTP 服务可能返回 INDEX.M3U8 / Video.M3u。
 */
internal fun isM3uUri(uriString: String): Boolean {
  val lower = uriString.lowercase()
  return lower.endsWith(".m3u") ||
    lower.endsWith(".m3u8") ||
    lower.contains(".m3u8?") ||
    lower.contains(".m3u?")
}

/**
 * 网络流的字幕/音轨自动加载是否应该跳过（#38：合并 AudioOps 与 SubtitleOps
 * 里两份**字节级完全相同**的 `shouldSkipNetwork*Autoload`）。
 *
 * 跳过条件（两者都适用，且与字幕/音轨无关，故合并）：
 * 1. 路径或文件名看起来是 M3U/M3U8 播放列表——这类"文件"是列表而非
 *    单个媒体，按它找同名字幕/音轨没有意义
 * 2. 文件名是空或占位符（"network stream"）——无法据此构造媒体名
 *
 * @param videoFilePath 视频路径或 URL
 * @param videoFileName 视频显示名（可能是占位符）
 */
internal fun shouldSkipNetworkAutoload(
  videoFilePath: String,
  videoFileName: String,
): Boolean {
  // 原实现对 fileName 也做 lowercase 再比较，这里保持该行为
  // （"NETWORK STREAM" 同样应视为占位符）。
  val lowerName = videoFileName.lowercase()

  val looksLikePlaylist =
    isM3uUri(videoFilePath) ||
      lowerName.endsWith(".m3u") ||
      lowerName.endsWith(".m3u8")

  val genericName = videoFileName.isBlank() || lowerName == "network stream"

  return looksLikePlaylist || genericName
}

/**
 * 计算退出时要保存的播放位置（#38：抽自 PlayerActivity.calculateSavePosition）。
 *
 * 语义（三个易错点都有单测固定）：
 * 1. 用户关闭"退出时保存进度"时，**保留旧值**而非写 0——否则重新打开会从头播。
 * 2. 保存的前提是 `pos < duration - 1`：距结尾不足 1 秒算"已看完"，
 *    写 0 让下次从头播（符合"看完的不续播"直觉）。
 * 3. duration <= 0（元数据还没拿到，如网络流慢加载）时 pos 也 < duration-1
 *    不成立，返回 0——此时不该保存一个可能是 0 的进度。
 *
 * @param savePositionOnQuit 用户偏好："退出时保存进度"
 * @param pos 当前位置（秒）
 * @param duration 总时长（秒）；<= 0 表示未知
 * @param oldLastPosition 上次保存的位置；偏好关闭或当前位置无效时回退到它
 */
internal fun calculateSavePosition(
  savePositionOnQuit: Boolean,
  pos: Int,
  duration: Int,
  oldLastPosition: Int,
): Int {
  if (!savePositionOnQuit) return oldLastPosition
  // 只接受"明显没看完"的位置：距结尾至少还有 1 秒
  return if (pos < duration - 1) pos else 0
}

/**
 * 判断该视频是否算"已看过"（#38：抽自 PlayerActivity.saveVideoPlaybackState 的
 * `hasBeenWatched` 计算，原为 12 行内联表达式，无法单测）。
 *
 * 满足任一条件即视为已看过：
 * 1. 当前进度已达用户阈值（百分比，如 90%）
 * 2. 已播放到距结尾不足 1 秒（视为看完，容忍 float 误差）
 * 3. 本次会话的保存进度已达阈值（退出时保存的是"中途"位置的情况）
 * 4. 上次保存时就已标记为已看过（**单调不回退**：一旦看过永远显示看过）
 *
 * @param durationSeconds 总时长（秒）；<= 0 时进度类判定全部不成立
 * @param currentPos 当前位置（秒）
 * @param lastPosition 本次要保存的位置（秒）
 * @param watchedThresholdPercent 用户偏好阈值（0-100）
 * @param alreadyWatched 旧记录里是否已标记已看过
 */
/**
 * 判断该视频是否算"已看过"（#38：抽自 PlayerActivity.saveVideoPlaybackState 的
 * `hasBeenWatched` 计算，原为 12 行内联表达式，无法单测）。
 *
 * 满足任一条件即视为已看过：
 * 1. 当前进度已达用户阈值（百分比，如 90%）
 * 2. 已播放到距结尾不足 1 秒（视为看完，容忍 float 误差）
 * 3. 本次会话的保存进度已达阈值（退出时保存的是"中途"位置的情况）
 * 4. 上次保存时就已标记为已看过（**单调不回退**：一旦看过永远显示看过）
 *
 * @param durationSeconds 总时长（秒）；<= 0 时进度类判定全部不成立
 * @param currentPos 当前位置（秒）
 * @param lastPosition 本次要保存的位置（秒）
 * @param watchedThresholdPercent 用户偏好阈值（0-100）
 * @param alreadyWatched 旧记录里是否已标记已看过
 */
internal fun isMarkedWatched(
  durationSeconds: Int,
  currentPos: Int,
  lastPosition: Int,
  watchedThresholdPercent: Int,
  alreadyWatched: Boolean,
): Boolean {
  if (durationSeconds <= 0) return alreadyWatched

  val threshold = watchedThresholdPercent / 100f
  val progress = currentPos.toFloat() / durationSeconds
  val lastProgress = lastPosition.toFloat() / durationSeconds

  val isFinished = currentPos >= durationSeconds - 1
  val reachedThreshold = progress >= threshold
  val lastReachedThreshold = lastProgress >= threshold

  return reachedThreshold || isFinished || lastReachedThreshold || alreadyWatched
}

/**
 * 文件扩展名 → MIME 类型（#38：合并 FtpClient / SmbClient / WebDavClient
 * 三份**字节级完全相同**的 `getMimeType`，各约 45 行）。
 *
 * 三处零分歧，是纯粹的"复制了三遍"。抽到这里后三个客户端各自委托，
 * 以后新增视频格式只改一处。
 *
 * **与原实现的唯一行为差异（有意修复）**：原实现直接
 * `substringAfterLast('.')`，遇到带查询串的 URL（如 `live.ts?token=x`）
 * 会取到 `ts?token=x` 而返回 null。这里先去掉 `?` 及其后的查询串
 * 与 `#` 片段，再取扩展名——对本地路径无影响（不含 ?/#），对流媒体 URL
 * 是修复。
 *
 * @param fileName 文件名或 URL（含扩展名）
 * @return MIME 类型；**未收录的扩展名返回 null**——调用方应据此决定
 *   是否仍按视频处理（三个客户端原本都是这个语义：null 表示"不认"，由
 *   各自的 handledExtensions 之类再过滤）。常见视频格式已收录；
 *   字幕/音频/图片格式**故意不收**：这三个客户端只列举视频。
 */
internal fun videoMimeType(fileName: String): String? {
  // 去掉查询串与片段，避免 "live.ts?token=abc" 取到 "ts?token=abc"
  val path = fileName.substringBefore('?').substringBefore('#')
  val extension = path.substringAfterLast('.', "").lowercase()
  return when (extension) {
    "mp4", "m4v" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "avi" -> "video/x-msvideo"
    "mov" -> "video/quicktime"
    "wmv" -> "video/x-ms-wmv"
    "flv" -> "video/x-flv"
    "webm" -> "video/webm"
    "mpeg", "mpg" -> "video/mpeg"
    "3gp" -> "video/3gpp"
    "ts" -> "video/mp2t"
    else -> null
  }
}

/**
 * 视频在视图内的实际显示尺寸（#38：合并 GestureHandler 里两份完全相同的
 * `videoDisplaySize`）。
 *
 * 原本是 `MPVLib.getPropertyDouble("video-params/aspect")` + 视图 size 的
 * 混合计算，不是纯函数。这里把两个输入作为参数传入，计算本身可测。
 *
 * 规则（letterbox/pillarbox 适配）：
 * - 视频宽高比 >= 视图宽高比 → 宽度撑满，高度按比例收缩
 * - 否则 → 高度撑满，宽度按比例收缩
 *
 * @param viewWidth 视图宽（px）
 * @param viewHeight 视图高（px）
 * @param videoAspect 视频宽高比；<= 0 或 NaN 时视为与视图相同（不缩放）
 * @return (显示宽, 显示高)
 */
internal fun videoDisplaySize(
  viewWidth: Float,
  viewHeight: Float,
  videoAspect: Float,
): Pair<Float, Float> {
  if (viewWidth <= 0f || viewHeight <= 0f) return Pair(0f, 0f)

  val sw = viewWidth
  val sh = viewHeight
  // 视频宽高比不可用时退回视图比例（等价于"不缩放"）
  val va = if (videoAspect > 0f && !videoAspect.isNaN()) videoAspect else (sw / sh)
  val sa = sw / sh

  return if (va >= sa) Pair(sw, sw / va) else Pair(sh * va, sh)
}