package com.viceren.tplayer.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 字幕进度/ETA/批量合并的纯逻辑测试。
 *
 * 这些计算此前直接写在 Service 协程里，只能连真机验证；「ETA 虚胖一倍」
 * 与「进度尺回跳」两次返工都源于此。
 */
class AiSubtitleProgressTest {

  @Test
  fun `总体进度不开翻译时等于原文进度`() {
    assertEquals(0.42f, AiSubtitleProgress.overallProgress(0.42f, 0f, translate = false), 1e-6f)
  }

  @Test
  fun `总体进度开启翻译时原文译文各半`() {
    // 0.5*0.5 + 0.5*0 = 0.25：翻译未启动时不给进度条虚高
    assertEquals(0.25f, AiSubtitleProgress.overallProgress(0.5f, 0f, translate = true), 1e-6f)
    // 0.5*0.5 + 0.5*0.5 = 0.5：两边齐平时正好过半
    assertEquals(0.5f, AiSubtitleProgress.overallProgress(0.5f, 0.5f, translate = true), 1e-6f)
  }

  @Test
  fun `ETA 以原文进度为基准`() {
    // 原文 10% 跑了 60 秒 ⇒ 共需 600 秒 ⇒ 剩 540 秒
    assertEquals(540_000L, AiSubtitleProgress.estimatedRemainingMs(60_000L, 0.1f))
  }

  @Test
  fun `ETA 进度过小不显示`() {
    assertNull(AiSubtitleProgress.estimatedRemainingMs(1_000L, 0.01f))
    assertNull(AiSubtitleProgress.estimatedRemainingMs(1_000L, 0f))
  }

  @Test
  fun `ETA 不为负`() {
    assertTrue(AiSubtitleProgress.estimatedRemainingMs(10_000L, 1f)!! >= 0L)
  }

  @Test
  fun `批次合并不足上限时排空队列`() {
    // 第一批 1 条 + 后续 3 批 = 6 条，仍未到 16，应全部合并后停止
    val batches = ArrayDeque(listOf(listOf("a", "b"), listOf("c"), listOf("d", "e")))
    val merged = AiSubtitleProgress.mergePending(listOf("x")) { batches.removeFirstOrNull() ?: emptyList() }
    assertEquals(listOf("x", "a", "b", "c", "d", "e"), merged)
  }

  @Test
  fun `批次合并按整批合并不做半批截断`() {
    // 与原实现一致：只合并“整批”，单批越过上限时整体并入，不从中间截断
    // （截断会丢时间轴，比多发几条更糟）
    val batches = ArrayDeque(listOf(List(10) { "a$it" }, List(10) { "b$it" }))
    val merged = AiSubtitleProgress.mergePending(List(10) { "x$it" }) { batches.removeFirstOrNull() ?: emptyList() }
    assertEquals(20, merged.size)
    assertEquals("x0", merged.first())
    assertEquals("a9", merged.last())
  }

  @Test
  fun `批次合并队列排空即停`() {
    val merged = AiSubtitleProgress.mergePending(listOf(1, 2, 3)) { emptyList<Int>() }
    assertEquals(listOf(1, 2, 3), merged)
  }

  @Test
  fun `批次合并首批即达上限不再拉取`() {
    var pulls = 0
    val merged = AiSubtitleProgress.mergePending(List(16) { it }) { pulls++; emptyList<Int>() }
    assertEquals(16, merged.size)
    assertEquals(0, pulls)
  }

  @Test
  fun `无语音预警需要同时满足块数与连续零产出`() {
    assertFalse(AiSubtitleProgress.shouldWarnNoSpeech(chunkStreak = 14, chunksSeen = 100))
    assertFalse(AiSubtitleProgress.shouldWarnNoSpeech(chunkStreak = 20, chunksSeen = 10))
    assertTrue(AiSubtitleProgress.shouldWarnNoSpeech(chunkStreak = 15, chunksSeen = 20))
  }
}