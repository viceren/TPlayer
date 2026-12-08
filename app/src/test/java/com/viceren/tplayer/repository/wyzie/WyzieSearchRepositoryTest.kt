package com.viceren.tplayer.repository.wyzie

import android.content.Context
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.preferences.preference.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Wyzie 在线字幕源 repository 测试（#32 repository 层测试第二批）。
 *
 * 覆盖 `search()` 的关键契约：
 * - 数字/TMDb id 查询直连 /search（跳过 TMDb 模糊匹配），请求带 key 与语言过滤
 * - `key=` 在 URL 中，但**日志与异常文案必须脱敏**（凭据不得外泄）
 * - HTTP 400 + "No subtitles found" 视为"无结果"（空列表）而非错误
 * - HTTP 400 + "season and episode" 转为可读文案（Season/Episode 未成对选择）
 * - 其他非 2xx → failure
 * - 语言本地过滤：API 常忽略 language 参数，仓库必须按用户选择再过滤一次
 * - 结果排序：名称含 720p/1080p/bluray 等加权，优先展示高画质
 *
 * 注意：
 * - `search()` 不触碰 [Context]（context 只在 download/保存字幕时用），传桩件即可
 * - `URLEncoder.encode` 是纯 JVM 类，无需 Android stub；`Log` 依赖
 *   `isReturnDefaultValues`（已在 app/build.gradle.kts 开启）
 * - 用数字 id 作为 query 可跳过 TMDb 前置查询（那条路径需要 TMDb 网络）
 */
class WyzieSearchRepositoryTest {
  private lateinit var server: MockWebServer
  private lateinit var repository: WyzieSearchRepository

  /**
   * 便捷：把 6 个偏好属性接到给定值，避免每个用例重复样板代码。
   *
   * 注意 Mockito 约束：所有子桩必须**先完成自己的 stubbing**，再作为外层
   * `thenReturn(...)` 的值传入（嵌套 stubbing 会抛 UnfinishedStubbing）。
   */
  private fun stubPreferences(
    apiKey: String = "test-api-key",
    languages: Set<String> = setOf("all"),
    sources: Set<String> = setOf("all"),
    formats: Set<String> = setOf("all"),
    encodings: Set<String> = setOf("all"),
    hearingImpaired: Boolean = false,
  ): SubtitlesPreferences {
    // 第一步：先把 6 个 Preference 桩各自 stub 完成
    val apiKeyPref = prefOf(apiKey)
    val languagesPref = prefOfSet(languages)
    val sourcesPref = prefOfSet(sources)
    val formatsPref = prefOfSet(formats)
    val encodingsPref = prefOfSet(encodings)
    val hearingImpairedPref = prefOf(hearingImpaired)

    // 第二步：再装配到 SubtitlesPreferences（此时只赋值已完成的对象）
    val prefs = mock<SubtitlesPreferences>()
    whenever(prefs.wyzieApiKey).thenReturn(apiKeyPref)
    whenever(prefs.subdlLanguages).thenReturn(languagesPref)
    whenever(prefs.wyzieSources).thenReturn(sourcesPref)
    whenever(prefs.wyzieFormats).thenReturn(formatsPref)
    whenever(prefs.wyzieEncodings).thenReturn(encodingsPref)
    whenever(prefs.wyzieHearingImpaired).thenReturn(hearingImpairedPref)
    return prefs
  }

  private fun <T> prefOf(value: T): Preference<T> {
    val pref = mock<Preference<T>>()
    whenever(pref.get()).thenReturn(value)
    return pref
  }

  private fun prefOfSet(value: Set<String>): Preference<Set<String>> {
    val pref = mock<Preference<Set<String>>>()
    whenever(pref.get()).thenReturn(value)
    return pref
  }

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    repository = WyzieSearchRepository(
      context = mock<Context>(),
      client = OkHttpClient(),
      json = Json { ignoreUnknownKeys = true },
      preferences = stubPreferences(),
      baseUrl = server.url("/").toString().removeSuffix("/"),
    )
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun `search with numeric id calls search endpoint with key`() = runTest {
    server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

    withContext(Dispatchers.IO) { repository.search("603") }

    val recorded = server.takeRequest()
    assertEquals("GET", recorded.method)
    assertEquals("/search", recorded.path?.substringBefore('?'))
    val query = recorded.requestUrl?.query
    assertNotNull("请求必须带 query", query)
    assertEquals("603", recorded.requestUrl?.queryParameter("id"))
    // key 必须出现在 URL（服务端要求），但绝不能出现在日志/异常里（见脱敏用例）
    assertEquals("test-api-key", recorded.requestUrl?.queryParameter("key"))
  }

