package com.viceren.tplayer.utils.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import android.util.Log
import com.viceren.tplayer.domain.media.model.Video
import com.viceren.tplayer.utils.media.MediaInfoOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/**
 * Video Scanning Utilities
 * Handles video file scanning and metadata extraction
 */
object VideoScanUtils {
    private const val TAG = "VideoScanUtils"
    
    /**
     * Video metadata extracted from files
     */
    data class VideoMetadata(
        val duration: Long,
        val mimeType: String,
        val width: Int = 0,
        val height: Int = 0,
    )
    
    /**
     * Get all videos in a specific folder
     * MediaStore first, filesystem fallback for external devices
     */
    suspend fun getVideosInFolder(
        context: Context,
        folderPath: String,
        filterConfig: FileFilterUtils.FilterConfig = FileFilterUtils.FilterConfig.DEFAULT
    ): List<Video> = withContext(Dispatchers.IO) {
        val videosMap = mutableMapOf<String, Video>()
        
        // Try MediaStore first (fast)
        scanVideosFromMediaStore(context, folderPath, videosMap, filterConfig)
        
        // Fallback to filesystem if MediaStore returned nothing
        val folder = File(folderPath)
        if (folder.exists() && folder.canRead() && videosMap.isEmpty()) {
            scanVideosFromFileSystem(context, folder, videosMap, filterConfig)
        }
        
        videosMap.values.sortedBy { it.displayName.lowercase(Locale.getDefault()) }
    }
    
    /**
     * Scan videos from MediaStore
     */
    private fun scanVideosFromMediaStore(
        context: Context,
        folderPath: String,
        videosMap: MutableMap<String, Video>,
        filterConfig: FileFilterUtils.FilterConfig
    ) {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT
        )
        
