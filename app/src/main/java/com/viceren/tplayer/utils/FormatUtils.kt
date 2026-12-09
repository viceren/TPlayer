package com.viceren.tplayer.utils

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

/**
 * 展示层格式化工具（#43：合并 7 处几乎相同的重复实现）。
 *
 * 项目里 `formatFileSize` / `formatDuration` 各有 7 份私有实现，散落在
 * `UpdateFeature`、`VideoScanUtils`、`MediaFileRepository`、`NetworkVideoCard`、
 * `FolderCard`、`RecentlyPlayedViewModel`、`PlayerViewModel` 等处。它们的差异
 * 全是**无意引入的行为分歧**，而非有意设计：
 *
 * - 单位为 0 时：有的返回 `"0 B"`，有的返回 unknown 标签，有的返回空串
 * - locale：有的显式 `Locale.getDefault()`，有的不传（用默认 locale）
 * - 取幂：`Math.pow` / `1024.0.pow` / `log10` 三种写法
 *
 * 这里提供单一实现，并把分歧点显式参数化（[unknownLabel]），
 * 让"这里为什么和别处不一样"变成一处可读的签名。
 */
object FormatUtils {

  private val SIZE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB")

  /**
   * 人类可读的文件大小（如 `1.4 MB`）。
   *
   * @param bytes 字节数；<= 0 视为未知，返回 [unknownLabel]（默认 `"0 B"`）。
   *   历史上各处对"未知"的处理不同，调用方应显式决定。
   * @param locale 展示 locale，默认 [Locale.US]。**刻意不用 getDefault()**：
   *   这是展示串，跟随 UI 语言是可接受的，但调用方若把它写进文件名/存储键
   *   必须改用 Locale.US——见计划文档 `DefaultLocale` 一节的判断准则。
   */
  fun formatFileSize(
    bytes: Long,
    unknownLabel: String = "0 B",
    locale: Locale = Locale.US,
  ): String {
    if (bytes <= 0) return unknownLabel

    // 1024 为底的对数取整即为单位下标。注意 abs()：bytes <= 0 已被上面拦掉，
    // 但 Long.MIN_VALUE 取反会溢出，故保留防御。
    val value = abs(bytes.toDouble())
    val digitGroups = minOf(
      (log10(value) / log10(1024.0)).toInt(),
      SIZE_UNITS.lastIndex,
    )
    val scaled = value / 1024.0.pow(digitGroups.toDouble())
    return String.format(locale, "%.1f %s", scaled, SIZE_UNITS[digitGroups])
  }

  /**
   * 时长格式化为 `H:MM:SS` / `M:SS` / `0:SS`（无小时部分时不补 `0:`）。
   *
   * @param durationMs 毫秒；负数按 0 处理。
   * @param locale 展示 locale。
   */
  fun formatDuration(
    durationMs: Long,
    locale: Locale = Locale.US,
  ): String {
    if (durationMs <= 0) return "0:00"

    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return if (hours > 0) {
      String.format(locale, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
      String.format(locale, "%d:%02d", minutes, seconds)
    }
  }

  /**
   * 分辨率档位粒度。
   *
   * 历史实现有两派：粗粒度（1080p/720p/480p/SD，媒体库列表用）与
   * 细粒度（240p…4320p，扫描详情用）。合并时不能悄悄改变任何一方的展示，
   * 故显式分档。
   */
  enum class ResolutionStyle {
    /** 粗粒度：4320p / 2160p / 1440p / 1080p / 720p / 480p / "360p" */
    COARSE,

    /** 细粒度：在 [COARSE] 基础上补 240p / 360p，兜底用 "${height}p" */
    FINE,
  }

  /**
   * 分辨率标签（如 `1080p`）。width/height <= 0 返回 [unknownLabel]。
   *
   * **档位名 = 短边（垂直）像素数**：1080p = 1920x1080（短边 1080），
   * 720p = 1280x720（短边 720），480p = 640x480（短边 480）。竖屏
   * 1080x1920 同样叫 1080p——所以判定必须用 **shortSide**，与朝向无关。
   *
   * 原实现的 `width >= 3840 || height >= 2160` 用**长边或条件**判断，
   * 会把 1440x2560（短边 1440、实际是 1440p 内容）误标成 2160p。
   *
   * @param style 档位粒度，默认 [ResolutionStyle.COARSE]。
   */
  fun formatResolution(
    width: Int,
    height: Int,
    unknownLabel: String = "--",
    style: ResolutionStyle = ResolutionStyle.COARSE,
  ): String {
    if (width <= 0 || height <= 0) return unknownLabel

    val shortSide = minOf(width, height)
    val longSide = maxOf(width, height)

    return when (style) {
      ResolutionStyle.FINE ->
        when {
          shortSide >= 4320 -> "4320p"
          shortSide >= 2160 -> "2160p"
          shortSide >= 1440 -> "1440p"
          shortSide >= 1080 -> "1080p"
          shortSide >= 720 -> "720p"
          shortSide >= 480 -> "480p"
          shortSide >= 360 -> "360p"
          shortSide >= 240 -> "240p"
          // 144p 是真实存在的低清档（176x144 / 256x144），补在 240p 之下
          shortSide >= 144 -> "144p"
          // 极小分辨率：短边不足 144 时用长边兜
          longSide >= 144 -> "144p"
          else -> "${shortSide}p"
        }

      ResolutionStyle.COARSE ->
        when {
          shortSide >= 4320 -> "4320p"
          shortSide >= 2160 -> "2160p"
          shortSide >= 1440 -> "1440p"
          shortSide >= 1080 -> "1080p"
          shortSide >= 720 -> "720p"
          shortSide >= 480 -> "480p"
          longSide >= 360 -> "360p"
          else -> "${shortSide}p"
        }
    }
  }

  /**
   * 时长的秒级展示（如 `45s` / `3:05` / `1:02:03`）。
   *
   * 与 [formatDuration] 的差别：**不足 1 分钟时带 `s` 后缀**，且总时长为 0
   * 时返回 [zeroLabel]（默认 `"0s"`）。这是扫描结果/文件详情的既有展示，
   * 与播放器 UI 的 `0:00` 不同，合并时不能改。
   */
  fun formatDurationSeconds(
    durationMs: Long,
    zeroLabel: String = "0s",
    locale: Locale = Locale.US,
  ): String {
    if (durationMs <= 0) return zeroLabel

    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return when {
      hours > 0 -> String.format(locale, "%d:%02d:%02d", hours, minutes, seconds)
      minutes > 0 -> String.format(locale, "%d:%02d", minutes, seconds)
      else -> "${seconds}s"
    }
  }
}