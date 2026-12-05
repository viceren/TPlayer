package com.viceren.tplayer.utils.storage

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import java.io.File

/**
 * Resolves SAF tree URIs to local filesystem paths.
 *
 * Storage Access Framework only exposes document URIs, while the scanner and
 * player operate on plain file paths. For trees on internal storage (primary)
 * or mounted volumes, the document id maps directly to a filesystem path.
 */
object SafPathUtils {
  private const val TAG = "SafPathUtils"

  fun treeUriToPath(uri: Uri): String? {
    return try {
      val documentId = DocumentsContract.getTreeDocumentId(uri)
      val separator = documentId.indexOf(':')
      if (separator < 0) return null

      val volumeId = documentId.substring(0, separator)
      val relativePath = documentId.substring(separator + 1)

      val baseDirectory = if (volumeId.equals("primary", ignoreCase = true)) {
        Environment.getExternalStorageDirectory()
      } else {
        File("/storage/$volumeId")
      }

      val directory = if (relativePath.isBlank()) baseDirectory else File(baseDirectory, relativePath)
      if (directory.exists() && directory.isDirectory && directory.canRead()) {
        directory.absolutePath
      } else {
        Log.w(TAG, "Unable to map SAF tree: $documentId")
        null
      }
    } catch (e: Exception) {
      Log.e(TAG, "Failed to resolve SAF tree uri", e)
      null
    }
  }
}
