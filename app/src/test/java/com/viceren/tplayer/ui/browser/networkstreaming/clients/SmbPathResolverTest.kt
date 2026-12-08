package com.viceren.tplayer.ui.browser.networkstreaming.clients

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * SMB 路径解析测试（#32：三份重复实现统一后的契约固化）。
 *
 * 这组用例同时是**行为修复的回归防线**：原先
 * `NetworkStreamingProxy.getStreamWithOffsetSMB` 用的是另一套手写切分，
 * 既不识别大小写也不剔除 share 前缀，带前缀的路径会 seek 失败；
 * `SmbClient.getFileStream` 的 else 分支更是只做 trim('/')。
 * 统一后由本测试锁定唯一语义。
 *
 * 纯 JVM 可测：无 SMBJ / 无 Android 依赖。
 */
class SmbPathResolverTest {
  private val share = "movies"

  // ---------- smb:// URL 形式 ----------

  @Test
  fun `smb url with share and folder extracts relative path`() {
    assertEquals(
      "anime/file.mkv",
      SmbPathResolver.relativePathInShare("smb://nas/movies/anime/file.mkv", share),
    )
  }

  @Test
  fun `smb url pointing at share root yields empty`() {
    assertEquals("", SmbPathResolver.relativePathInShare("smb://nas/movies", share))
    assertEquals("", SmbPathResolver.relativePathInShare("smb://nas/movies/", share))
  }

  @Test
  fun `smb url is case insensitive on protocol`() {
    assertEquals("anime/file.mkv", SmbPathResolver.relativePathInShare("SMB://nas/movies/anime/file.mkv", share))
    assertEquals("anime/file.mkv", SmbPathResolver.relativePathInShare("smb://nas/movies/anime/file.mkv", share))
  }

  @Test
  fun `smb url with spaces still parses`() {
    // 未编码空格会让 java.net.URI 构造失败，必须走手工切分回退
    assertEquals(
      "My Folder/My File.mkv",
      SmbPathResolver.relativePathInShare("smb://nas/movies/My Folder/My File.mkv", share),
    )
  }

  @Test
  fun `smb url with encoded spaces parses via uri path`() {
    assertEquals(
      "anime/file.mkv",
      SmbPathResolver.relativePathInShare("smb://nas/movies/anime/file%2Emkv", share),
    )
  }

  // ---------- 导航路径形式（不带协议头） ----------

  @Test
  fun `bare relative path passes through`() {
    assertEquals("anime/file.mkv", SmbPathResolver.relativePathInShare("anime/file.mkv", share))
  }

  @Test
  fun `root markers yield empty`() {
    assertEquals("", SmbPathResolver.relativePathInShare("/", share))
    assertEquals("", SmbPathResolver.relativePathInShare("", share))
  }

  @Test
  fun `path equal to share name is treated as root`() {
    assertEquals("", SmbPathResolver.relativePathInShare("movies", share))
    assertEquals("", SmbPathResolver.relativePathInShare("/movies/", share))
  }

  @Test
  fun `path with share prefix is stripped`() {
    assertEquals("anime/file.mkv", SmbPathResolver.relativePathInShare("movies/anime/file.mkv", share))
    assertEquals("anime/file.mkv", SmbPathResolver.relativePathInShare("/movies/anime/file.mkv", share))
  }

  @Test
  fun `share prefix stripping is case insensitive`() {
    // 用户可能手输不同大小写的共享名；原先 getStreamWithOffsetSMB 不支持
    assertEquals("anime/file.mkv", SmbPathResolver.relativePathInShare("MOVIES/anime/file.mkv", share))
  }

  @Test
  fun `folder that merely starts with share name is not stripped`() {
    // "movies-archive" 不等于 "movies"，也不是 "movies/" 前缀，必须原样保留
    assertEquals(
      "movies-archive/file.mkv",
      SmbPathResolver.relativePathInShare("movies-archive/file.mkv", share),
    )
  }

  @Test
  fun `empty share name does not strip anything`() {
    assertEquals(
      "movies/file.mkv",
      SmbPathResolver.relativePathInShare("movies/file.mkv", ""),
    )
  }

  // ---------- share 名提取 ----------

  @Test
  fun `shareNameFromPath extracts first segment after host`() {
    assertEquals("movies", SmbPathResolver.shareNameFromPath("smb://nas/movies/anime"))
    assertEquals("movies", SmbPathResolver.shareNameFromPath("smb://nas/movies"))
  }

  @Test
  fun `shareNameFromPath returns null for non smb paths`() {
    assertNull(SmbPathResolver.shareNameFromPath("http://nas/movies"))
    assertNull(SmbPathResolver.shareNameFromPath("movies/file.mkv"))
  }

  // ---------- 展示路径 ----------

  @Test
  fun `buildDisplayPath handles root and nested`() {
    assertEquals("smb://nas/movies", SmbPathResolver.buildDisplayPath("nas", share, ""))
    assertEquals(
      "smb://nas/movies/anime/file.mkv",
      SmbPathResolver.buildDisplayPath("nas", share, "anime/file.mkv"),
    )
  }

  @Test
  fun `buildDisplayPath never embeds credentials`() {
    val result = SmbPathResolver.buildDisplayPath("nas", share, "a/b")
    assertEquals(false, result.contains("@"))
    assertEquals(false, result.contains("password"))
  }
}