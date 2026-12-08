package com.viceren.tplayer.repository.xunlei

import android.content.Context
import com.viceren.tplayer.preferences.SubtitlesPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import java.io.IOException

/**
 * 迅雷在线字幕源 repository 测试（#32 repository 层测试首批）。
 *
 * 覆盖 `search()` 的契约：
 * - 请求行/路径/查询参数确实按 `name=<urlencoded>` 构造
 * - HTTP 非 2xx → failure（IOException，带状态码）
 * - code != 0 或 data 为空 → failure（"No subtitles found"）
 * - code == 0 且有 data → success，且字段映射（simple_name→displayName 等）正确
 * - 响应体不是合法 JSON → failure（解析异常被吞掉转为 failure，不外抛）
 *
 * 注意：
 * - `search()` 不触碰 [android.content.Context]，Context 仅在 save/解密字幕文件时使用，
 *   因此这里直接传 null。若将来 search 开始依赖 Context，需改用 Robolectric。
 * - `Uri.encode` 在 JVM 单元测试中不可用（android.net.Uri 是 stub），
 *   所以用真实 OkHttpClient + MockWebServer 时，测试仅覆盖服务端契约；
 *   Android 专有的编码行为由 androidTest 覆盖（见计划文档 #32 后续）。
 */
class XunleiSubtitleRepositoryTest {
  private lateinit var server: MockWebServer
  private lateinit var repository: XunleiSubtitleRepository

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    // SubtitlesPreferences / Context 在 search() 路径完全不参与，用空桩即可
    repository = XunleiSubtitleRepository(
      context = mock<Context>(),
      client = OkHttpClient(),
      json = Json { ignoreUnknownKeys = true },
      preferences = mock<SubtitlesPreferences>(),
      baseUrl = server.url("/").toString().removeSuffix("/"),
    )
  }

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun `search sends encoded name query to oracle endpoint`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"code":0,"data":[]}"""),
    )

    withContext(Dispatchers.IO) { repository.search("Avatar") }

    val recorded = server.takeRequest()
    assertEquals("GET", recorded.method)
    assertEquals("/oracle/subtitle", recorded.path?.substringBefore('?'))
    // 注意：JVM 单测下 android.net.Uri.encode 返回默认值 null，
    // 因此这里只断言"确实带了 name 查询参数"这一服务端契约；
    // 真实的 URL 编码行为由 androidTest 覆盖（见计划文档 #32 后续）。
    val query = recorded.requestUrl?.query
    assertNotNull("请求应带 query 参数", query)
    assertTrue(query?.startsWith("name=") == true)
  }

  @Test
  fun `search returns mapped results on success`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """
          {
            "code": 0,
            "data": [
              {
                "gcid": "g1",
                "cid": "c1",
                "url": "https://example.com/avatar.srt",
                "ext": "srt",
                "name": "Avatar.2009.BDRip.srt",
                "simple_name": "简体[SRT]阿凡达",
                "languages": ["简体中文", "English"],
                "extra_name": "author1"
              },
              {
                "url": "https://example.com/fallback.ass",
                "name": "Avatar.ass"
              }
            ]
          }
          """.trimIndent(),
        ),
    )

    val result = withContext(Dispatchers.IO) { repository.search("Avatar") }

    assertTrue(result.isSuccess)
    val data = result.getOrThrow()
    assertEquals(2, data.size)

    val first = data[0]
    assertEquals("简体[SRT]阿凡达", first.displayName) // simple_name 优先
    assertEquals("简体中文", first.displayLanguage) // 取第一个非空语言
    assertEquals("g1", first.gcid)
    assertEquals("srt", first.ext)
    assertEquals("author1", first.author)

    val second = data[1]
    assertEquals("Avatar.ass", second.displayName) // simple_name 空 → 回退 name
    assertEquals("Unknown", second.displayLanguage) // languages 为空 → Unknown
  }

  @Test
  fun `search fails when http status is not successful`() = runTest {
    server.enqueue(MockResponse().setResponseCode(503).setBody("temporarily unavailable"))

    val result = withContext(Dispatchers.IO) { repository.search("Avatar") }

    assertTrue(result.isFailure)
    val error = result.exceptionOrNull()
    assertTrue("期望 IOException，实际 ${error?.javaClass?.simpleName}", error is IOException)
    assertNotNull(error?.message)
    assertTrue(error?.message?.contains("503") == true)
  }

  @Test
  fun `search fails when api code is non-zero`() = runTest {
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"code": 4001, "message": "invalid request"}"""),
    )

    val result = withContext(Dispatchers.IO) { repository.search("") }

    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull() is IOException)
    assertTrue(result.exceptionOrNull()?.message?.contains("4001") == true)
  }

  @Test
  fun `search fails when data is null or empty`() = runTest {
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":0,"data":null}"""))

    val result = withContext(Dispatchers.IO) { repository.search("Nothing") }

    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull()?.message?.contains("No subtitles found") == true)
  }

  @Test
  fun `search fails gracefully on malformed json`() = runTest {
    server.enqueue(MockResponse().setResponseCode(200).setBody("<html>not json</html>"))

    val result = withContext(Dispatchers.IO) { repository.search("Avatar") }

    assertTrue(result.isFailure)
    assertTrue("解析异常不外抛，应包装为 failure", result.exceptionOrNull() != null)
  }
}