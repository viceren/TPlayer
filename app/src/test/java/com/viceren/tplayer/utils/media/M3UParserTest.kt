package com.viceren.tplayer.utils.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `M3UParser.parseContent` 单测（#38）。
 *
 * 这个函数**早就是纯 String → String 的公开 API**（不需要 Context/Uri/网络），
 * 却一直没有单测——这是"可测性已经具备、测试债未还"的典型。
 *
 * 覆盖 M3U 解析的各条路径：
 * - 简单 M3U（裸 URL 列表）与扩展 M3U（EXTINF）
 * - EXTINF 的 duration / title / tvg-logo / group-title 属性
 * - 相对 URL 基于 base 解析（含根路径 `/`、异常回退）
 * - 从 URL 提标题（含 URL 编码、`_`/`-` 替换）
 * - 播放列表名提取（URL vs 文件名两种来源、空名兜底）
 * - 各种错误路径（空内容、无有效 URL）
 */
class M3UParserTest {
  private fun parse(content: String, sourceUrl: String? = null): M3UParseResult.Success {
    val result = M3UParser.parseContent(content, sourceUrl)
    assertTrue("应解析成功，实际: $result", result is M3UParseResult.Success)
    return result as M3UParseResult.Success
  }

  private fun parseError(content: String, sourceUrl: String? = null): M3UParseResult.Error {
    val result = M3UParser.parseContent(content, sourceUrl)
    assertTrue("应解析失败，实际: $result", result is M3UParseResult.Error)
    return result as M3UParseResult.Error
  }

  // ---------- 基本格式 ----------

  @Test
  fun simpleM3uListOfUrls() {
    val r = parse(
      """
      http://a.com/1.mp4
      http://a.com/2.mp4
      http://a.com/3.mp4
      """.trimIndent(),
    )

    assertEquals(3, r.items.size)
    assertEquals(listOf("http://a.com/1.mp4", "http://a.com/2.mp4", "http://a.com/3.mp4"), r.items.map { it.url })
    // 无 EXTINF 时 duration 为 -1（未知）；title 走 extractTitleFromUrl，
    // 即取 URL 路径末段去掉扩展名 → "1"
    assertEquals(-1, r.items[0].duration)
    assertEquals("1", r.items[0].title)
    assertEquals("2", r.items[1].title)
  }

  @Test
  fun extendedM3uWithExtinf() {
    val r = parse(
      """
      #EXTM3U
      #EXTINF:123.0,My First Video
      http://a.com/1.mp4
      #EXTINF:456.0,Second
      http://a.com/2.mp4
      """.trimIndent(),
    )

    assertEquals(2, r.items.size)
    assertEquals("My First Video", r.items[0].title)
    assertEquals("Second", r.items[1].title)
    // 注意：duration 取的是 split(" ").first()，而 "123.0," 的 toIntOrNull() 为 null → -1
    assertEquals(-1, r.items[0].duration)
  }

  @Test
  fun extinfWithDurationAfterAttribute() {
    // 真实世界 IPTV 格式：duration 后跟属性再跟标题
    val r = parse(
      """
      #EXTM3U
      #EXTINF:-1 tvg-logo="http://a.com/logo.png" group-title="News",Channel One
      http://a.com/news.m3u8
      """.trimIndent(),
    )

    assertEquals(1, r.items.size)
    val item = r.items[0]
    assertEquals("Channel One", item.title)
    assertEquals("http://a.com/logo.png", item.tvgLogo)
    assertEquals("News", item.groupTitle)
    // "-1" 是有效 Int
    assertEquals(-1, item.duration)
  }

  @Test
  fun extinfNumericDurationParsed() {
    // duration 为纯整数时（无小数点、无属性）应解析成功
    val r = parse(
      """
      #EXTM3U
      #EXTINF:240,Movie
      http://a.com/m.mp4
      """.trimIndent(),
    )

    assertEquals(240, r.items[0].duration)
  }

  @Test
  fun titleFallsBackToUrlWhenExtinfHasNoComma() {
    val r = parse(
      """
      #EXTM3U
      #EXTINF:100
      http://a.com/fallback_name.mp4
      """.trimIndent(),
    )

    // EXTINF 无逗号 → parts.size == 1 → title 为 null → 从 URL 派生
    assertEquals("fallback name", r.items[0].title)
  }

  // ---------- 标签与注释 ----------

  @Test
  fun skipsHlsAndCommentTags() {
    val r = parse(
      """
      #EXTM3U
      #EXT-X-VERSION:3
      #EXT-X-MEDIA:TYPE=VIDEO
      # a plain comment
      #EXTINF:10,One
      http://a.com/1.mp4
      """.trimIndent(),
    )

    assertEquals(1, r.items.size)
    assertEquals("One", r.items[0].title)
  }

  @Test
  fun blankLinesAndWhitespaceIgnored() {
    val r = parse("  \n\n  http://a.com/1.mp4  \n\n  #EXTM3U\n")

    assertEquals(1, r.items.size)
    assertEquals("http://a.com/1.mp4", r.items[0].url)
  }

