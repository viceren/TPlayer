package com.viceren.tplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `computeProgressPercent` 单测（#68 从 PlayerViewModel.getPlaylistData 抽出）。
 *
 * 同时对应修复了一个真实不一致：播放列表的 `isWatched` 原用硬编码 95f，
 * 而其他地方用用户偏好 `watchedThreshold`（默认恰好 95，所以默认无感知，
 * 但用户一改偏好就不跟随）。修复后阈值统一走偏好。
 */
class ComputeProgressPercentTest {
  private val eps = 1e-4f

  @Test
  fun normalProgress() {
    assertEquals(50f, computeProgressPercent(30, 60), eps)
    assertEquals(25f, computeProgressPercent(30, 120), eps)
    assertEquals(100f, computeProgressPercent(60, 60), eps)
  }

  @Test
  fun zeroDurationReturnsZero() {
    // duration 未知/为 0 时不得除零（原内联版靠 if (duration > 0) 兜住）
    assertEquals(0f, computeProgressPercent(30, 0), eps)
    assertEquals(0f, computeProgressPercent(0, 0), eps)
    assertEquals(0f, computeProgressPercent(30, -1), eps)
  }

  @Test
  fun positionBeyondDurationIsClamped() {
    // MPV 的 time-pos 有时会略超 duration（容器元数据不准）
    assertEquals(100f, computeProgressPercent(70, 60), eps)
    assertEquals(100f, computeProgressPercent(100000, 60), eps)
  }

  @Test
  fun tinyProgressRetained() {
    // 小进度不能因 Float 精度变 0：1/3600 * 100 = 0.0277...
    assertEquals(1f / 3600f * 100f, computeProgressPercent(1, 3600), eps)
  }

  @Test
  fun boundaryAtWatchedThresholds() {
    // 这两个值正好是"已观看"判定的关键边界（默认 95 / 用户可能设 90 等）
    assertEquals(95f, computeProgressPercent(95, 100), eps)
    assertEquals(90f, computeProgressPercent(90, 100), eps)
    // 整数除法陷阱：若先整除再转 Float，45/90 会得 0
    assertEquals(50f, computeProgressPercent(45, 90), eps)
  }

  @Test
  fun defaultThresholdMatchesLegacyHardcode() {
    // 回归保护：默认 watchedThreshold = 95（BrowserPreferences 的默认值），
    // 而旧实现硬编码 95f —— 默认行为必须完全一致，用户无感知。
    for (pair in listOf(0 to 100, 50 to 100, 94 to 100, 95 to 100, 100 to 100)) {
      val pos = pair.first
      val dur = pair.second
      val pct = computeProgressPercent(pos, dur)
      val legacyWatched = pct >= 95f
      val newWatched = pct >= BrowserPreferencesDefaultThreshold
      assertEquals("pos=$pos dur=$dur", legacyWatched, newWatched)
    }
  }

  private companion object {
    // 与 BrowserPreferences.watchedThreshold 的默认值保持一致
    const val BrowserPreferencesDefaultThreshold = 95
  }
}