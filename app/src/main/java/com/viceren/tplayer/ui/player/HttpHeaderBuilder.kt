package com.viceren.tplayer.ui.player

import android.net.Uri
import com.viceren.tplayer.utils.media.HttpUtils

/**
 * HTTP 头构造器（#38a：从 PlayerActivity 迁出）。
 *
 * 负责把「Intent extras 里的 headers 数组」与「自动探测的 Referer」组装成
 * MPV 的 `http-header-fields` 属性值。纯逻辑、无 Android 组件依赖，可单测。
 *
 * 格式约束（来自外部 App 传递 headers 的约定）：
 * - `headers[0]` 以 "User-Agent" 开头时，`headers[1]` 是 UA（单独交给
 *   MPV 的 `user-agent` 属性，而非拼进 header-fields）
 * - 其余部分按 `[key, value]` 两两成对解析
 *
 * 分隔符转义：MPV 用逗号分隔多条 header，因此值内的逗号必须转义为 `\,`，
 * 否则会被 MPV 当成两条 header 解析（这是真实存在过的播放失败原因）。
 */
internal object HttpHeaderBuilder {
  private const val TAG = "mpvex"

  /**
   * 从 extras 的 headers 数组解析出「用户代理」与「其余头」。
   *
   * @return Pair(userAgent, otherHeaders)；userAgent 无则为 null
   */
  fun parseHeadersArray(headers: Array<String>?): Pair<String?, Map<String, String>> {
    if (headers == null || headers.isEmpty()) return null to emptyMap()

    val userAgent =
      if (headers[0].startsWith("User-Agent", ignoreCase = true) && headers.size > 1) {
        headers[1]
      } else {
        null
      }

    val rest = mutableMapOf<String, String>()
    if (headers.size > 2) {
      headers
        .asSequence()
        .drop(2)
        .chunked(2)
        .filter { it.size == 2 }
        .forEach { (key, value) -> rest[key] = value }
    }
    return userAgent to rest
  }

  /** 从网络流 URI 自动探测 Referer（取 origin），非网络流返回 null。 */
  fun autoReferer(uri: Uri?): String? {
    if (uri == null || !HttpUtils.isNetworkStream(uri)) return null
    return HttpUtils.extractRefererDomain(uri)
  }

  /**
   * 组装 MPV `http-header-fields` 属性值。
   *
   * 值中的逗号转义为 `\,`（MPV 以逗号分条）；空 map 返回 null（表示无需设置）。
   */
  fun formatHeaderFields(headers: Map<String, String>): String? {
    if (headers.isEmpty()) return null
    return headers
      .map { "${it.key}: ${it.value.replace(",", "\\,")}" }
      .joinToString(",")
  }

  /**
   * 一次性完成「从 extras + URI 组装并返回需要下发给 MPV 的两个属性」。
   *
   * @param uri 当前播放 URI（用于自动探测 Referer）
   * @param headersArray 外部 App 传来的 headers 数组，可为 null
   * @return Pair(userAgent, headerFields)；两者各自可能为 null
   */
  fun buildForIntent(
    uri: Uri?,
    headersArray: Array<String>?,
  ): Pair<String?, String?> {
    val (userAgent, extrasHeaders) = parseHeadersArray(headersArray)
    // 合并：extras 的头覆盖自动探测的 Referer
    val merged = mutableMapOf<String, String>()
    autoReferer(uri)?.let { merged["Referer"] = it }
    merged.putAll(extrasHeaders)
    return userAgent to formatHeaderFields(merged)
  }
}