package com.viceren.tplayer.di

import com.viceren.tplayer.domain.ai.AiSubtitleModelManager
import com.viceren.tplayer.domain.ai.AiSubtitleTranscriber
import com.viceren.tplayer.domain.ai.OnlineAsrClient
import com.viceren.tplayer.domain.anime4k.Anime4KManager
import com.viceren.tplayer.domain.translate.BingTranslator
import com.viceren.tplayer.domain.translate.GoogleTranslator
import com.viceren.tplayer.domain.translate.LlmModelStore
import com.viceren.tplayer.domain.translate.LlmTranslator
import com.viceren.tplayer.domain.translate.MlKitTranslator
import com.viceren.tplayer.domain.translate.SubtitleTranslationManager
import com.viceren.tplayer.repository.wyzie.WyzieSearchRepository
import com.viceren.tplayer.repository.xunlei.XunleiSubtitleRepository
import com.viceren.tplayer.ui.player.MpvGateway
import com.viceren.tplayer.ui.player.MpvGatewayImpl
import okhttp3.OkHttpClient
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.android.ext.koin.androidContext

val domainModule = module {
    // MPV 绑定层统一入口：真实实现转发到 AAR 单例，测试可覆盖为内存假实现
    single<MpvGateway> { MpvGatewayImpl() }
    // 网络客户端统一走 HttpClients，避免每个模块各自 new 出独立连接池
    single<OkHttpClient> { HttpClients.default }
    // 大文件下载客户端（AI 模型 / GGUF）：读超时放宽到 120s
    single(named("download")) { HttpClients.download }
    single { Anime4KManager(androidContext()) }
    single { WyzieSearchRepository(androidContext(), get(), get(), get()) }
    single { XunleiSubtitleRepository(androidContext(), get(), get(), get()) }
    single { AiSubtitleModelManager(androidContext(), get()) }
    single { OnlineAsrClient(get()) }
    single { AiSubtitleTranscriber(androidContext(), get(), get()) }
    // 字幕翻译（ML Kit 离线 / Google 免费 / Bing 免密 / 本地 GGUF 大模型）
    single { MlKitTranslator() }
    single { GoogleTranslator(get()) }
    single { BingTranslator(get()) }
    single { LlmTranslator(get(), androidContext()) }
    single { LlmModelStore(androidContext(), get()) }
    single { SubtitleTranslationManager(get(), get(), get(), get()) }
}
