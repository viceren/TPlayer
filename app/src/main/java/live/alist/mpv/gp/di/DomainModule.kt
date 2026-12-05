package live.alist.mpv.gp.di

import live.alist.mpv.gp.domain.ai.AiSubtitleModelManager
import live.alist.mpv.gp.domain.ai.AiSubtitleTranscriber
import live.alist.mpv.gp.domain.ai.OnlineAsrClient
import live.alist.mpv.gp.domain.anime4k.Anime4KManager
import live.alist.mpv.gp.domain.translate.BingTranslator
import live.alist.mpv.gp.domain.translate.GoogleTranslator
import live.alist.mpv.gp.domain.translate.MlKitTranslator
import live.alist.mpv.gp.domain.translate.SubtitleTranslationManager
import live.alist.mpv.gp.repository.wyzie.WyzieSearchRepository
import live.alist.mpv.gp.repository.xunlei.XunleiSubtitleRepository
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
    // 字幕翻译（ML Kit 离线 / Google 免费 / Bing 免密）
    single { MlKitTranslator() }
    single { GoogleTranslator(get()) }
    single { BingTranslator(get()) }
    single { SubtitleTranslationManager(get(), get(), get()) }
}
