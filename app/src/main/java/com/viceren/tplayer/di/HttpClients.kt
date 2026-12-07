package com.viceren.tplayer.di

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 统一的 OkHttpClient 提供者。
 *
 * 历史问题：全工程存在 4 种构造方式——Koin 单例（30s）、两个大文件下载器各自
 * `client.newBuilder()` 派生、[utils.update.UpdateFeature] 用裸 `OkHttpClient()`
 * （读超时默认 10s），以及代理每请求新建一个 client（连接池完全不复用）。
 * 这些派生实例各自持有连接池与线程池，网络流播放时会成倍占用资源。
 *
 * 现在所有客户端都从这里获取，连接池 / 线程池 / 调度器全进程共享。
 */
object HttpClients {

  /** 通用客户端：字幕搜索、在线 ASR、配置抓取等短请求 */
  val default: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(30, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .retryOnConnectionFailure(true)
      .build()
  }

  /**
   * 大文件下载客户端：AI 字幕模型（240MB+）、GGUF 翻译模型（460MB+）。
   * 弱网下长时间无数据，30s 读超时会频繁中断。
   */
  val download: OkHttpClient by lazy {
    default.newBuilder()
      .connectTimeout(30, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .writeTimeout(120, TimeUnit.SECONDS)
      .build()
  }
}