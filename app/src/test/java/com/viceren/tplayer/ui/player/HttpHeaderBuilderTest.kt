package com.viceren.tplayer.ui.player

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HTTP 头构造器测试（#38a 抽取 + #32 测试补充）。
 *
 * 重点是**转义与分隔符**语义：MPV 以逗号分条 header，值内逗号必须转成 `\,`，
 * 否则会被误判为多条 header（真实播放失败原因之一）。
 *
 * `Uri.parse` / `HttpUtils.extractRefererDomain` 是 Android 依赖，
 * 因此涉及 referer 的用例用 `Uri.EMPTY`/自定义假 Uri 无法覆盖——这里只测
 * 纯字符串逻辑（数组解析 + 转义 + 拼接）；referer 提取由 androidTest 覆盖。
 */
class HttpHeaderBuilderTest {
  @Test
  fun `empty headers array yields nothing`() {
    val (ua, headers) = HttpHeaderBuilder.parseHeadersArray(null)
    assertNull(ua)
    assertTrue(headers.isEmpty())

    val (ua2, headers2) = HttpHeaderBuilder.parseHeadersArray(emptyArray())
    assertNull(ua2)
    assertTrue(headers2.isEmpty())
  }

  @Test
  fun `user-agent header is split out`() {
    val (ua, rest) =
      HttpHeaderBuilder.parseHeadersArray(
        arrayOf("User-Agent", "MyAgent/1.0"),
      )
    assertEquals("MyAgent/1.0", ua)
    assertTrue("UA 不应混进 header-fields", rest.isEmpty())
  }

  @Test
  fun `user-agent match is case insensitive`() {
    val (ua, _) =
      HttpHeaderBuilder.parseHeadersArray(
        arrayOf("user-agent", "agent-x"),
      )
    assertEquals("agent-x", ua)
  }

  @Test
  fun `remaining pairs are parsed as key value`() {
    val (ua, rest) =
      HttpHeaderBuilder.parseHeadersArray(
        arrayOf(
          "User-Agent", "UA/1",
          "Cookie", "session=abc",
          "X-Custom", "value",
        ),
      )
    assertEquals("UA/1", ua)
    assertEquals(mapOf("Cookie" to "session=abc", "X-Custom" to "value"), rest)
  }

  @Test
  fun `odd trailing element is dropped not crashed`() {
    // 契约：数组前两位固定是 UA 槽位（[0]=标志、[1]=值），其余按 key/value 成对解析。
    // 因此这里前两位被消费，剩下 "orphan" 不成对 → 丢弃且不崩。
    // 注：若调用方不放 UA，它的前两个元素会被静默跳过——这是与上游 mpv-android
    // 一致的历史行为，本次抽取（#38a）保持原样，未擅自改变语义。
    val (_, rest) =
      HttpHeaderBuilder.parseHeadersArray(
        arrayOf("k1", "v1", "orphan"),
      )
    assertTrue("不成对的尾部元素应被安全丢弃", rest.isEmpty())
  }

  @Test
  fun `non-ua-first array still consumes first two slots`() {
    // 与上一条例相互为印证：即使 headers[0] 不是 UA，前两位仍按 UA 槽位处理
    val (ua, rest) =
      HttpHeaderBuilder.parseHeadersArray(
        arrayOf("Cookie", "a=1", "X-Test", "1"),
      )
    assertNull("未声明 UA 时 userAgent 为 null", ua)
    assertEquals(mapOf("X-Test" to "1"), rest)
  }

  @Test
  fun `header field value comma is escaped`() {
    val formatted = HttpHeaderBuilder.formatHeaderFields(mapOf("Cookie" to "a=1, b=2"))
    // MPV 以逗号分条，值内逗号必须转义
    assertEquals("Cookie: a=1\\, b=2", formatted)
  }

  @Test
  fun `multiple headers are comma joined`() {
    val formatted = HttpHeaderBuilder.formatHeaderFields(mapOf("A" to "1", "B" to "2"))
    assertEquals("A: 1,B: 2", formatted)
  }

  @Test
  fun `empty header map formats to null`() {
    assertNull(HttpHeaderBuilder.formatHeaderFields(emptyMap()))
  }

  @Test
  fun `build for intent without uri has no referer`() {
    // uri = null → 无自动 Referer；extras 的头仍然保留
    val (ua, fields) =
      HttpHeaderBuilder.buildForIntent(
        null,
        arrayOf("User-Agent", "UA", "X-Test", "1"),
      )
    assertEquals("UA", ua)
    assertEquals("X-Test: 1", fields)
    assertFalse("无 URI 时不应出现 Referer", fields.orEmpty().contains("Referer"))
  }
}