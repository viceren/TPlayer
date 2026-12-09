package com.viceren.tplayer.ui.browser.cards

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 日期格式化器回归测试（迭代 34/36/37 的 `ConstantLocale`/`NonObservableLocale` 修复）。
 *
 * JVM 单测只能验证"给定 locale 下格式化器的行为"；Compose 重组那部分靠设备回归。
 * 但每个断言都对应一个真实缺陷：
 *
 * 1. [formatterIsLocaleSensitive] 月份名随 locale 变化——这是必须每次都重新
 *    求值 locale 的原因。固定化的 formatter 会让用户切换语言后仍看旧语言。
 * 2. [formatterIsStableWithinSameLocale] 同一实例重复/不同时间戳的稳定性，
 *    对应"复用 formatter 实例"这个优化本身是安全的。
 * 3. [usFallbackIsAscii] fallback 必须是 ASCII——波斯/阿拉伯 locale 会用
 *    本地数字（۱۲۳ / ١٢٣），不能作为 fallback。
 */
class VideoCardDateFormatTest {
  // 与 VideoCard.rememberDateFormatter 的 key 逻辑一致：取列表首个 locale。
  private fun localeOf(locales: List<Locale>): Locale =
    locales.takeIf { it.isNotEmpty() }?.get(0) ?: Locale.US

  private fun formatWith(fmt: SimpleDateFormat): String = fmt.format(Date(1_000_000L))

  @Test
  fun formatterIsLocaleSensitive() {
    val en = SimpleDateFormat("MMM dd, yyyy", Locale.ENGLISH)
    val zh = SimpleDateFormat("MMM dd, yyyy", Locale.SIMPLIFIED_CHINESE)

    println("EN: ${formatWith(en)}")
    println("ZH: ${formatWith(zh)}")

    // 英文 "Jan 15, 2025" vs 中文 "1月 15, 2025"——月份名形式完全不同
    assertNotEquals("不同 locale 必须产出不同月份名", formatWith(en), formatWith(zh))
  }

  @Test
  fun formatterIsStableWithinSameLocale() {
    val fmt = SimpleDateFormat("MMM dd, yyyy", Locale.ENGLISH)
    // 注意：该模式只到"日"粒度，1 秒内的时间戳会格式化成同一字符串。
    // 这里用不同**日期**来验证"不同输入 → 不同输出"。
    val sameA = fmt.format(Date(1_000_000L))
    val sameB = fmt.format(Date(1_000_000L))
    val otherDay = fmt.format(Date(86_400_000L * 3))

    assertEquals("同一实例重复格式化必须一致", sameA, sameB)
    assertNotEquals("不同日期必须产出不同字符串", sameA, otherDay)
  }

  @Test
  fun usFallbackIsAscii() {
    for (name in listOf("en", "zh", "ja", "de", "fr", "fa", "ar", "hi", "th", "ru")) {
      println("$name: ${formatWith(SimpleDateFormat("MMM dd, yyyy", Locale.forLanguageTag(name)))}")
    }

    // fallback 路径必须是 ASCII：波斯/阿拉伯 locale 会用本地数字（۱۲۳ / ١٢٣）
    val fallback = localeOf(emptyList())
    val fallbackFormatted = formatWith(SimpleDateFormat("MMM dd, yyyy", fallback))
    println("fallback($fallback): $fallbackFormatted")
    assertTrue(
      "fallback locale 必须是 ASCII：$fallback 产出 '$fallbackFormatted'",
      fallbackFormatted.all { it.code < 128 },
    )
  }

  @Test
  fun localeSelectorHandlesEmptyAndNonEmpty() {
    assertEquals(Locale.US, localeOf(emptyList()))

    val fa = Locale.forLanguageTag("fa")
    assertEquals(fa, localeOf(listOf(fa)))

    val first = localeOf(listOf(fa, Locale.ENGLISH))
    assertEquals("多 locale 时取第一个（与 LocalConfiguration.locales[0] 一致）", fa, first)
  }
}