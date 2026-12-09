package com.viceren.tplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `videoMimeType` / `videoDisplaySize` 单测（#38 抽出的纯逻辑）。
 *
 * 两者原来都是"复制了三遍/两份"的内联实现，无法单测：
 * - videoMimeType：FtpClient / SmbClient / WebDavClient 各一份完全相同的
 * - videoDisplaySize：GestureHandler 里两份，且混用 MPVLib 属性与视图尺寸
 */
class VideoMimeTypeAndDisplaySizeTest {
  // ---------- videoMimeType ----------

  @Test
  fun commonVideoFormats() {
    assertEquals("video/mp4", videoMimeType("movie.mp4"))
    assertEquals("video/mp4", videoMimeType("movie.MP4"))
    assertEquals("video/mp4", videoMimeType("movie.m4v"))
    assertEquals("video/x-matroska", videoMimeType("a.mkv"))
    assertEquals("video/x-msvideo", videoMimeType("a.avi"))
    assertEquals("video/quicktime", videoMimeType("a.mov"))
    assertEquals("video/x-ms-wmv", videoMimeType("a.wmv"))
    assertEquals("video/x-flv", videoMimeType("a.flv"))
    assertEquals("video/webm", videoMimeType("a.webm"))
    assertEquals("video/mpeg", videoMimeType("a.mpeg"))
    assertEquals("video/mpeg", videoMimeType("a.mpg"))
    assertEquals("video/3gpp", videoMimeType("a.3gp"))
    assertEquals("video/mp2t", videoMimeType("a.ts"))
  }

  @Test
  fun mimeTypeHandlesPathsAndQueryStrings() {
    // 取最后一段的扩展名：路径/URL 都能用
    assertEquals("video/mp4", videoMimeType("/storage/movies/My Movie.mp4"))
    assertEquals("video/x-matroska", videoMimeType("smb://nas/share/a.mkv"))
    assertEquals("video/mp2t", videoMimeType("https://x.com/live.ts?token=abc"))
  }

  @Test
  fun mimeTypeStripsQueryAndFragment() {
    // 原实现的真实 bug：直接 substringAfterLast('.') 会把
    // "live.ts?token=abc" 取成 "ts?token=abc" → null。
    // 这是本次抽取时有意的行为修复（本地路径不受影响）。
    assertEquals("video/mp2t", videoMimeType("live.ts?token=abc&x=1"))
    assertEquals("video/mp4", videoMimeType("http://a/b.mp4#t=10"))
    // 查询串里再出现点也不该影响：取的是第一个 ? 之前那段
    assertEquals("video/webm", videoMimeType("a.webm?fallback=b.mp4"))
  }

  @Test
  fun mimeTypeIsCaseInsensitive() {
    assertEquals("video/mp4", videoMimeType("A.MP4"))
    assertEquals("video/x-matroska", videoMimeType("A.MKV"))
    assertEquals("video/mp2t", videoMimeType("A.TS"))
  }

  @Test
  fun mimeTypeReturnsNullForUnsupported() {
    // 这三个客户端只列举视频；字幕/音频/图片/压缩包皆返回 null
    assertNull(videoMimeType("sub.srt"))
    assertNull(videoMimeType("sub.ass"))
    assertNull(videoMimeType("audio.mp3"))
    assertNull(videoMimeType("audio.flac"))
    assertNull(videoMimeType("img.jpg"))
    assertNull(videoMimeType("archive.zip"))
    assertNull(videoMimeType("readme.txt"))
  }

  @Test
  fun mimeTypeEdgeInputs() {
    // 无扩展名 / 空串 / 以点结尾 → null（符合"不认"语义）
    assertNull(videoMimeType(""))
    assertNull(videoMimeType("noext"))
    assertNull(videoMimeType("trailing."))
    // 只有扩展名（隐藏文件）仍按扩展名处理
    assertEquals("video/mp4", videoMimeType(".mp4"))
  }

  // ---------- videoDisplaySize ----------

  @Test
  fun landscapeVideoInLandscapeViewIsWidthLimited() {
    // 16:9 视频在 16:9 视图里正好填满
    val (w, h) = videoDisplaySize(1920f, 1080f, 16f / 9f)
    assertEquals(1920f, w, 0.01f)
    assertEquals(1080f, h, 0.01f)
  }

  @Test
  fun wideVideoInPortraitViewIsWidthLimited() {
    // 16:9 视频在 9:16 竖屏视图里：宽度撑满，高度收缩（letterbox）
    val (w, h) = videoDisplaySize(1080f, 1920f, 16f / 9f)
    assertEquals(1080f, w, 0.01f)
    assertEquals(607.5f, h, 0.01f) // 1080 / (16/9) = 607.5
  }

  @Test
  fun tallVideoInLandscapeViewIsHeightLimited() {
    // 9:16 竖视频在 16:9 视图里：高度撑满，宽度收缩（pillarbox）
    val (w, h) = videoDisplaySize(1920f, 1080f, 9f / 16f)
    assertEquals(607.5f, w, 0.01f) // 1080 * (9/16)
    assertEquals(1080f, h, 0.01f)
  }

