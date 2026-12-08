package com.viceren.tplayer

import android.app.Application
import androidx.core.content.edit
import com.viceren.tplayer.database.repository.VideoMetadataCacheRepository
import com.viceren.tplayer.di.DatabaseModule
import com.viceren.tplayer.di.FileManagerModule
import com.viceren.tplayer.di.PreferencesModule
import com.viceren.tplayer.di.PlayerModule
import com.viceren.tplayer.presentation.crash.CrashActivity
import com.viceren.tplayer.presentation.crash.GlobalExceptionHandler
import com.viceren.tplayer.repository.NetworkRepository
import com.viceren.tplayer.security.CredentialCrypto
import com.viceren.tplayer.utils.media.MediaLibraryEvents
import `is`.xyz.mpv.FastThumbnails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.annotation.KoinExperimentalAPI

@OptIn(KoinExperimentalAPI::class)
class App : Application() {
  private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val metadataCache: VideoMetadataCacheRepository by inject()
  private val networkRepository: NetworkRepository by inject()

  override fun onCreate() {
    super.onCreate()

    // Initialize Koin
    startKoin {
      androidContext(this@App)
      modules(
        PreferencesModule,
        DatabaseModule,
        FileManagerModule,
        com.viceren.tplayer.di.domainModule,
        PlayerModule,
      )
    }

    Thread.setDefaultUncaughtExceptionHandler(GlobalExceptionHandler(applicationContext, CrashActivity::class.java))

    FastThumbnails.initialize(this)

    // 凭据加密一次性迁移（#2 完整）：把升级前遗留的明文口令批量加密。
    // Keystore 就绪由 CredentialCrypto 惰性保证；单条失败会重试而不掩盖明文。
    networkRepository.setMigrationFlag(
      object : NetworkRepository.MigrationFlag {
        private val prefs = getSharedPreferences("credential_migration", MODE_PRIVATE)

        override fun get(): Boolean = prefs.getBoolean("plaintext_migrated", false)

        override fun set(value: Boolean) {
          prefs.edit(commit = true) { putBoolean("plaintext_migrated", value) }
        }
      },
    )
    applicationScope.launch {
      runCatching {
        networkRepository.migratePlaintextCredentialsOnce { encrypted, total ->
          if (encrypted > 0) {
            android.util.Log.i("App", "Credential migration: $encrypted/$total encrypted")
          }
        }
        android.util.Log.d("App", "Credential key available: ${CredentialCrypto.isKeyAvailable()}")
      }
    }

    // Perform cache maintenance on app startup (non-blocking)
    applicationScope.launch {
      runCatching {
        metadataCache.performMaintenance()
      }
    }
    
    // Trigger media scan on app launch to detect new videos
    applicationScope.launch {
      runCatching {
        triggerMediaScanOnLaunch()
      }
    }
  }
  
  /**
   * Trigger a media scan on app launch to ensure MediaStore is up-to-date
   * This helps detect videos added by external apps while the app was closed
   */
  private fun triggerMediaScanOnLaunch() {
    try {
      // 全量扫描外部存储成本较高，限制为 6 小时一次；新增文件仍可由系统媒体库观察者发现。
      val prefs = getSharedPreferences("app_startup", MODE_PRIVATE)
      val now = System.currentTimeMillis()
      val lastScan = prefs.getLong("last_full_media_scan_ms", 0L)
      if (now - lastScan < 6 * 60 * 60 * 1000L) return
      prefs.edit().putLong("last_full_media_scan_ms", now).apply()

      val externalStorage = android.os.Environment.getExternalStorageDirectory()

      android.media.MediaScannerConnection.scanFile(
        this,
        arrayOf(externalStorage.absolutePath),
        null, // Let MediaScanner detect all media types
      ) { path, uri ->
        android.util.Log.d("App", "Launch media scan completed for: $path")
        // Notify the app that media library may have changed
        MediaLibraryEvents.notifyChanged()
      }
      
      android.util.Log.d("App", "Triggered media scan on app launch")
    } catch (e: Exception) {
      android.util.Log.e("App", "Failed to trigger media scan on launch", e)
    }
  }
}
