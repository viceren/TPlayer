package com.viceren.tplayer.ui.browser.networkstreaming.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SMB/FTP 会话池淘汰策略测试（#34 补充）。
 *
 * 被测对象是**淘汰策略**而非真实会话——SessionHolder 需要 SMBClient/FTPClient，
 * JVM 单测里无法构造。策略已被抽成 [NetworkSessionPool.selectEvictionTarget] /
 * [selectIdleKeys]，且这两个函数就是生产代码实际调用的路径（不是测试专用死代码）。
 *
 * 覆盖重点：
 * - LFU 语义：使用次数最少的优先淘汰
 * - 同次数时 LRU：最近最少用的优先
 * - 完全同温时按 key 决胜 → **确定性**（同输入必同输出）
 * - 上限淘汰只淘汰一个（不是清空）
 * - TTL 边界：恰好等于 TTL 不算空闲（用 > 而非 >=）
 */
class NetworkSessionPoolTest {
  private fun snap(
    key: Long,
    lastUsed: Long,
    useCount: Long,
  ) = NetworkSessionPool.PoolEntrySnapshot(key, lastUsed, useCount)

  // ---------- 空池 ----------

  @Test
  fun `empty pool has nothing to evict`() {
    assertNull(NetworkSessionPool.selectEvictionTarget(emptyList()))
    assertTrue(NetworkSessionPool.selectIdleKeys(emptyList(), nowMs = 100_000).isEmpty())
  }

  // ---------- LFU ----------

  @Test
  fun `least frequently used is evicted first`() {
    val entries =
      listOf(
        snap(1, lastUsed = 100, useCount = 10),
        snap(2, lastUsed = 100, useCount = 2), // 最冷
        snap(3, lastUsed = 100, useCount = 5),
      )

    assertEquals(2L, NetworkSessionPool.selectEvictionTarget(entries))
  }

  @Test
  fun `single entry is the eviction target`() {
    assertEquals(42L, NetworkSessionPool.selectEvictionTarget(listOf(snap(42, 1, 1))))
  }

  // ---------- LFU 平手时退化为 LRU ----------

  @Test
  fun `ties on use count fall back to least recently used`() {
    val entries =
      listOf(
        snap(1, lastUsed = 9_000, useCount = 3),
        snap(2, lastUsed = 1_000, useCount = 3), // 更久未用
        snap(3, lastUsed = 5_000, useCount = 3),
      )

    assertEquals(2L, NetworkSessionPool.selectEvictionTarget(entries))
  }

  @Test
  fun `hot entries are never evicted while a cold one exists`() {
    val entries =
      listOf(
        snap(1, lastUsed = 1, useCount = 1_000), // 极热但极新
        snap(2, lastUsed = 999_999, useCount = 1), // 极冷但极旧
      )

    // use count 优先于 lastUsed：热会话不该被淘汰
    assertEquals(2L, NetworkSessionPool.selectEvictionTarget(entries))
  }

  // ---------- 确定性 ----------

  @Test
  fun `fully tied entries evict deterministically by smallest key`() {
    val entries =
      listOf(
        snap(7, lastUsed = 500, useCount = 3),
        snap(3, lastUsed = 500, useCount = 3),
        snap(5, lastUsed = 500, useCount = 3),
      )

    // 完全同温：必须稳定选最小 key，不能随迭代顺序漂移
    assertEquals(3L, NetworkSessionPool.selectEvictionTarget(entries))
    assertEquals(3L, NetworkSessionPool.selectEvictionTarget(entries.reversed()))
  }

  // ---------- TTL ----------

  @Test
  fun `entries idle beyond ttl are collected`() {
    val now = 1_000_000L
    val entries =
      listOf(
        snap(1, lastUsed = now - NetworkSessionPool.IDLE_TTL_MS - 1, useCount = 1), // 超时
        snap(2, lastUsed = now - 100, useCount = 1), // 活跃
      )

    assertEquals(listOf(1L), NetworkSessionPool.selectIdleKeys(entries, now))
  }

  @Test
  fun `entry exactly at ttl is not considered idle`() {
    val now = 1_000_000L
    val entries = listOf(snap(1, lastUsed = now - NetworkSessionPool.IDLE_TTL_MS, useCount = 1))

    // 边界用 > 而非 >=：恰好等于 TTL 仍算活跃（保守，避免误杀暂停播放的会话）
    assertTrue(NetworkSessionPool.selectIdleKeys(entries, now).isEmpty())
  }

  @Test
  fun `idle keys are returned sorted for deterministic teardown order`() {
    val now = 10 * 60 * 1000L + 5_000
    val entries =
      listOf(
        snap(9, lastUsed = 1, useCount = 1),
        snap(2, lastUsed = 1, useCount = 1),
        snap(4, lastUsed = 1, useCount = 1),
      )

    assertEquals(listOf(2L, 4L, 9L), NetworkSessionPool.selectIdleKeys(entries, now))
  }

  @Test
  fun `custom ttl is honored`() {
    val entries = listOf(snap(1, lastUsed = 0, useCount = 1))

    assertEquals(listOf(1L), NetworkSessionPool.selectIdleKeys(entries, nowMs = 100, idleTtlMs = 50))
    assertTrue(NetworkSessionPool.selectIdleKeys(entries, nowMs = 50, idleTtlMs = 50).isEmpty())
  }
}