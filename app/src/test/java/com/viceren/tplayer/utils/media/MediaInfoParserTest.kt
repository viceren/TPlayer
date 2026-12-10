package com.viceren.tplayer.utils.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `MediaInfoParser.parse` 单测（#38）。
 *
 * 纯 `String → ParsedMediaInfo`，零依赖，KDoc 里给了 6 条示例——
 * 这里把它们作为首要断言（[kdocExamples]），再补充边界与错误路径。
 *
 * 这个解析器是文件名元数据提取的核心（决定播放列表怎么显示标题、
 * 怎么识别剧集），此前完全无测试。
 */
class MediaInfoParserTest {
  // ---------- KDoc 示例回归（最高优先级：文档即契约） ----------

  @Test
  fun kdocExamples() {
    val dexter = MediaInfoParser.parse("Dexter.S01E02.1080p.BluRay.mkv")
    assertEquals("Dexter", dexter.title)
    assertEquals(1, dexter.season)
    assertEquals(2, dexter.episode)
    assertEquals("tv", dexter.type)

    val darkKnight = MediaInfoParser.parse("The.Dark.Knight.2008.1080p.BluRay.mkv")
    assertEquals("The Dark Knight", darkKnight.title)
    assertEquals("2008", darkKnight.year)
    assertNull(darkKnight.season)
    assertEquals("movie", darkKnight.type)

    val jjk = MediaInfoParser.parse("Jujutsu.Kaisen.S02E05.1080p.WEBRip.x265-PSA.mkv")
    assertEquals("Jujutsu Kaisen", jjk.title)
    assertEquals(2, jjk.season)
    assertEquals(5, jjk.episode)
    // 发布组 PSA 应被剔除

    val frieren = MediaInfoParser.parse("[SubsPlease] Frieren - 01 (1080p) [ABCD1234].mkv")
    assertEquals("Frieren", frieren.title)
    assertEquals(1, frieren.episode)
    assertEquals("tv", frieren.type)

    val sanShou = MediaInfoParser.parse(" San no Shou ")
    assertEquals(3, sanShou.season)

    val multi = MediaInfoParser.parse("Show.S01E01E02.720p.mkv")
    assertEquals(1, multi.season)
    assertEquals(1, multi.episode) // 多集只取第一个

    val felina = MediaInfoParser.parse("Breaking.Bad.S05E16.Felina.720p.mkv")
    assertEquals("Breaking Bad", felina.title)
    assertEquals(5, felina.season)
    assertEquals(16, felina.episode)
    assertEquals("Felina", felina.episodeTitle)
  }

  // ---------- 季集格式 ----------

  @Test
  fun seasonEpisodeVariants() {
    for (name in listOf("Show.S01E02.mkv", "Show.S1E2.mkv", "show.s01e02.mkv")) {
      val r = MediaInfoParser.parse(name)
      assertEquals("季集解析失败: $name", 1, r.season)
      assertEquals("集数解析失败: $name", 2, r.episode)
    }
  }

  @Test
  fun episodeRangeTakesFirst() {
    val r = MediaInfoParser.parse("Show.S01E01-E03.720p.mkv")
    assertEquals(1, r.episode)
  }

  @Test
  fun crossFormatEpisode() {
    val r = MediaInfoParser.parse("Show.1x02.720p.mkv")
    assertEquals(1, r.season)
    assertEquals(2, r.episode)
  }

  @Test
  fun epMarkerFormats() {
    for (name in listOf("Show.EP05.mkv", "Show.Ep5.mkv")) {
      val r = MediaInfoParser.parse(name)
      assertTrue("$name 应识别集数", r.episode == 5)
    }
  }

  @Test
  fun episodeWordFormats() {
    val r = MediaInfoParser.parse("Show - Episode 5.mkv")
    assertEquals(5, r.episode)
  }

  @Test
  fun seasonWordFormat() {
    val r = MediaInfoParser.parse("Show - Season 3.mkv")
    assertEquals(3, r.season)
  }

