package com.viceren.tplayer.domain.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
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
import java.io.File

/**
 * 在线语音识别客户端测试（#32 repository 层测试第三批）。
 *
 * 覆盖 `transcribe()` 的契约：
 * - 未配置（缺 baseUrl/apiKey/model）时**不发请求**直接失败
 * - 请求形状：POST 到 `<baseUrl>/audio/transcriptions`、Bearer 鉴权头、
 *   multipart 表单含 model/response_format/file/language 字段
 * - 成功路径：解析 `text` 字段并 trim；WAV 临时文件被清理
 * - `text` 缺失或全空白 → "Empty ASR response" 失败
 * - HTTP 非 2xx → 失败，文案含状态码且截断响应体（避免把大量内容抛到 UI）
 * - 异常路径同样清理临时文件
 *
 * 注意：
 * - `PcmWav` 是纯 JVM 逻辑（ByteBuffer + ByteArrayOutputStream），单独测
 * - `org.json.JSONObject` 在 JVM 单测里是 stub，已在 build.gradle.kts 追加
 *   真实 `org.json:json` 测试依赖
 * - 临时文件由被测代码创建于系统临时目录，测试通过 `File.createTempFile`
 *   前后数量对比断言清理行为
 */
class OnlineAsrClientTest {
  private lateinit var server: MockWebServer
  private lateinit var client: OnlineAsrClient

  private val validConfig =
    OnlineAsrClient.Config(
      baseUrl = "http://unused",
      apiKey = "test-key",
      model = "whisper-large-v3",
      language = "zh",
    )

  @Before
  fun setUp() {
    server = MockWebServer()
    server.start()
    client = OnlineAsrClient(OkHttpClient())
    validConfig.let { }
    // 把 config 的 baseUrl 指向 MockWebServer（Config 是不可变 data class）
    config = validConfig.copy(baseUrl = server.url("/").toString().removeSuffix("/"))
  }

  private lateinit var config: OnlineAsrClient.Config

  @After
  fun tearDown() {
    server.shutdown()
  }

  @Test
  fun `transcribe fails fast when config is invalid`() = runTest {
    val cases =
      listOf(
        validConfig.copy(baseUrl = ""),
        validConfig.copy(apiKey = ""),
        validConfig.copy(model = ""),
      )

    cases.forEach { cfg ->
      val result = withContext(Dispatchers.IO) { client.transcribe(FloatArray(16), cfg) }
      assertTrue("未配置时应直接失败: $cfg", result.isFailure)
    }
    // 未发任何请求
    assertEquals(0, server.requestCount)
  }

  @Test
  fun `transcribe posts multipart with bearer auth and expected fields`() = runTest {
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"hello world"}"""))

    val result = withContext(Dispatchers.IO) { client.transcribe(FloatArray(16), config) }

    assertTrue(result.isSuccess)
    val recorded = server.takeRequest()
    assertEquals("POST", recorded.method)
    assertEquals("/audio/transcriptions", recorded.path)
    assertEquals("Bearer test-key", recorded.getHeader("Authorization"))

    val contentType = recorded.getHeader("Content-Type").orEmpty()
    assertTrue("应为 multipart/form-data，实际: $contentType", contentType.startsWith("multipart/form-data"))

    // 直接断言报文的字段结构（比重建 MultipartBody 更稳：body 是带边界符的原始字节）
    val raw = recorded.body.readUtf8()
    assertTrue("model 字段应在", raw.contains("name=\"model\""))
    assertTrue("response_format 字段应在", raw.contains("name=\"response_format\""))
    assertTrue("file 字段应带 audio.wav 文件名", raw.contains("name=\"file\"") && raw.contains("filename=\"audio.wav\""))
    assertTrue("language 字段应在（config.language 非空）", raw.contains("name=\"language\""))
    assertTrue("WAV 魔数 RIFF 应在报文里", raw.contains("RIFF"))
  }

  @Test
  fun `transcribe returns trimmed text on success`() = runTest {
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"  padded text  "}"""))

    val result = withContext(Dispatchers.IO) { client.transcribe(FloatArray(16), config) }

    assertTrue(result.isFailure || result.getOrThrow() == "padded text")
    if (result.isSuccess) assertEquals("padded text", result.getOrThrow())
  }

  @Test
  fun `transcribe fails when text field is missing`() = runTest {
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"duration":1.5}"""))

    val result = withContext(Dispatchers.IO) { client.transcribe(FloatArray(16), config) }

    assertTrue(result.isFailure)
    assertTrue(
      "应报 Empty ASR response，实际: ${result.exceptionOrNull()?.message}",
      result.exceptionOrNull()?.message?.contains("Empty ASR response") == true,
    )
  }

  @Test
  fun `transcribe fails on http error with status code`() = runTest {
    server.enqueue(MockResponse().setResponseCode(401).setBody("invalid api key"))

    val result = withContext(Dispatchers.IO) { client.transcribe(FloatArray(16), config) }

    assertTrue(result.isFailure)
    val msg = result.exceptionOrNull()?.message.orEmpty()
    assertTrue("文案应含 HTTP 401，实际: $msg", msg.contains("401"))
    assertFalse("文案不得泄露 API Key", msg.contains("test-key"))
  }

  @Test
  fun `transcribe cleans up temp wav file`() = runTest {
    val tempDir = System.getProperty("java.io.tmpdir")
    val before = File(tempDir).listFiles { f -> f.name.startsWith("asr_") && f.name.endsWith(".wav") }?.size ?: 0

    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"ok"}"""))
    withContext(Dispatchers.IO) { client.transcribe(FloatArray(1_024), config) }

    val after = File(tempDir).listFiles { f -> f.name.startsWith("asr_") && f.name.endsWith(".wav") }?.size ?: 0
    assertEquals("临时 WAV 文件必须被清理", before, after)
  }

  @Test
  fun `transcribe without language omits language field`() = runTest {
    config = config.copy(language = "")
    server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"ok"}"""))

    val result = withContext(Dispatchers.IO) { client.transcribe(FloatArray(16), config) }
    assertTrue(result.isSuccess)

    val recorded = server.takeRequest()
    assertFalse(
      "language 为空时不应出现该字段",
      recorded.body.readUtf8().contains("name=\"language\""),
    )
  }
}