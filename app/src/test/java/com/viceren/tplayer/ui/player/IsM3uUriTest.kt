package com.viceren.tplayer.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `isM3uUri` 单测（#38 从 PlayerActivity 抽出的纯逻辑）。
 *
 * 原实现是 `lower.contains(".m3u8") || lower.contains(".m3u")`，
 * 有两个不可见的行为问题，这里用测试把它们固定下来：
 *
 * 1. 大小写敏感 → 原实现用 lowercase() 处理了，测试保留覆盖
 * 2. **原实现的 contains 会误判**：路径里出现 "x.m3u.bak" 或查询参数
 *    "?fallback=.m3u" 都会被判成 M3U 流，导致 MPV 不设 force-media-title
 *    （媒体标题显示异常）。新实现改为 endsWith + "扩展名紧跟查询串"。
 */
class IsM3uUriTest {
  @Test
  fun bareM3uAndM3u8() {
    assertTrue(isM3uUri("http://a.com/list.m3u"))
    assertTrue(isM3uUri("http://a.com/list.m3u8"))
    assertTrue(isM3uUri("/storage/emulated/0/playlist.m3u"))
  }

  @Test
  fun uppercaseExtension() {
    assertTrue(isM3uUri("http://a.com/INDEX.M3U8"))
    assertTrue(isM3uUri("http://a.com/Video.M3u"))
  }

  @Test
  fun extensionFollowedByQueryString() {
    assertTrue(isM3uUri("http://a.com/live.m3u8?token=abc"))
    assertTrue(isM3uUri("http://a.com/live.m3u?token=abc"))
  }

  @Test
  fun doesNotFalsePositiveOnOtherExtensions() {
    // 这些是"扩展名出现在路径中段"的情形——原实现的 contains() 会误判，
    // 新实现要求扩展名位于末尾（或紧跟查询串之前）。
    assertFalse("备份文件不应判为 M3U", isM3uUri("/storage/a.m3u.bak"))
    assertFalse("查询串中间提到扩展名不应判为 M3U", isM3uUri("http://a.com/v.mp4?fallback=.m3u&x=1"))
    assertFalse("tar 包不应误判", isM3uUri("/storage/archive.m3u.tar"))
  }

  @Test
  fun pathSegmentContainingM3uIsNotM3u() {
    // 原实现 `contains(".m3u")` 的真实误判：目录名里含 ".m3u"
    // 会被当成 M3U 流，导致 MPV 不设 force-media-title、媒体标题显示异常。
    assertFalse("目录名含 .m3u 不应误判", isM3uUri("/storage/.m3u-backup/movie.mp4"))
    assertFalse("文件名含 .m3u 前缀不应误判", isM3uUri("/storage/my.m3u.recording.mp4"))

    // 而真正的 M3U 文件在同一目录下仍应正确识别
    assertTrue(isM3uUri("/storage/.m3u-backup/list.m3u8"))
  }

  @Test
  fun ordinaryMediaIsNotM3u() {
    assertFalse(isM3uUri("http://a.com/movie.mp4"))
    assertFalse(isM3uUri("content://media/external/video/media/186"))
    assertFalse(isM3uUri("file:///storage/emulated/0/DCIM/a.mp4"))
    assertFalse(isM3uUri("smb://nas/share/movie.mkv"))
  }

  @Test
  fun emptyAndEdgeInputs() {
    assertFalse(isM3uUri(""))
    assertFalse(isM3uUri("m3u"))
    assertFalse("仅有扩展名没有点前缀不算", isM3uUri("http://a.com/m3u"))
  }
}