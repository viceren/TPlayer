package com.viceren.tplayer.ui.browser.networkstreaming.clients

/**
 * SMB 路径解析器（#32：消除三份重复实现 + 统一语义）。
 *
 * 背景：`SmbClient.listFiles` / `SmbClient.getFileStream` 与
 * `NetworkStreamingProxy.getStreamWithOffsetSMB` 各自内联了一份
 * "把导航路径转成 share 内相对路径" 的逻辑，共三份 ~40 行的近似实现，
 * 且**语义不一致**：
 * - `listFiles` 会剔除 shareName 前缀、识别 "/" 为根、兼容大小写
 * - `getFileStream` 的 else 分支只做 trim('/')，遇到带 share 前缀的路径直接失败
 * - `NetworkStreamingProxy` 用另一套手写字符串切分（不支持大小写/前缀剔除）
 *
 * 现在统一为一份纯函数逻辑（无 SMBJ/Android 依赖，可单测）。
 */
internal object SmbPathResolver {
  /** 解析失败或输入不含协议头时返回的结果语义与旧的 "路径原样" 保持一致 */
  fun relativePathInShare(
    path: String,
    shareName: String,
  ): String =
    when {
      path.startsWith("smb://", ignoreCase = true) -> extractFromSmbUrl(path)
      path == "/" || path.isEmpty() -> ""
      else -> stripSharePrefix(path, shareName)
    }

  /**
   * 从 `smb://host/shareName/folder/file` 里取出 `folder/file`。
   *
   * 先尝试 `java.net.URI`（正确处理已编码字符），失败时退化为手工切分
   * （路径含未编码空格时 URI 构造会抛异常）。
   */
  private fun extractFromSmbUrl(path: String): String =
    try {
      val uri = java.net.URI(path)
      // uri.path 形如 /shareName/folder/file，去掉 /shareName
      uri.path.trim('/').split('/', limit = 2).getOrNull(1) ?: ""
    } catch (_: Exception) {
      val pathAfterProtocol = path.substringAfter("smb://")
      val pathPart = pathAfterProtocol.substringAfter("/") // 去掉 host
      pathPart.trim('/').split('/', limit = 2).getOrNull(1) ?: ""
    }

  /**
   * 剔除导航路径里的 shareName 前缀。
   *
   * 兼容三种输入：恰好等于 share 名（视为根）、带 share 名前缀、已是相对路径。
   * 大小写不敏感：用户可能手输不同大小写的共享名。
   */
  private fun stripSharePrefix(
    path: String,
    shareName: String,
  ): String {
    val cleaned = path.trim('/')
    if (cleaned.isEmpty()) return ""
    if (shareName.isEmpty()) return cleaned
    return when {
      cleaned.equals(shareName, ignoreCase = true) -> ""
      cleaned.startsWith("$shareName/", ignoreCase = true) ->
        cleaned.substring(shareName.length + 1)

      else -> cleaned
    }
  }

  /** 从 smb:// URI 中提取 share 名（跳过 host 后的第一段）。 */
  fun shareNameFromPath(path: String): String? {
    if (!path.startsWith("smb://", ignoreCase = true)) return null
    val afterProtocol = path.substringAfter("smb://")
    // 结构：host/shareName[/folder/file]，第一段是 host，第二段才是 share 名
    val segments = afterProtocol.trim('/').split('/', limit = 3)
    return segments.getOrNull(1)?.takeIf { it.isNotBlank() }
  }

  /** 构造用于 UI/日志展示的 smb:// 完整路径（不携带凭据）。 */
  fun buildDisplayPath(
    host: String,
    shareName: String,
    relativePath: String,
  ): String {
    val base = "smb://$host/$shareName"
    val trimmed = relativePath.trim('/')
    return if (trimmed.isEmpty()) base else "$base/$trimmed"
  }
}