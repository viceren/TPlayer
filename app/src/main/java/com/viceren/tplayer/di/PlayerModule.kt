package com.viceren.tplayer.di

import com.viceren.tplayer.ui.player.CastManager
import org.koin.dsl.module

val PlayerModule = module {
    // Cast Manager
    single { CastManager() }
}
