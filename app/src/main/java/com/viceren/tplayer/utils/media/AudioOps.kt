package com.viceren.tplayer.utils.media

import android.util.Log
import com.viceren.tplayer.repository.NetworkRepository
import com.viceren.tplayer.ui.browser.networkstreaming.proxy.NetworkStreamingProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.util.Locale

/**
 * Simple utility for automatically loading external audio tracks
 * Finds audio files in the same directory that match the video filename
 */
object AudioOps : KoinComponent {
  private const val TAG = "AudioOps"
  private val networkRepository: NetworkRepository by inject()
  private val mpv: com.viceren.tplayer.ui.player.MpvGateway by inject()

  private fun shouldSkipNetworkAudioAutoload(videoFilePath: String, videoFileName: String): Boolean {
    val p = videoFilePath.lowercase(Locale.getDefault())
    val n = videoFileName.lowercase(Locale.getDefault())

    val looksLikePlaylist =
      p.endsWith(".m3u") || p.endsWith(".m3u8") ||
        p.contains(".m3u?") || p.contains(".m3u8?") ||
        n.endsWith(".m3u") || n.endsWith(".m3u8")

    val genericName = n.isBlank() || n == "network stream"

    return looksLikePlaylist || genericName
  }

  suspend fun autoloadAudio(
    videoFilePath: String,
    videoFileName: String,
    networkConnectionId: Long = -1L,
    loadAllInDirectory: Boolean = false,
  ) = withContext(Dispatchers.IO) {
    try {
      // Skip file descriptor URIs (these don't have a parent directory concept)
      if (videoFilePath.startsWith("fd://")) return@withContext

      // For content:// URIs, we can't autoload (no access to parent directory)
      if (videoFilePath.startsWith("content://")) return@withContext

      // Check if this is a network file with connection ID (SMB/FTP/WebDAV via proxy)
      if (networkConnectionId != -1L) {
        autoloadNetworkFileAudio(videoFilePath, videoFileName, networkConnectionId, loadAllInDirectory)
        return@withContext
      }

      // Check if this is a network stream (http, https, ftp, ftps, smb, webdav, etc.)
      val isNetworkStream = videoFilePath.matches(Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*"))

      if (isNetworkStream) {
        if (shouldSkipNetworkAudioAutoload(videoFilePath, videoFileName)) {
          Log.d(TAG, "Skipping network audio autoload for: $videoFilePath")
          return@withContext
        }
        autoloadNetworkAudio(videoFilePath, videoFileName, loadAllInDirectory)
      } else {
        // For local files, scan the directory
        autoloadLocalAudio(videoFilePath, videoFileName, loadAllInDirectory)
      }
    } catch (e: Exception) {
      Log.e(TAG, "Error loading audio tracks", e)
    }
  }

  /**
   * Autoload audio tracks for network files (SMB/FTP/WebDAV)
   */
  private suspend fun autoloadNetworkFileAudio(
    videoFilePath: String,
    videoFileName: String,
    networkConnectionId: Long,
    loadAllInDirectory: Boolean,
  ) {
    try {
      Log.d(TAG, "Autoloading audio for network file: $videoFilePath")
      
      val connection = networkRepository.getConnectionById(networkConnectionId)
      if (connection == null) {
        Log.w(TAG, "Network connection not found: $networkConnectionId")
        return
      }

      val directoryPath = videoFilePath.substringBeforeLast('/', "")
      if (directoryPath.isEmpty()) {
        Log.w(TAG, "Could not determine directory path from: $videoFilePath")
        return
      }

      Log.d(TAG, "Scanning directory: $directoryPath")

      val baseName = videoFileName.substringBeforeLast('.')

      val filesResult = networkRepository.listFiles(connection, directoryPath)
      if (filesResult.isFailure) {
        Log.w(TAG, "Failed to list network directory: ${filesResult.exceptionOrNull()?.message}")
        return
      }

      val files = filesResult.getOrNull() ?: emptyList()
      
      // Filter for audio files
      val audioFiles = files.filter { file ->
        !file.isDirectory && isAudioFile(file.name) &&
          (loadAllInDirectory || file.name.substringBeforeLast('.').startsWith(baseName, ignoreCase = true))
      }

      if (audioFiles.isEmpty()) {
        Log.d(TAG, "No matching audio files found for: $baseName")
        return
      }

      Log.d(TAG, "Found ${audioFiles.size} audio file(s)")

      val proxy = NetworkStreamingProxy.getInstance()
      
      audioFiles.forEachIndexed { index, audio ->
        try {
          val displayName = audio.name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .takeIf { it.isNotBlank() } ?: audio.name

          Log.d(TAG, "Processing audio - name: '${audio.name}', displayName: '$displayName', path: '${audio.path}'")

          val urlSafeFilename = displayName
            .replace(" ", ".")
            .replace(Regex("[^a-zA-Z0-9._-]"), "")

          val streamId = "audio_$urlSafeFilename"
          val proxyUrl = proxy.registerStream(
            streamId = streamId,
            connection = connection,
            filePath = audio.path,
            fileSize = audio.size,
            mimeType = "audio/mpeg", // generic audio mime type
          )

          // Use "select" for the first audio, "auto" for others
          val flag = if (index == 0) "select" else "auto"
          mpv.command("audio-add", proxyUrl, flag)

          val trackCountAfter = mpv.getPropertyInt("track-list/count") ?: 0
          if (trackCountAfter > 0) {
            val newTrackIndex = trackCountAfter - 1
            mpv.setPropertyString("track-list/$newTrackIndex/title", displayName)
            Log.d(TAG, "Loaded network audio: '$displayName' (track $newTrackIndex) via proxy (flag=$flag)")
          } else {
            Log.d(TAG, "Loaded network audio: '$displayName' via proxy (flag=$flag)")
          }
        } catch (e: Exception) {
          Log.e(TAG, "Failed to load audio ${audio.name}: ${e.message}", e)
        }
      }
    } catch (e: Exception) {
      Log.e(TAG, "Error autoloading network audio", e)
    }
  }

  private suspend fun autoloadLocalAudio(
    videoFilePath: String,
    videoFileName: String,
    loadAllInDirectory: Boolean,
  ) {
    val videoFile = File(videoFilePath)
    val videoDirectory = videoFile.parentFile ?: return
    val baseName = videoFileName.substringBeforeLast('.')

    val audioFiles =
      videoDirectory.listFiles()?.filter { file ->
        file.isFile && isAudioFile(file.name) &&
          (loadAllInDirectory || file.nameWithoutExtension.startsWith(baseName, ignoreCase = true))
      } ?: emptyList()

    if (audioFiles.isNotEmpty()) {
      withContext(Dispatchers.Main) {
        audioFiles.forEachIndexed { index, audio ->
          // MPV command format: audio-add <url> [<flags> [<title>]]
          val flag = if (index == 0) "select" else "auto"
          mpv.command("audio-add", audio.absolutePath, flag, audio.name)
          Log.d(TAG, "Loaded local audio: ${audio.name} (flag=$flag)")
        }
      }
    }
  }

  private suspend fun autoloadNetworkAudio(
    videoFilePath: String,
    videoFileName: String,
    loadAllInDirectory: Boolean,
  ) {
    val baseName = videoFileName.substringBeforeLast('.')
    val lastSlashIndex = videoFilePath.lastIndexOf('/')
    if (lastSlashIndex == -1) return

    val baseUrl = videoFilePath.substring(0, lastSlashIndex + 1)

    // Common audio extensions to try
    val audioExtensions = if (loadAllInDirectory) {
      // For load all, we'd need directory listing which isn't available for HTTP
      // So we try common extensions
      listOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "ac3", "dts", "eac3")
    } else {
      listOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "ac3", "dts", "eac3")
    }

    audioExtensions.forEachIndexed { index, ext ->
      val audioUrl = "$baseUrl$baseName.$ext"
      try {
        val flag = if (index == 0) "select" else "auto"
        mpv.command("audio-add", audioUrl, flag, "$baseName.$ext")
        Log.d(TAG, "Attempting to load network audio: $audioUrl (flag=$flag)")
      } catch (e: Exception) {
        Log.d(TAG, "Could not load network audio $audioUrl: ${e.message}")
      }
    }
  }

  private fun isAudioFile(fileName: String): Boolean {
    val extension = fileName.substringAfterLast('.', "").lowercase(Locale.getDefault())
    return extension in setOf(
      // Common & modern
      "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav",
      // Surround / HD
      "ac3", "dts", "eac3", "truehd", "atmos", "thd", "dtc",
      // Legacy / Professional
      "wma", "ape", "wv", "tak", "tta", "ofr", "alac",
      // Streaming / Web
      "weba", "spx", "mka",
      // Broadcast / Mobile
      "amr", "awb", "gsm", "qcp",
    )
  }
}