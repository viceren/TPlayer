package com.viceren.tplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放状态保存/恢复的纯逻辑单测（#38 从 PlayerActivity 抽出）。
 *
 * 这两个函数原来内联在 Activity 里，边界条件全靠人眼审查：
 * - `calculateSavePosition`：三个分支（偏好关闭 / 距结尾 1 秒 / duration 未知）
 * - `isMarkedWatched`：四个 OR 条件 + 阈值百分比 + duration<=0 的短路
 *
 * 每一条边界都对应一个用户可感知的后果，故逐条固定。
 */
class PlaybackStateFormulasTest {
  // ---------- calculateSavePosition ----------

  @Test
  fun savesCurrentPositionWhenEnabledAndNotFinished() {
    // 100 秒的片，看到 30 秒 → 保存 30
    assertEquals(30, calculateSavePosition(true, pos = 30, duration = 100, oldLastPosition = 0))
  }

  @Test
  fun keepsOldPositionWhenPreferenceDisabled() {
    // 偏好关闭：**保留旧值 57** 而不是写 0（否则重开从头播）
    assertEquals(
      57,
      calculateSavePosition(false, pos = 30, duration = 100, oldLastPosition = 57),
    )
  }

  @Test
  fun keepsZeroWhenPreferenceDisabledAndNoOldState() {
    assertEquals(
      0,
      calculateSavePosition(false, pos = 30, duration = 100, oldLastPosition = 0),
    )
  }

  @Test
  fun returnsZeroWhenWithinOneSecondOfEnd() {
    // 100 秒的片看到 99 秒（距结尾 1 秒内，算看完）→ 保存 0，下次从头播
    assertEquals(0, calculateSavePosition(true, pos = 99, duration = 100, oldLastPosition = 40))
    // 恰好差 2 秒则仍保存
    assertEquals(98, calculateSavePosition(true, pos = 98, duration = 100, oldLastPosition = 40))
  }

  @Test
  fun returnsZeroWhenDurationUnknown() {
    // duration=0（元数据未到，如慢网络流）：`pos < -1` 不成立 → 0。
    // 这是"宁可下次续播一次失败，也不保存一个可能错的进度"的取舍。
    assertEquals(0, calculateSavePosition(true, pos = 30, duration = 0, oldLastPosition = 20))
    assertEquals(0, calculateSavePosition(true, pos = 30, duration = -1, oldLastPosition = 20))
  }

  @Test
  fun handlesExactBoundary() {
    // pos == duration - 1 时返回 0（严格小于才保存）
    assertEquals(0, calculateSavePosition(true, pos = 99, duration = 100, oldLastPosition = 0))
  }

  // ---------- isMarkedWatched ----------

  @Test
  fun notWatchedWhenBelowThreshold() {
    // 100 秒看到 50 秒，阈值 90% → 未看完
    assertFalse(
      isMarkedWatched(
        durationSeconds = 100,
        currentPos = 50,
        lastPosition = 50,
        watchedThresholdPercent = 90,
        alreadyWatched = false,
      ),
    )
  }

  @Test
  fun watchedWhenThresholdReached() {
    assertTrue(
      isMarkedWatched(
        durationSeconds = 100,
        currentPos = 90,
        lastPosition = 90,
        watchedThresholdPercent = 90,
        alreadyWatched = false,
      ),
    )
  }

  @Test
  fun watchedWhenFinishedEvenIfBelowThreshold() {
    // 阈值 95% 但已播放到距结尾不足 1 秒 → 视为看完
    assertTrue(
      isMarkedWatched(
        durationSeconds = 100,
        currentPos = 99,
        lastPosition = 99,
        watchedThresholdPercent = 95,
        alreadyWatched = false,
      ),
    )
  }

  @Test
  fun watchedWhenLastPositionReachedThreshold() {
    // 中途保存的位置已达阈值（退出时保存的是"中途"位置）
    assertTrue(
      isMarkedWatched(
        durationSeconds = 100,
        currentPos = 10,      // 当前又往回拖了
        lastPosition = 95,    // 但保存位置是 95
        watchedThresholdPercent = 90,
        alreadyWatched = false,
      ),
    )
  }

  @Test
  fun watchedIsSticky() {
    // 一旦标记过就永不清除（单调不回退）
    assertTrue(
      isMarkedWatched(
        durationSeconds = 100,
        currentPos = 5,
        lastPosition = 5,
        watchedThresholdPercent = 99,
        alreadyWatched = true,
      ),
    )
  }

  @Test
  fun shortCircuitsWhenDurationUnknown() {
    // duration<=0 时进度类判定全部短路，只取决于 alreadyWatched。
    // **原始实现的 float 版在这里是 `progress = if (duration > 0) ... else 0f`，
    // 同样会短路**——保持行为一致。
    assertFalse(
      isMarkedWatched(
        durationSeconds = 0,
        currentPos = 0,
        lastPosition = 0,
        watchedThresholdPercent = 90,
        alreadyWatched = false,
      ),
    )
    assertTrue(
      isMarkedWatched(
        durationSeconds = 0,
        currentPos = 0,
        lastPosition = 0,
        watchedThresholdPercent = 90,
        alreadyWatched = true,
      ),
    )
  }

  @Test
  fun zeroThresholdMarksEverythingWatched() {
    // 极端：阈值 0% 时任何已加载的视频都算看过（用户自找的）
    assertTrue(
      isMarkedWatched(
        durationSeconds = 100,
        currentPos = 0,
        lastPosition = 0,
        watchedThresholdPercent = 0,
        alreadyWatched = false,
      ),
    )
  }

  @Test
  fun intAndFloatAgreement() {
    // Int 版本与原始 Float 版本在整数边界上必须一致（回归保护）
    val d = 100
    val pos = 90
    val intResult = isMarkedWatched(d, pos, pos, 90, false)
    val floatProgress = if (d > 0) pos.toFloat() / d else 0f
    val floatResult = floatProgress >= (90 / 100f)
    assertEquals(floatResult, intResult)
  }
}