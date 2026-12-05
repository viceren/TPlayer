package com.viceren.tplayer.domain.ai

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 在线语音识别客户端（OpenAI 兼容 /v1/audio/transcriptions）。
 *
 * 兼容 Groq / OpenAI / SiliconFlow 等提供 Whisper 接口的服务，只需配置
 * Base URL、API Key 与模型名。
 */
class OnlineAsrClient(
  private val client: OkHttpClient,
) {
  companion object {
    private const val TAG = "OnlineAsrClient"
  }

  data class Config(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val language: String = "",
  ) {
    fun isValid(): Boolean =
      baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
  }

  /**
   * 上传 16kHz 单声道 Float 采样并返回识别文本。
   *
   * @param samples PCM float 采样（-1f..1f）
   */
  suspend fun transcribe(
    samples: FloatArray,
    config: Config,
  ): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isValid()) {
      return@withContext Result.failure(IllegalStateException("Online ASR is not configured"))
    }
    var temp: File? = null
    try {
      val wav = PcmWav.encode(samples)
      temp = File.createTempFile("asr_", ".wav")
      temp.writeBytes(wav)

      val url = config.baseUrl.trimEnd('/') + "/audio/transcriptions"
      val bodyBuilder = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("model", config.model)
        .addFormDataPart("response_format", "json")
        .addFormDataPart(
          "file",
          "audio.wav",
          temp.asRequestBody("audio/wav".toMediaType()),
        )
      if (config.language.isNotBlank()) {
        bodyBuilder.addFormDataPart("language", config.language)
      }

      val request = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer ${config.apiKey}")
        .post(bodyBuilder.build())
        .build()

      client.newCall(request).execute().use { response ->
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          return@withContext Result.failure(
            IllegalStateException("ASR HTTP ${response.code}: ${text.take(200)}"),
          )
        }
        val json = runCatching { JSONObject(text) }.getOrNull()
        val result = json?.optString("text").orEmpty()
        if (result.isBlank()) {
          Result.failure(IllegalStateException("Empty ASR response"))
        } else {
          Result.success(result.trim())
        }
      }
    } catch (e: Exception) {
      Log.e(TAG, "online transcribe failed: ${e.message}", e)
      Result.failure(e)
    } finally {
      temp?.delete()
    }
  }
}

/** 把 16kHz 单声道 Float 采样编码为 16-bit PCM WAV。 */
object PcmWav {
  fun encode(samples: FloatArray, sampleRate: Int = 16_000): ByteArray {
    val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (s in samples) {
      val v = (s.coerceIn(-1f, 1f) * 32767f).toInt()
      pcm.putShort(v.toShort())
    }
    val data = pcm.array()
    val out = ByteArrayOutputStream(44 + data.size)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray())
    header.putInt(36 + data.size)
    header.put("WAVE".toByteArray())
    header.put("fmt ".toByteArray())
    header.putInt(16)                       // fmt chunk size
    header.putShort(1)                      // PCM
    header.putShort(1)                      // mono
    header.putInt(sampleRate)
    header.putInt(sampleRate * 2)           // byte rate
    header.putShort(2)                      // block align
    header.putShort(16)                     // bits per sample
    header.put("data".toByteArray())
    header.putInt(data.size)
    out.write(header.array())
    out.write(data)
    return out.toByteArray()
  }
}