        val selection = "${MediaStore.Video.Media.DATA} LIKE ?"
        val selectionArgs = arrayOf("$folderPath/%")
        
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Video.Media.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
                val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val dateModifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val mimeTypeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val widthColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val heightColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataColumn)
                    val file = File(path)
                    
                    // Only direct children
                    if (file.parent != folderPath) continue
                    if (!file.exists()) continue
                    
                    val id = cursor.getLong(idColumn)
                    val displayName = cursor.getString(nameColumn)
                    val title = file.nameWithoutExtension
                    val size = cursor.getLong(sizeColumn)
                    val duration = cursor.getLong(durationColumn)
                    val dateModified = cursor.getLong(dateModifiedColumn)
                    val dateAdded = cursor.getLong(dateAddedColumn)
                    val mimeType = cursor.getString(mimeTypeColumn) ?: "video/*"
                    val width = cursor.getInt(widthColumn)
                    val height = cursor.getInt(heightColumn)
                    
                    // Apply filters
                    if (FileFilterUtils.shouldSkipVideoByDuration(duration, filterConfig)) {
                        continue
                    }
                    if (filterConfig.scanMinSizeBytes > 0 && size < filterConfig.scanMinSizeBytes) {
                        continue
                    }
                    
                    val uri = Uri.withAppendedPath(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id.toString()
                    )
                    
                    videosMap[path] = Video(
                        id = id,
                        title = title,
                        displayName = displayName,
                        path = path,
                        uri = uri,
                        duration = duration,
                        durationFormatted = formatDuration(duration),
                        size = size,
                        sizeFormatted = formatFileSize(size),
                        dateModified = dateModified,
                        dateAdded = dateAdded,
                        mimeType = mimeType,
                        bucketId = folderPath,
                        bucketDisplayName = File(folderPath).name,
                        width = width,
                        height = height,
                        fps = 0f,
                        resolution = formatResolution(width, height),
                        hasEmbeddedSubtitles = false,
                        subtitleCodec = ""
                    )
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "MediaStore video scan error", e)
        }
    }
    
    /**
     * Scan videos from filesystem (fallback)
     */
    private fun scanVideosFromFileSystem(
        context: Context,
        folder: File,
        videosMap: MutableMap<String, Video>,
        filterConfig: FileFilterUtils.FilterConfig
    ) {
        try {
            val files = folder.listFiles() ?: return
            
            for (file in files) {
                try {
                    if (!file.isFile) continue
                    
                    val extension = file.extension.lowercase(Locale.getDefault())
                    if (!FileTypeUtils.VIDEO_EXTENSIONS.contains(extension)) continue
                    
                    val path = file.absolutePath
                    if (videosMap.containsKey(path)) continue
                    
                    // Apply size filter early
                    if (filterConfig.scanMinSizeBytes > 0 && file.length() < filterConfig.scanMinSizeBytes) {
                        continue
                    }
                    
                    val uri = Uri.fromFile(file)
                    val displayName = file.name
                    val title = file.nameWithoutExtension
                    val size = file.length()
                    val dateModified = file.lastModified() / 1000
                    
                    // Extract metadata
                    val metadata = extractVideoMetadata(context, file)
                    
                    // Apply duration filter
                    if (FileFilterUtils.shouldSkipVideoByDuration(metadata.duration, filterConfig)) {
                        continue
                    }
                    
                    videosMap[path] = Video(
                        id = path.hashCode().toLong(),
                        title = title,
                        displayName = displayName,
                        path = path,
                        uri = uri,
                        duration = metadata.duration,
                        durationFormatted = formatDuration(metadata.duration),
                        size = size,
                        sizeFormatted = formatFileSize(size),
                        dateModified = dateModified,
                        dateAdded = dateModified,
                        mimeType = metadata.mimeType,
                        bucketId = folder.absolutePath,
                        bucketDisplayName = folder.name,
                        width = metadata.width,
                        height = metadata.height,
                        fps = 0f,
                        resolution = formatResolution(metadata.width, metadata.height),
                        hasEmbeddedSubtitles = false,
                        subtitleCodec = ""
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Error processing file: ${file.absolutePath}", e)
                    continue
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Filesystem video scan error", e)
        }
    }
    
    /**
     * Extracts video metadata using MediaInfo library
     */
    fun extractVideoMetadata(
        context: Context,
        file: File,
    ): VideoMetadata {
        var duration = 0L
        var mimeType = "video/*"
        var width = 0
        var height = 0
        
        try {
            val uri = Uri.fromFile(file)
            // 注意：本函数是同步 API（由目录扫描器逐文件同步调用），无法在此处
            // 挂起改为 withContext；调用方必须保证不在主线程调用。
            // 后续迭代计划：把扫描管线整体协程化（Dispatchers.IO + 信号量限并发），
            // 再移除这里的 runBlocking。
            val result = runBlocking {
                MediaInfoOps.extractBasicMetadata(context, uri, file.name)
            }
            
            result.onSuccess { metadata ->
                duration = metadata.durationMs
                width = metadata.width
                height = metadata.height
                mimeType = FileTypeUtils.getMimeTypeFromExtension(file.extension.lowercase())
            }.onFailure { e ->
                Log.w(TAG, "Could not extract metadata for ${file.absolutePath}, using fallback", e)
                mimeType = FileTypeUtils.getMimeTypeFromExtension(file.extension.lowercase())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not extract metadata for ${file.absolutePath}, using fallback", e)
            mimeType = FileTypeUtils.getMimeTypeFromExtension(file.extension.lowercase())
        }
        
        return VideoMetadata(duration, mimeType, width, height)
    }
    
    // Formatting utilities
    
    private fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0) return "0s"
        
        val seconds = durationMs / 1000
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        
        return when {
            hours > 0 -> String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, secs)
            minutes > 0 -> String.format(Locale.getDefault(), "%d:%02d", minutes, secs)
            else -> "${secs}s"
        }
    }
    
    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
        return String.format(
            Locale.getDefault(),
            "%.1f %s",
            bytes / 1024.0.pow(digitGroups.toDouble()),
            units[digitGroups]
        )
    }
    
    private fun formatResolution(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "--"
        
        return when {
            width >= 7680 || height >= 4320 -> "4320p"
            width >= 3840 || height >= 2160 -> "2160p"
            width >= 2560 || height >= 1440 -> "1440p"
            width >= 1920 || height >= 1080 -> "1080p"
            width >= 1280 || height >= 720 -> "720p"
            width >= 854 || height >= 480 -> "480p"
            width >= 640 || height >= 360 -> "360p"
            width >= 426 || height >= 240 -> "240p"
            else -> "${height}p"
        }
    }
}

/**
 * File Type Utilities
 * Handles file type detection
 */
object FileTypeUtils {

  // Video file extensions
    val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "m4v", "3gp", "3g2",
        "mpg", "mpeg", "m2v", "ogv", "ts", "mts", "m2ts", "vob", "divx", "xvid",
        "f4v", "rm", "rmvb", "asf"
    )

  /**
     * Checks if a file is a video based on extension
     */
    fun isVideoFile(file: File): Boolean {
        val extension = file.extension.lowercase(Locale.getDefault())
        return VIDEO_EXTENSIONS.contains(extension)
    }

  /**
     * Gets MIME type from file extension
     */
    fun getMimeTypeFromExtension(extension: String): String =
        when (extension.lowercase()) {
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "flv" -> "video/x-flv"
            "wmv" -> "video/x-ms-wmv"
            "m4v" -> "video/x-m4v"
            "3gp" -> "video/3gpp"
            "mpg", "mpeg" -> "video/mpeg"
            else -> "video/*"
        }
}

/**
 * File Filter Utilities
 * Handles file and folder filtering logic
 */