  @Test
  fun hashEpisodeIsStrippedNotParsed() {
    // **实现与 KDoc 不一致（实测）**：KDoc 声称支持 "#05 patterns"，
    // 但 HASH_EPISODE_REGEX 只用于 finalCleanup 的剔除（replace(HASH, " ")），
    // 从不用于提取集数。所以 "Show #05.mkv" 的 episode 为 null，
    // 且 "#05" 不会污染标题。
    val r = MediaInfoParser.parse("Show #05.mkv")
    assertNull("实测 episode 不识别 #05（KDoc 说法与实现不符）", r.episode)
    assertTrue("'#05' 应被剔除，实为 '${r.title}'", !r.title.contains("#05"))
  }

  // ---------- 年份 ----------

  @Test
  fun yearExtractedForMovie() {
    val r = MediaInfoParser.parse("The.Matrix.1999.1080p.mkv")
    assertEquals("1999", r.year)
    assertEquals("movie", r.type)
  }

  @Test
  fun yearRangeBoundaries() {
    assertEquals("1990", MediaInfoParser.parse("Movie.1990.mkv").year)
    assertEquals("2029", MediaInfoParser.parse("Movie.2029.mkv").year)
  }

  @Test
  fun noYearForTvWithoutYear() {
    val r = MediaInfoParser.parse("Show.S01E02.mkv")
    assertNull(r.year)
  }

  // ---------- 噪音剔除 ----------

  @Test
  fun stripsCodecSourceResolutionNoise() {
    val r = MediaInfoParser.parse("Some.Movie.2020.2160p.UHD.BluRay.x265.HDR.TrueHD.7.1-FGT.mkv")
    assertEquals("Some Movie", r.title)
    assertEquals("2020", r.year)
  }

  @Test
  fun stripsFileSizeAndBitrate() {
    val r = MediaInfoParser.parse("Some.Movie.2020.1.2GB.1080p.4500kbps.mkv")
    assertEquals("Some Movie", r.title)
  }

  @Test
  fun stripsBracketedGroups() {
    val r = MediaInfoParser.parse("[SubsPlease] Show - 01 [ABCD1234].mkv")
    assertEquals("Show", r.title)
  }

  @Test
  fun keepsExtensionOutOfTitle() {
    for (ext in listOf("mkv", "mp4", "avi", "ts", "m2ts")) {
      val r = MediaInfoParser.parse("Movie.Title.2020.$ext")
      assertEquals("扩展名不应进入标题: $ext", "Movie Title", r.title)
    }
  }

  // ---------- 日语季 ----------

  @Test
  fun japaneseSeasonWords() {
    // "第X季" 之类的常见写法 + KDoc 的 "San no Shou"
    assertEquals(3, MediaInfoParser.parse(" San no Shou ").season)
    assertEquals(1, MediaInfoParser.parse(" Ichi no Shou ").season)
    assertEquals(2, MediaInfoParser.parse(" Ni no Shou ").season)
  }

  // ---------- 边界 ----------

  @Test
  fun blankFileNameStillReturnsResult() {
    // 不应抛异常；标题可能为空串
    val r = MediaInfoParser.parse("")
    assertTrue(r.title.isEmpty())
  }

  @Test
  fun dotsReplacedBySpacesInTitle() {
    assertEquals("Some Movie Name", MediaInfoParser.parse("Some.Movie.Name.mkv").title)
  }

  @Test
  fun episodeTitleCapturedWhenPresent() {
    val r = MediaInfoParser.parse("Show.S01E02.The.One.Where.720p.WEBRip.mkv")
    assertEquals(2, r.episode)
    assertTrue("应抓到剧集标题，实为 ${r.episodeTitle}", r.episodeTitle?.contains("One") == true)
  }

  @Test
  fun parsedInfoTypeIsAlwaysMovieOrTv() {
    val names = listOf(
      "Dexter.S01E02.mkv",
      "The.Dark.Knight.2008.mkv",
      "(1080p) Movie.mkv",
      "random",
      "",
    )
    for (n in names) {
      val t = MediaInfoParser.parse(n).type
      assertTrue("type 只能是 movie/tv，实为 $t（输入 '$n'）", t == "movie" || t == "tv")
    }
  }
}