  @Test
  fun consecutiveEntriesWithoutExtinfKeepLastTitle() {
    // 原实现的语义：EXTINF 后的所有裸 URL 行都用同一 title，
    // 且只有**第一个**会消费它（因为 add 后立即 reset）。
    // 这里固定该行为——第二条应自己从 URL 派生标题。
    val r = parse(
      """
      #EXTM3U
      #EXTINF:10,Shared Title
      http://a.com/first.mp4
      http://a.com/second.mp4
      """.trimIndent(),
    )

    assertEquals(2, r.items.size)
    assertEquals("Shared Title", r.items[0].title)
    assertEquals("second", r.items[1].title) // reset 后为 null → 从 URL 派生
  }

  // ---------- 相对 URL ----------

  @Test
  fun relativeUrlsResolvedAgainstBase() {
    val r = parse(
      """
      #EXTM3U
      #EXTINF:10,One
      videos/1.mp4
      #EXTINF:10,Two
      /root/2.mp4
      """.trimIndent(),
      sourceUrl = "http://cdn.example.com/hls/index.m3u8",
    )

    assertEquals("http://cdn.example.com/hls/videos/1.mp4", r.items[0].url)
    assertEquals("http://cdn.example.com/root/2.mp4", r.items[1].url)
  }

  @Test
  fun absoluteUrlsUnchangedEvenWithBase() {
    val r = parse(
      "http://other.com/x.mp4",
      sourceUrl = "http://cdn.example.com/index.m3u8",
    )

    assertEquals("http://other.com/x.mp4", r.items[0].url)
  }

  @Test
  fun baseUrlWithPort() {
    val r = parse("a.mp4", sourceUrl = "http://host:8080/dir/list.m3u8")
    assertEquals("http://host:8080/dir/a.mp4", r.items[0].url)
  }

  @Test
  fun baseUrlWithoutPathFallsBackToRoot() {
    // sourceUrl 无路径（只有 host）→ path 为 "" → lastSlash=-1 → basePath="/"
    val r = parse("a.mp4", sourceUrl = "http://host")
    assertEquals("http://host/a.mp4", r.items[0].url)
  }

  @Test
  fun invalidSourceUrlUsesStringFallback() {
    // 无法解析为 URL 时回退到字符串截断（substringBeforeLast('/')）+" /"
    val r = parse("a.mp4", sourceUrl = "not a url at all")
    assertTrue("应仍产出条目，实际: $r", r.items.isNotEmpty())
  }

  // ---------- playlist name ----------

  @Test
  fun playlistNameFromHttpUrl() {
    val r = parse("http://a.com/1.mp4", sourceUrl = "http://a.com/My_Channel-List.m3u8")
    // URL 来源 → extractPlaylistNameFromUrl → `_`/`-` 换空格 + 首字母大写。
    // 注意 replaceFirstChar 只动**首字符**，后续已是大写的字母保持原样。
    assertEquals("My Channel List", r.playlistName)
  }

  @Test
  fun playlistNameFromFilename() {
    val r = parse("http://a.com/1.mp4", sourceUrl = "local_file.m3u")
    // 非 http 视为文件名 → 不去首字母大写、保留原名替换
    assertEquals("local file", r.playlistName)
  }

  @Test
  fun playlistNameDefaultsWhenSourceNull() {
    val r = parse("http://a.com/1.mp4", sourceUrl = null)
    assertEquals("M3U Playlist", r.playlistName)
  }

  @Test
  fun playlistNameEmptyAfterSanitizeFallsBack() {
    // 名字清洗后为空白 → "M3U Playlist"
    val r = parse("http://a.com/1.mp4", sourceUrl = "___.m3u")
    assertEquals("M3U Playlist", r.playlistName)
  }

  // ---------- title extraction ----------

  @Test
  fun titleFromUrlDecodesAndReplaces() {
    // extractTitleFromUrl：URL 解码 + `_`/`-` 换空格。只替换下划线/连字符，
    // 不动大小写（`Name` 的 N 保持大写）。
    val r = parse("http://a.com/path/My%20Movie_Name.mp4")
    assertEquals("My Movie Name", r.items[0].title)
  }

  @Test
  fun titleFromUrlWithoutExtension() {
    val r = parse("http://a.com/path/noext")
    assertEquals("noext", r.items[0].title)
  }

  // ---------- 错误路径 ----------

  @Test
  fun emptyContentErrors() {
    assertEquals("Playlist is empty", parseError("").message)
    assertEquals("Playlist is empty", parseError("   \n\n  ").message)
  }

  @Test
  fun onlyCommentsErrors() {
    val e = parseError("#EXTM3U\n# just comments\n#EXT-X-VERSION:3")
    assertEquals("No valid media URLs found in playlist", e.message)
  }

  @Test
  fun onlyHeaderExtm3uErrors() {
    parseError("#EXTM3U")
  }

  // ---------- 属性提取 ----------

  @Test
  fun missingAttributesAreNull() {
    val r = parse(
      """
      #EXTM3U
      #EXTINF:10,No Attributes
      http://a.com/1.mp4
      """.trimIndent(),
    )

    val item = r.items[0]
    assertNull(item.tvgLogo)
    assertNull(item.groupTitle)
  }
}