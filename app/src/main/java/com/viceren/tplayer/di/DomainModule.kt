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
import okhttp3.OkHttpClient
import org.koin.dsl.module
import org.koin.android.ext.koin.androidContext
import java.util.concurrent.TimeUnit

val domainModule = module {
    single {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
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
    single { LlmTranslator(get()) }
    single { LlmModelStore(androidContext(), get()) }
    single { SubtitleTranslationManager(androidContext(), get(), get(), get(), get()) }
}
