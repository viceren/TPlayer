package com.viceren.tplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `resolveFilePathForHistory` 单测（#38 从 PlayerActivity 抽出的纯逻辑）。
 *
 * 原实现内嵌在 loadPlaylistItemInternal 的一个 when 里，横跨 MediaStore 查询、
 * file:// 分支与兜底，无法单测。抽出后这些分支都能被覆盖——其中两条正是
 * 之前无法验证的边界：
 * - DATA 列返回 null 或空串（API 29+ 对非本应用创建的 Uri 常见）→ 必须走
 *   兜底，否则播放历史键为空
 * - file:// scheme → 用 uri.path 而非 uri.toString()，避免把 "file://" 写进 DB
 *
 * 注意本函数**刻意不接 android.net.Uri**：JVM 单测里 android.jar 是 stub，
 * `Uri.parse()` 返回 null（实测 NPE: parse(...) must not be null），
 * 传 Uri 的函数等于自弃测试能力。改为接收 scheme/path/uriString 原始值。
 */
class ResolveFilePathForHistoryTest {
  @Test
  fun prefersDataColumnWhenPresent() {
    assertEquals(
      "/storage/emulated/0/DCIM/Camera/a.mp4",
      resolveFilePathForHistory(
        scheme = "content",
        path = null,
        uriString = "content://media/external/video/media/186",
        dataColumnValue = "/storage/emulated/0/DCIM/Camera/a.mp4",
      ),
    )
  }

  @Test
  fun fallsBackToUriPathForFileScheme() {
    assertEquals(
      "/storage/emulated/0/Movies/b.mkv",
      resolveFilePathForHistory(
        scheme = "file",
        path = "/storage/emulated/0/Movies/b.mkv",
        uriString = "file:///storage/emulated/0/Movies/b.mkv",
        dataColumnValue = null,
      ),
    )
  }

  @Test
  fun fallsBackToStringWhenDataColumnIsNull() {
    val uriString = "content://com.android.providers.media.documents/document/123"
    assertEquals(
      uriString,
      resolveFilePathForHistory(
        scheme = "content",
        path = null,
        uriString = uriString,
        dataColumnValue = null,
      ),
    )
  }

  @Test
  fun treatsBlankDataColumnAsMissing() {
    // DATA 列可能返回空串（权限受限时），空串不应成为历史键
    val uriString = "content://media/external/video/media/42"
    assertEquals(
      uriString,
      resolveFilePathForHistory(
        scheme = "content",
        path = null,
        uriString = uriString,
        dataColumnValue = "   ",
      ),
    )
  }

  @Test
  fun networkSchemesUseUriStringDirectly() {
    val https = "https://example.com/stream/index.m3u8"
    assertEquals(
      https,
      resolveFilePathForHistory("https", null, https, null),
    )
    // 即便误传了 DATA 值也以 DATA 优先（调用方保证只在 content:// 时查询）
    assertEquals(
      "/local/cache/x.mp4",
      resolveFilePathForHistory("https", null, https, "/local/cache/x.mp4"),
    )
  }

  @Test
  fun smbAndFtpUseUriString() {
    val smb = "smb://nas/share/movie.mkv"
    val ftp = "ftp://192.168.1.1/movie.mkv"
    assertEquals(smb, resolveFilePathForHistory("smb", null, smb, null))
    assertEquals(ftp, resolveFilePathForHistory("ftp", null, ftp, null))
  }

  @Test
  fun fileSchemeWithUnparseablePathFallsBackToString() {
    // 罕见：Uri 无法给出 path 时，退回 uriString 而非空串
    assertEquals(
      "file://",
      resolveFilePathForHistory("file", null, "file://", null),
    )
  }

  @Test
  fun nullSchemeFallsBackToString() {
    val opaque = "mailto:someone@example.com"
    assertEquals(
      opaque,
      resolveFilePathForHistory(null, null, opaque, null),
    )
  }
}