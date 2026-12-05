package com.viceren.tplayer.repository.subtitle

/**
 * 在线字幕提供商。
 * WYZIE: 聚合源（sub.wyzie.ru）， repo 已有实现；
 * XUNLEI: 迅雷字幕源（api-shoulei-ssl.xunlei.com），中文资源覆盖强。
 */
enum class SubtitleProvider(val label: String) {
  WYZIE("Wyzie"),
  XUNLEI("Xunlei")
}