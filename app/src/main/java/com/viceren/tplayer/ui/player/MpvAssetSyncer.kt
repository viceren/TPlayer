package com.viceren.tplayer.ui.player

import android.content.ContentResolver
import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.github.k1rakishou.fsaf.FileManager
import com.viceren.tplayer.preferences.AdvancedPreferences
import com.viceren.tplayer.preferences.SubtitlesPreferences
import java.io.File

/**
 * MPV 用户资源目录同步器（#38a：从 PlayerActivity 迁出）。
 *
 * 职责：把用户在 SAF 目录（或字幕设置里配置的字体目录）放置的
 * mpv.conf / input.conf / 脚本 / 着色器 / 字体同步到 App 内部存储，
 * 并在无用户目录时用偏好里缓存的配置兜底。
 *
 * 设计要点：
 * - 只依赖 [ContentResolver]、内部 `filesDir` 与两个偏好对象，不触碰 Activity
 * - 字体同步是"存在即跳过"的增量模型：字体动辄数 MB，重复同步会拖慢冷启动
 * - 任何单文件失败都不中断整体同步（runCatching 逐项隔离）
 *
 * @param contentResolver 读 SAF 文件用
 * @param filesDir App 内部存储根目录（MPV 的 config-dir）
 * @param advancedPreferences 提供 mpv.conf/input.conf 的兜底内容
 * @param subtitlesPreferences 提供独立字体目录配置（fontsFolder）
 * @param fileManager FSAF，用于跨目录复制字体
 */