  @Test
  fun invalidAspectFallsBackToViewRatio() {
    // aspect 不可用（<=0 / NaN）时退回视图比例 → 不缩放，正好填满视图
    val (w1, h1) = videoDisplaySize(1000f, 500f, 0f)
    assertEquals(1000f, w1, 0.01f)
    assertEquals(500f, h1, 0.01f)

    val (w2, h2) = videoDisplaySize(1000f, 500f, Float.NaN)
    assertEquals(1000f, w2, 0.01f)
    assertEquals(500f, h2, 0.01f)

    val (w3, h3) = videoDisplaySize(1000f, 500f, -2f)
    assertEquals(1000f, w3, 0.01f)
    assertEquals(500f, h3, 0.01f)
  }

  @Test
  fun zeroSizeReturnsZero() {
    // 视图尺寸为 0（未布局/已 detach）时不应产生 NaN 或负值
    val (w, h) = videoDisplaySize(0f, 0f, 1.77f)
    assertEquals(0f, w, 0f)
    assertEquals(0f, h, 0f)

    val (w2, h2) = videoDisplaySize(-1f, 100f, 1.77f)
    assertEquals(0f, w2, 0f)
    assertEquals(0f, h2, 0f)
  }

  @Test
  fun exactBoundaryAspectEqualsViewAspect() {
    // va == sa 时走"宽度撑满"分支（与原实现的 `va >= sa` 一致）
    val (w, h) = videoDisplaySize(800f, 600f, 800f / 600f)
    assertEquals(800f, w, 0.01f)
    assertEquals(600f, h, 0.01f)
  }

  @Test
  fun ultraWideVideo() {
    // 21:9 电影在 16:9 视图：letterbox 上下留黑
    val (w, h) = videoDisplaySize(1920f, 1080f, 21f / 9f)
    assertEquals(1920f, w, 0.01f)
    assertEquals((1920f / (21f / 9f)), h, 0.01f)
    assertTrue("高度应小于视图高度（留黑边）", h < 1080f)
  }

  // ---------- shouldSkipNetworkAutoload ----------

  @Test
  fun skipsAutoloadForPlaylistPaths() {
    // 播放列表不是单个媒体，按它找同名字幕/音轨无意义
    assertTrue(shouldSkipNetworkAutoload("http://a/live.m3u8", "Live"))
    assertTrue(shouldSkipNetworkAutoload("http://a/live.m3u", "Live"))
    assertTrue(shouldSkipNetworkAutoload("http://a/live.m3u8?token=x", "Live"))
    assertTrue(shouldSkipNetworkAutoload("http://a/b.mp4", "movie.m3u"))
  }

  @Test
  fun skipsAutoloadForGenericNames() {
    // 文件名为空或占位符时无法构造媒体名
    assertTrue(shouldSkipNetworkAutoload("http://a/movie.mp4", ""))
    assertTrue(shouldSkipNetworkAutoload("http://a/movie.mp4", "network stream"))
  }

  @Test
  fun doesNotSkipAutoloadForRealMedia() {
    // 常规网络媒体：不该跳过
    assertTrue(
      "常规 mp4 应继续自动加载",
      !shouldSkipNetworkAutoload("http://a/movie.mp4", "movie.mp4"),
    )
    assertTrue(
      "smb 路径不该跳过",
      !shouldSkipNetworkAutoload("smb://nas/share/movie.mkv", "movie.mkv"),
    )
  }

  @Test
  fun skipDecisionIsCaseInsensitive() {
    assertTrue(shouldSkipNetworkAutoload("http://a/LIVE.M3U8", "Live"))
    assertTrue(shouldSkipNetworkAutoload("http://a/movie.mp4", "NETWORK STREAM"))
  }

  /**
   * 等价性保护：把 AudioOps/SubtitleOps 的**原实现**抄一份在这里做对照，
   * 确保合并没有改变任何输入的行为（本轮已实测抓到一次大小写回退）。
   *
   * 这是"合并重复代码"时最该有的安全网——比逐条猜边界断言更可靠。
   */
  private fun legacyShouldSkip(videoFilePath: String, videoFileName: String): Boolean {
    val p = videoFilePath.lowercase()
    val n = videoFileName.lowercase()

    val looksLikePlaylist =
      p.endsWith(".m3u") || p.endsWith(".m3u8") ||
        p.contains(".m3u?") || p.contains(".m3u8?") ||
        n.endsWith(".m3u") || n.endsWith(".m3u8")

    val genericName = n.isBlank() || n == "network stream"

    return looksLikePlaylist || genericName
  }

  @Test
  fun skipDecisionMatchesLegacyImplementation() {
    val paths = listOf(
      "", " ", "noext", "trailing.", ".mp4",
      "/storage/a.mkv", "smb://nas/share/a.mp4",
      "http://a/live.m3u", "http://a/live.m3u8", "http://a/live.m3u8?token=x",
      "http://a/movie.mp4", "fd://123", "content://media/1",
      "/storage/.m3u-backup/x.mp4", "/storage/my.m3u.recording.mp4",
    )
    val names = listOf(
      "", " ", "network stream", "NETWORK STREAM", "Network Stream",
      "movie.mp4", "Live", "a.mkv", "a.m3u", "a.M3U8", "x",
    )

    var compared = 0
    for (p in paths) {
      for (n in names) {
        val expected = legacyShouldSkip(p, n)
        val actual = shouldSkipNetworkAutoload(p, n)
        assertEquals(
          "输入不匹配: path='$p' name='$n'  legacy=$expected new=$actual",
          expected,
          actual,
        )
        compared++
      }
    }
    assertTrue("应覆盖足够多的组合，实际 $compared", compared >= 150)
  }
}