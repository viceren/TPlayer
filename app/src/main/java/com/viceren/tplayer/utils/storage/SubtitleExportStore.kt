package com.viceren.tplayer.utils.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File

/**
 * 将生成/翻译后的字幕保存到媒体库。
 *
 * 优先保存到视频所在的相对目录（通过 MediaStore 查询），
 * 无法获取时回退到 Download/TPlayer，确保清理缓存后字幕仍在。
 */
object SubtitleExportStore {
  private const val TAG = "SubtitleExportStore"
  private const val FALLBACK_DIR = "Download/TPlayer"

  fun saveBesideVideo(context: Context, videoUri: Uri, displayName: String, bytes: ByteArray): Uri? {
    val relativePath = queryRelativePath(context, videoUri)
      ?: FALLBACK_DIR
    return save(context, displayName, bytes, relativePath)
  }

  fun save(context: Context, displayName: String, bytes: ByteArray, relativePath: String = FALLBACK_DIR): Uri? {
    return runCatching {
      val resolver = context.contentResolver
      val mime = when (displayName.substringAfterLast('.', "srt").lowercase()) {
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        else -> "application/x-subrip"
      }
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueName(context, displayName, relativePath))
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath.trimEnd('/'))
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
      val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      } else {
        MediaStore.Files.getContentUri("external")
      }
      val uri = resolver.insert(collection, values) ?: return null
      resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: run {
        resolver.delete(uri, null, null)
        return null
      }
      values.clear()
      values.put(MediaStore.MediaColumns.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
      uri
    }.onFailure { Log.w(TAG, "save failed: ${it.message}") }.getOrNull()
  }

  private fun queryRelativePath(context: Context, videoUri: Uri): String? = runCatching {
    if (videoUri.scheme != "content") return null
    context.contentResolver.query(
      videoUri,
      arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
      null,
      null,
      null,
    )?.use { cursor ->
      if (cursor.moveToFirst()) {
        val index = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        if (index >= 0) cursor.getString(index) else null
      } else {
        null
      }
    }
  }.getOrNull()

  private fun uniqueName(context: Context, displayName: String, relativePath: String): String {
    val base = displayName.substringBeforeLast('.')
    val ext = displayName.substringAfterLast('.', "srt")
    val dir = File(Environment.getExternalStorageDirectory(), relativePath)
    var candidate = displayName
    var index = 1
    while (File(dir, candidate).exists() && index < 100) {
      candidate = "$base ($index).$ext"
      index++
    }
    return candidate
  }
}