internal class MpvAssetSyncer(
  private val contentResolver: ContentResolver,
  private val filesDir: File,
  private val advancedPreferences: AdvancedPreferences,
  private val subtitlesPreferences: SubtitlesPreferences,
  private val fileManager: FileManager,
) {
  /** 与 PlayerActivity 共用日志 TAG，便于日志过滤 */
  private val tag = "mpvex"

  /**
   * 从用户 MPV 目录同步 mpv.conf / input.conf。
   * 目录里没有的配置回退到偏好中缓存的内容。
   */
  fun syncConfigFiles(tree: DocumentFile) {
    for (configName in listOf("mpv.conf", "input.conf")) {
      runCatching {
        val configFile = findFileCaseInsensitive(tree, configName)
        if (configFile != null && configFile.exists() && configFile.canRead()) {
          contentResolver.openInputStream(configFile.uri)?.use { input ->
            val content = input.bufferedReader().readText()
            File(filesDir, configName).writeText(content)
            // Cache in preferences for the config editor
            when (configName) {
              "mpv.conf" -> advancedPreferences.mpvConf.set(content)
              "input.conf" -> advancedPreferences.inputConf.set(content)
            }
            Log.d(tag, "Synced config: $configName (${content.length} chars)")
          }
        } else {
          // Config not in directory, fall back to preferences
          val prefContent = when (configName) {
            "mpv.conf" -> advancedPreferences.mpvConf.get()
            "input.conf" -> advancedPreferences.inputConf.get()
            else -> ""
          }
          File(filesDir, configName).apply {
            if (!exists()) createNewFile()
            if (prefContent.isNotBlank()) writeText(prefContent)
          }
          Log.d(tag, "Config not found in directory, used preferences: $configName")
        }
      }.onFailure { e ->
        Log.e(tag, "Error syncing config: $configName", e)
      }
    }
  }

  /**
   * 同步字体（.ttf/.otf/.ttc/.woff/.woff2）。
   *
   * 两个来源：
   * 1. 用户 MPV 目录下的 `fonts/` 子目录（大小写不敏感），无该子目录时扫目录根
   * 2. 字幕设置中单独配置的字体目录（fontsFolder）
   *
   * 已存在的目标文件直接跳过——字体体积大，这是冷启动的关键路径。
   */
  fun syncFonts(tree: DocumentFile) {
    val internalFontsDir = File(filesDir, "fonts")
    internalFontsDir.mkdirs()

    val fontsSubdir = findSubdirCaseInsensitive(tree, "fonts")
    val sourceDir = fontsSubdir ?: tree
    val fontExtensions = setOf("ttf", "otf", "ttc", "woff", "woff2")
    var count = 0

    sourceDir.listFiles().forEach { file ->
      if (!file.isFile) return@forEach
      val name = file.name ?: return@forEach
      val ext = name.substringAfterLast('.', "").lowercase()
      if (ext !in fontExtensions) return@forEach

      val target = File(internalFontsDir, name)
      // Skip if font already exists (fonts can be large)
      if (target.exists()) return@forEach

      runCatching {
        contentResolver.openInputStream(file.uri)?.use { input ->
          target.outputStream().use { output ->
            input.copyTo(output)
          }
          count++
          Log.d(tag, "Synced font: $name")
        }
      }.onFailure { e ->
        Log.e(tag, "Error syncing font: $name", e)
      }
    }

    // Also sync from subtitle preferences font folder if set
    runCatching {
      val fontsFolderUri = subtitlesPreferences.fontsFolder.get()
      if (fontsFolderUri.isNotBlank()) {
        val destDir = fileManager.fromPath("${filesDir.path}/fonts")
        if (!fileManager.exists(destDir)) {
          fileManager.createDir(fileManager.fromPath(filesDir.path), "fonts")
        }
        val fontsDir = fileManager.fromUri(fontsFolderUri.toUri())
        if (fontsDir != null && fileManager.exists(fontsDir)) {
          fileManager.copyDirectoryWithContent(fontsDir, destDir, false)
        }
      }
    }.onFailure { e ->
      Log.e(tag, "Error syncing subtitle fonts: ${e.message}")
    }

    Log.d(tag, "Fonts sync: $count file(s) from MPV directory")
  }

  /**
   * 无用户 MPV 目录时的兜底：用偏好里缓存的配置创建 mpv.conf/input.conf，
   * 并确保 fonts 目录存在（MPV 启动时不管有没有字体都要有这个目录）。
   */
  fun copyConfigFromPreferences() {
    runCatching {
      File(filesDir, "mpv.conf").apply {
        if (!exists()) createNewFile()
        val content = advancedPreferences.mpvConf.get()
        if (content.isNotBlank()) writeText(content)
      }
      File(filesDir, "input.conf").apply {
        if (!exists()) createNewFile()
        val content = advancedPreferences.inputConf.get()
        if (content.isNotBlank()) writeText(content)
      }
      // Ensure fonts directory exists even without user dir
      File(filesDir, "fonts").mkdirs()
    }.onFailure { e ->
      Log.e(tag, "Error creating fallback config files", e)
    }
  }

  /** 大小写不敏感地在 DocumentFile 下找子目录。 */
  fun findSubdirCaseInsensitive(parent: DocumentFile, name: String): DocumentFile? =
    parent.listFiles().firstOrNull {
      it.isDirectory && it.name?.equals(name, ignoreCase = true) == true
    }

  /** 大小写不敏感地在 DocumentFile 下找文件。 */
  fun findFileCaseInsensitive(parent: DocumentFile, name: String): DocumentFile? =
    parent.listFiles().firstOrNull {
      it.isFile && it.name?.equals(name, ignoreCase = true) == true
    }

  companion object {
    /**
     * 便捷工厂：从 Activity 语境构造（#38a）。
     *
     * 调用方（PlayerActivity）只授权这一次访问自己的 contentResolver /
     * filesDir，同步逻辑本身不持有 Activity 引用，避免生命周期泄漏。
     */
    fun from(
      context: Context,
      advancedPreferences: AdvancedPreferences,
      subtitlesPreferences: SubtitlesPreferences,
      fileManager: FileManager,
    ): MpvAssetSyncer =
      MpvAssetSyncer(
        contentResolver = context.contentResolver,
        filesDir = context.filesDir,
        advancedPreferences = advancedPreferences,
        subtitlesPreferences = subtitlesPreferences,
        fileManager = fileManager,
      )
  }
}
