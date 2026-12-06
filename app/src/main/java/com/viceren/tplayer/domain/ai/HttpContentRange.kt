package com.viceren.tplayer.domain.ai

/** HTTP Range 响应中的起点与完整文件长度；total 为 null 表示服务端返回 `*`。 */
internal data class HttpContentRange(val start: Long, val total: Long?)

internal object HttpContentRangeParser {
    /** 解析 `bytes start-end/total`，非法格式返回 null。 */
    fun parse(value: String?): HttpContentRange? {
        if (value.isNullOrBlank() || !value.startsWith("bytes ")) return null
        val slash = value.lastIndexOf('/')
        if (slash < 0 || slash == value.lastIndex) return null
        val range = value.substringAfter(' ').substringBefore('/')
        val start = range.substringBefore('-').trim().toLongOrNull() ?: return null
        if (start < 0) return null
        val total = value.substring(slash + 1).trim().toLongOrNull()?.takeIf { it > 0 }
        return HttpContentRange(start, total)
    }
}