  @Test
  fun `search returns mapped subtitles on success`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          [
            {
              "id": "1",
              "url": "https://sub.wyzie.io/1",
              "fileName": "The.Matrix.1999.1080p.BluRay.x264.srt",
              "language": "en",
              "format": "srt",
              "display": "English"
            },
            {
              "id": "2",
              "url": "https://sub.wyzie.io/2",
              "release": "The.Matrix.1999.720p.WEBRip",
              "language": "es",
              "display": "Español"
            }
          ]
          """.trimIndent(),
        ),
    )

    val result = withContext(Dispatchers.IO) { repository.search("603") }

    assertTrue(result.isSuccess)
    val data = result.getOrThrow()
    assertEquals(2, data.size)
    assertEquals("The.Matrix.1999.1080p.BluRay.x264.srt", data.first().displayName)
  }

  @Test
  fun `search treats 400 No subtitles found as empty result`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(400)
        .setBody("No subtitles found for the given parameters"),
    )

    val result = withContext(Dispatchers.IO) { repository.search("603") }

    assertTrue("400+No subtitles found 是合法空结果，不是错误", result.isSuccess)
    assertTrue(result.getOrThrow().isEmpty())
  }

  @Test
  fun `search translates 400 season episode error into readable message`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(400)
        .setBody("Bad Request: both season and episode are required"),
    )

    val result = withContext(Dispatchers.IO) { repository.search("603", season = 1, episode = 2) }

    assertTrue(result.isFailure)
    val msg = result.exceptionOrNull()?.message
    assertNotNull(msg)
    assertTrue(
      "应提示用户需同时选择 Season 和 Episode，实际: $msg",
      msg?.contains("Season", ignoreCase = true) == true && msg.contains("Episode", ignoreCase = true),
    )
  }

  @Test
  fun `search fails on server error`() = runTest {
    server.enqueue(MockResponse().setResponseCode(502).setBody("bad gateway"))

    val result = withContext(Dispatchers.IO) { repository.search("603") }

    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull()?.message?.contains("502") == true)
  }

  @Test
  fun `search error message redacts api key`() = runTest {
    // 500 会走到拼接异常文案的分支；断言原始 API Key 不泄露、掩码形式在位
    server.enqueue(MockResponse().setResponseCode(500).setBody("internal error"))

    val result = withContext(Dispatchers.IO) { repository.search("603") }

    assertTrue(result.isFailure)
    val message = result.exceptionOrNull()?.message.orEmpty()
    assertTrue("文案不应为空", message.isNotBlank())
    assertFalse("异常文案不得包含原始 API Key", message.contains("test-api-key"))
    assertTrue("脱敏掩码 key=*** 应出现在文案中", message.contains("key=***"))
  }

  @Test
  fun `search filters results by selected languages locally`() = runTest {
    // 仓库配置只选英文；API 故意返回 en/es/fr 三种，本地必须再过滤一次
    repository = WyzieSearchRepository(
      context = mock<Context>(),
      client = OkHttpClient(),
      json = Json { ignoreUnknownKeys = true },
      preferences = stubPreferences(languages = setOf("en")),
      baseUrl = server.url("/").toString().removeSuffix("/"),
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          [
            {"id":"1","url":"https://x/1","fileName":"en.srt","language":"en"},
            {"id":"2","url":"https://x/2","fileName":"es.srt","language":"es"},
            {"id":"3","url":"https://x/3","fileName":"fr.srt","language":"fr"},
            {"id":"4","url":"https://x/4","fileName":"EN.upper.srt","language":"EN"}
          ]
          """.trimIndent(),
        ),
    )

    val result = withContext(Dispatchers.IO) { repository.search("603") }

    assertTrue(result.isSuccess)
    val names = result.getOrThrow().map { it.fileName }
    assertTrue("英文结果应保留", names.contains("en.srt"))
    assertTrue("大写的 EN 也应匹配（大小写不敏感）", names.contains("EN.upper.srt"))
    assertFalse("非所选语言必须被本地过滤掉（es）", names.contains("es.srt"))
    assertFalse("非所选语言必须被本地过滤掉（fr）", names.contains("fr.srt"))
  }

  @Test
  fun `search sorts high quality releases first`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          [
            {"id":"1","url":"https://x/1","fileName":"low.camrip.srt","language":"en"},
            {"id":"2","url":"https://x/2","fileName":"good.1080p.BluRay.x264.srt","language":"en"},
            {"id":"3","url":"https://x/3","fileName":"mid.720p.WEBRip.srt","language":"en"}
          ]
          """.trimIndent(),
        ),
    )

    val result = withContext(Dispatchers.IO) { repository.search("603") }

    assertTrue(result.isSuccess)
    val names = result.getOrThrow().map { it.fileName }
    assertEquals("good.1080p.BluRay.x264.srt", names.first())
    assertEquals("low.camrip.srt", names.last())
  }
}