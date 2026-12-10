package com.viceren.tplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `computeVideoOutAspect` 单测（#38 从 MPVView.getVideoOutAspect 抽出的核心计算）。
 *
 * 宽高比矫正是播放器显示的关键路径：**手机竖拍视频带 rotation=90 元数据**，
 * 不纠正会横向拉伸。此前这段逻辑内联在 MPVView 里，完全没有测试。
 */
class ComputeVideoOutAspectTest {
  private val eps = 1e-9

  // ---------- rawAspect 有效：直接用 ----------

  @Test
  fun usesRawAspectWhenValid() {
    assertEquals(
      1.7777,
      computeVideoOutAspect(rawAspect = 1.7777, width = 1920, height = 1080, rotate = 0)!!,
      eps,
    )
    // rawAspect 有效时 width/height 完全不参与（即使给 0 也不影响）
    assertEquals(
      2.35,
      computeVideoOutAspect(rawAspect = 2.35, width = 0, height = 0, rotate = 0)!!,
      eps,
    )
  }

  // ---------- rawAspect 无效：回退 width/height ----------

  @Test
  fun fallsBackToWidthHeightWhenRawAspectNull() {
    assertEquals(
      16.0 / 9.0,
      computeVideoOutAspect(rawAspect = null, width = 1920, height = 1080, rotate = 0)!!,
      eps,
    )
  }

  @Test
  fun fallsBackWhenRawAspectBelowThreshold() {
    // 0.0005 < 0.001 阈值 → 视为无效，回退计算
    assertEquals(
      16.0 / 9.0,
      computeVideoOutAspect(rawAspect = 0.0005, width = 1920, height = 1080, rotate = 0)!!,
      eps,
    )
    // 恰好 0.001 不满足 "< 0.001" → **不**回退，但随后被
    // `aspect <= 0.001` 拦下返回 null。该边界由
    // rawAspectExactlyAtThresholdBoundary 单独断言，不在此重复。
  }

  @Test
  fun returnsNullWhenBothSourcesUnavailable() {
    // rawAspect 无效 + width/height 为 0 → 无解
    assertNull(computeVideoOutAspect(rawAspect = null, width = 0, height = 0, rotate = 0))
    assertNull(computeVideoOutAspect(rawAspect = null, width = 1920, height = 0, rotate = 0))
    assertNull(computeVideoOutAspect(rawAspect = null, width = 0, height = 1080, rotate = 0))
    // 负值同理（防御性）
    assertNull(computeVideoOutAspect(rawAspect = null, width = -1920, height = -1080, rotate = 0))
  }

  // ---------- 旋转纠正（核心价值） ----------

  @Test
  fun rotation90And270InvertAspect() {
    // 竖拍视频典型：rotation=90，宽高比 16:9 → 纠正后 9:16
    val base = computeVideoOutAspect(rawAspect = null, width = 1920, height = 1080, rotate = 0)!!
    val rotated90 = computeVideoOutAspect(rawAspect = null, width = 1920, height = 1080, rotate = 90)!!
    val rotated270 = computeVideoOutAspect(rawAspect = null, width = 1920, height = 1080, rotate = 270)!!

    assertEquals(1.0 / base, rotated90, eps)
    assertEquals(1.0 / base, rotated270, eps)
  }

  @Test
  fun rotationWithRawAspectAlsoInverted() {
    // 有 rawAspect 时同样纠正（rotate 检查在最后统一做）
    assertEquals(
      1.0 / 1.7777,
      computeVideoOutAspect(rawAspect = 1.7777, width = 1920, height = 1080, rotate = 90)!!,
      eps,
    )
  }

  @Test
  fun rotation0And180DoNotInvert() {
    // 0 与 180 是水平翻转，宽高比不变
    val base = computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 0)!!
    assertEquals(base, computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 180)!!, eps)
  }

  @Test
  fun fullTurnsAreIgnored() {
    // 360 度 = 一整圈 = 未旋转
    val base = computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 0)!!
    assertEquals(base, computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 360)!!, eps)
    // 450 = 360 + 90 → 应视为旋转 90
    assertEquals(1.0 / base, computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 450)!!, eps)
  }

  @Test
  fun negativeRotationBehavior() {
    // **固定现有行为（潜在缺陷，不擅自改）**：Kotlin 的 % 保留符号，
    // -90 % 180 == -90 != 90，故负旋转不被识别为旋转。
    // 若未来 MPV 可能上报负 rotation，这里会静默漏纠正——记录在案。
    val base = computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 0)!!
    val neg = computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = -90)!!
    assertEquals("当前实现下 -90 不被识别为旋转", base, neg, eps)
  }

  // ---------- 极端值 ----------

  @Test
  fun tinyAspectAfterInversionStillReturned() {
    // 反转后仍 > 0.001 就返回（0.001 检查在反转**之前**）
    // 1/1.7777 = 0.5625246...（用表达式而非手写的 0.5625——我第一版
    // 手写 0.5625 与真实值差 2.5e-5，超出 eps 而失败）
    val r = computeVideoOutAspect(rawAspect = 1.7777, width = 0, height = 0, rotate = 90)!!
    assertEquals(1.0 / 1.7777, r, eps)
    assertTrue("反转结果应 > 0.001", r > 0.001)
  }

  @Test
  fun neverThrowsForExtremeInputs() {
    val inputs = listOf(
      Triple(null, 0, 0), Triple(0.0, 100, 100), Triple(-1.0, 100, 100),
      Triple(Double.MAX_VALUE, 100, 100), Triple(Double.MIN_VALUE, 100, 100),
      Triple(1.0, Int.MAX_VALUE, Int.MIN_VALUE), Triple(Double.NaN, 100, 100),
    )
    for ((a, w, h) in inputs) {
      computeVideoOutAspect(a, w, h, 0)   // 不应抛
      computeVideoOutAspect(a, w, h, 90)
    }
  }

  @Test
  fun rawAspectExactlyAtThresholdBoundary() {
    // 0.001 是"不小于"边界：rawAspect = 0.001 时**不**回退，
    // 且 0.001 <= 0.001 成立 → 最终返回 null（两个阈值判定的交点）
    assertNull(computeVideoOutAspect(rawAspect = 0.001, width = 1920, height = 1080, rotate = 0))
  }
}