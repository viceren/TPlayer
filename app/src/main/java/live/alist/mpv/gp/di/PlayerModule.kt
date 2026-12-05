package live.alist.mpv.gp.di

import live.alist.mpv.gp.ui.player.CastManager
import org.koin.dsl.module

val PlayerModule = module {
    // Cast Manager
    single { CastManager() }
}
