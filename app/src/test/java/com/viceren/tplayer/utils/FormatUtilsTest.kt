package com.viceren.tplayer.utils

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `FormatUtils` 单测（#43 合并 7 处重复实现的统一入口）。
 *
 * 这里每个"边界"都对应历史某处实现的分歧或 bug：
 * - [zeroAndNegativeAreTreatedAsUnknown]：单位为 0 的历史分歧点
 * - [thresholdAtUnitBoundary]：1023→1024 的进位
 * - [veryLargeValuesDoNotOverflowUnitIndex]：digitGroups 越界（TB 以上）
 * - [longMinValueDoesNotCrash]：Long.MIN_VALUE 的 abs 溢出防御
 * - [portraitResolutionIsClassifiedByLongSide]：竖屏视频被误标横屏规格
 */
class FormatUtilsTest {
  // ---------- formatFileSize ----------

  @Test
  fun bytesUnderKilobyte() {
    assertEquals("0 B", FormatUtils.formatFileSize(0))
    assertEquals("1.0 B", FormatUtils.formatFileSize(1))
    assertEquals("1.0 KB", FormatUtils.formatFileSize(1024))
    assertEquals("1.0 MB", FormatUtils.formatFileSize(1024L * 1024))
    assertEquals("1.0 GB", FormatUtils.formatFileSize(1024L * 1024 * 1024))
  }

  @Test
  fun zeroAndNegativeAreTreatedAsUnknown() {
    assertEquals("未知", FormatUtils.formatFileSize(0, unknownLabel = "未知"))
    assertEquals("未知", FormatUtils.formatFileSize(-1, unknownLabel = "未知"))
    // 默认分支给 "0 B"
    assertEquals("0 B", FormatUtils.formatFileSize(-9999L))
  }

  @Test
  fun thresholdAtUnitBoundary() {
    // 1 MiB 整应进位到 MB 档（1024 KiB = 1.0 MiB），不是停在 1024.0 KB
    assertEquals("1023.0 KB", FormatUtils.formatFileSize(1024L * 1023))
    assertEquals("1.0 MB", FormatUtils.formatFileSize(1024L * 1024))
  }

  @Test
  fun fractionalValues() {
    assertEquals("1.5 KB", FormatUtils.formatFileSize(1536))
    assertEquals("1.4 MB", FormatUtils.formatFileSize((1.4 * 1024 * 1024).toLong()))
  }

  @Test
  fun veryLargeValuesDoNotOverflowUnitIndex() {
    // 超过 TB：digitGroups 会被 clamp 到最后一个单位，绝不能 IndexOutOfBounds
    val onePiB = 1024L * 1024 * 1024 * 1024 * 1024 // 1 PiB
    val result = FormatUtils.formatFileSize(onePiB)
    assert(result.endsWith("TB")) { "应 clamp 在 TB，实际: $result" }
  }

  @Test
  fun longMinValueDoesNotCrash() {
    // Long.MIN_VALUE 的 abs() 会溢出成自身，验证不抛异常
    val result = FormatUtils.formatFileSize(Long.MIN_VALUE)
    assert(result.isNotBlank())
  }

  @Test
  fun localeAffectsDigits() {
    val fa = Locale.forLanguageTag("fa")
    val en = FormatUtils.formatFileSize(1024 * 2, locale = Locale.US)
    val persian = FormatUtils.formatFileSize(1024 * 2, locale = fa)
    println("EN=$en FA=$persian")
    // 波斯语用本地数字，两者字符串不同（这是默认 Locale.US 的理由之一）
    assertEquals("2.0 KB", en)
    assert(en != persian)
  }

  // ---------- formatDuration ----------

  @Test
  fun durationFormats() {
    assertEquals("0:00", FormatUtils.formatDuration(0))
    assertEquals("0:00", FormatUtils.formatDuration(-100))
    assertEquals("0:05", FormatUtils.formatDuration(5_000))
    assertEquals("0:59", FormatUtils.formatDuration(59_000))
    assertEquals("1:00", FormatUtils.formatDuration(60_000))
    assertEquals("1:01", FormatUtils.formatDuration(61_000))
    assertEquals("59:59", FormatUtils.formatDuration(3599_000))
    assertEquals("1:00:00", FormatUtils.formatDuration(3_600_000))
    assertEquals("1:01:01", FormatUtils.formatDuration(3_661_000))
    assertEquals("10:00:00", FormatUtils.formatDuration(36_000_000))
  }

  @Test
  fun durationTruncatesSubSecond() {
    // 只整到秒，不四舍五入（999ms → 0 秒）
    assertEquals("0:00", FormatUtils.formatDuration(999))
    assertEquals("0:01", FormatUtils.formatDuration(1_000))
  }

  // ---------- formatResolution ----------

  @Test
  fun resolutionLabels() {

    // FHD：1920x1080 → 短边 1080、长边 1920 → 1080p
    assertEquals("1080p", FormatUtils.formatResolution(1920, 1080))
    assertEquals("1080p", FormatUtils.formatResolution(1080, 1920))

    // HD：1280x720 → 720p
    assertEquals("720p", FormatUtils.formatResolution(1280, 720))
    assertEquals("720p", FormatUtils.formatResolution(720, 1280))

    // QHD：2560x1440 → 1440p
    assertEquals("1440p", FormatUtils.formatResolution(2560, 1440))
    assertEquals("1440p", FormatUtils.formatResolution(1440, 2560))

    // UHD：3840x2160 → 2160p
    assertEquals("2160p", FormatUtils.formatResolution(3840, 2160))
    assertEquals("2160p", FormatUtils.formatResolution(2160, 3840))

    // 480x854（竖屏小视频）→ 短边 480 → 480p
    assertEquals("480p", FormatUtils.formatResolution(480, 854))
  }

  @Test
  fun lowResolutionBelow720() {
    // 低于 720p 的视频按短边给粗标签（历史行为）
    assertEquals("480p", FormatUtils.formatResolution(640, 480))
    assertEquals("360p", FormatUtils.formatResolution(360, 640, style = FormatUtils.ResolutionStyle.FINE))
    assertEquals("240p", FormatUtils.formatResolution(240, 320, style = FormatUtils.ResolutionStyle.FINE))
  }

  @Test
  fun unknownResolution() {
    assertEquals("--", FormatUtils.formatResolution(0, 0))
    assertEquals("--", FormatUtils.formatResolution(1920, 0))
    assertEquals("N/A", FormatUtils.formatResolution(-1, 1080, unknownLabel = "N/A"))
  }

  @Test
  fun portraitResolutionIsClassifiedByLongSide() {
    // 竖屏视频按**短边 + 长边**组合归档，不会被 width/height 的或条件误导。
    // 2160x3840：短边 2160、长边 3840 → 2160p
    assertEquals("2160p", FormatUtils.formatResolution(2160, 3840))
    // 1440x2560：短边 1440、长边 2560 → 1440p
    // 历史实现的 `width >= 3840 || height >= 2160` 会把它误标成 2160p
    assertEquals("1440p", FormatUtils.formatResolution(1440, 2560))
    // 1080x1920：短边 1080、长边 1920 → 1080p（不是 1440p）
    assertEquals("1080p", FormatUtils.formatResolution(1080, 1920))
  }
}