object FileFilterUtils {
    private const val TAG = "FileFilterUtils"

    // Folders to skip during scanning (system/cache folders)
    private val SKIP_FOLDERS = setOf(
        // System & OS Junk
        "android", "data", "obb", "system", "lost.dir", ".android_secure", "android_secure",

        // Hidden & Temp Files
        ".thumbnails", "thumbnails", "thumbs", ".thumbs",
        ".cache", "cache", "temp", "tmp", ".temp", ".tmp",

        // Trash & Recycle Bins
        ".trash", "trash", ".trashbin", ".trashed", "recycle", "recycler",

        // App Clutters
        "log", "logs", "backup", "backups",
        "stickers", "whatsapp stickers", "telegram stickers"
    )

    /**
     * Filter configuration for dynamic folder/file filtering
     */
    data class FilterConfig(
        val includeHiddenFolders: Boolean = false,
        val includeNoMediaFolders: Boolean = false,
        val scanMinDurationSeconds: Int = 0,
        val scanMinSizeBytes: Long = 0L,
    ) {
        companion object {
            val DEFAULT = FilterConfig()
        }
    }

    /**
     * Checks if a folder contains a .nomedia file
     */
    fun hasNoMediaFile(folder: File): Boolean {
        if (!folder.isDirectory || !folder.canRead()) {
            return false
        }

        return try {
            val noMediaFile = File(folder, ".nomedia")
            noMediaFile.exists()
        } catch (e: Exception) {
            Log.w(TAG, "Error checking for .nomedia file in: ${folder.absolutePath}", e)
            false
        }
    }

    /**
     * Checks if a folder should be skipped during scanning
     */
    fun shouldSkipFolder(folder: File, config: FilterConfig = FilterConfig.DEFAULT): Boolean {
        val name = folder.name.lowercase()
        val isHidden = name.startsWith(".")

        // Skip hidden folders unless explicitly included
        if (isHidden && !config.includeHiddenFolders) {
            return true
        }

        // Skip .nomedia folders unless explicitly included
        if (!config.includeNoMediaFolders && hasNoMediaFile(folder)) {
            return true
        }

        // Skip system/cache folders (always skipped regardless of settings)
        if (SKIP_FOLDERS.contains(name)) {
            return true
        }

        return false
    }

    /**
     * Checks if a file should be skipped during file listing
     */
    fun shouldSkipFile(file: File, config: FilterConfig = FilterConfig.DEFAULT): Boolean {
        // Skip hidden files
        if (file.name.startsWith(".")) {
            return true
        }

        // Filter by minimum duration (requires metadata, so only applied when available)
        // Note: This is a basic check; actual duration filtering happens in VideoScanUtils with metadata
        // Filter by minimum size
        if (config.scanMinSizeBytes > 0 && file.length() < config.scanMinSizeBytes) {
            return true
        }

        return false
    }

    /**
     * Checks if a video file should be skipped based on duration
     */
    fun shouldSkipVideoByDuration(durationMs: Long, config: FilterConfig = FilterConfig.DEFAULT): Boolean {
        if (config.scanMinDurationSeconds > 0 && durationMs > 0) {
            return durationMs < config.scanMinDurationSeconds * 1000L
        }
        return false
    }
}

/**
 * Storage Volume Utilities
 * Handles storage volume detection and management
 */
object StorageVolumeUtils {
    private const val TAG = "StorageVolumeUtils"

    /**
     * Gets all mounted storage volumes
     */
    fun getAllStorageVolumes(context: Context): List<StorageVolume> =
        try {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            storageManager.storageVolumes.filter { volume ->
                volume.state == Environment.MEDIA_MOUNTED ||
                    (getVolumePath(volume)?.let { path -> File(path).exists() } == true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting storage volumes", e)
            emptyList()
        }

    /**
     * Gets non-primary (external) storage volumes (SD cards, USB OTG)
     */
    fun getExternalStorageVolumes(context: Context): List<StorageVolume> =
        getAllStorageVolumes(context).filter { !it.isPrimary }

  /**
     * Gets the physical path of a storage volume
     */
    fun getVolumePath(volume: StorageVolume): String? {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val directory = volume.directory
                if (directory != null) {
                    return directory.absolutePath
                }
            }

            val method = volume.javaClass.getMethod("getPath")
            val path = method.invoke(volume) as? String
            if (path != null) {
                return path
            }

            volume.uuid?.let { uuid ->
                val possiblePaths = listOf(
                    "/storage/$uuid",
                    "/mnt/media_rw/$uuid",
                )
                for (possiblePath in possiblePaths) {
                    if (File(possiblePath).exists()) {
                        return possiblePath
                    }
                }
            }

            return null
        } catch (e: Exception) {
            Log.w(TAG, "Could not get volume path", e)
            return null
        }
    }
}
