package com.viceren.tplayer.ui.player

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.session.MediaButtonReceiver
import com.viceren.tplayer.R
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import com.viceren.tplayer.preferences.PlayerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Background playback service for mpv with MediaSession integration.
 */
class MediaPlaybackService :
  MediaBrowserServiceCompat(),
  MPVLib.EventObserver,
  KoinComponent {
  override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(com.viceren.tplayer.utils.locale.AppLocale.wrap(newBase))
  }

  companion object {
    private const val TAG = "MediaPlaybackService"
    private const val NOTIFICATION_ID = 1
    private const val NOTIFICATION_CHANNEL_ID = "mpvex_playback_channel"

    @Volatile
    internal var thumbnail: Bitmap? = null
    
    @Volatile
    private var isServiceRunning = false

    fun createNotificationChannel(context: Context) {
      val channel =
        NotificationChannel(
          NOTIFICATION_CHANNEL_ID,
          context.getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = context.getString(R.string.notification_channel_description)
          setShowBadge(false)
          enableLights(false)
          enableVibration(false)
        }

      (context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
        .createNotificationChannel(channel)
    }
  }

  private val binder = MediaPlaybackBinder()
  private lateinit var mediaSession: MediaSessionCompat
  private val playerPreferences: PlayerPreferences by inject()

  private var mediaTitle = ""
  private var mediaArtist = ""
  private var paused = false
  private var lastNotificationUpdateTime = 0L
  private val notificationUpdateIntervalMs = 1000L // Update notification every 1 second

  /** 通知/播放状态的 1Hz 刷新循环（替代 time-pos 属性观察） */
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var positionUpdateJob: Job? = null

  /** metadata 重建签名：标题/艺术家/时长未变时不重建 metadata（避免每秒重塞大图） */
  private var lastMetadataSignature: String? = null

  inner class MediaPlaybackBinder : Binder() {
    fun getService() = this@MediaPlaybackService
  }

  override fun onCreate() {
    super.onCreate()
    Log.d(TAG, "Service created")
    
    isServiceRunning = true

    // Ensure notification channel exists before starting foreground service
    createNotificationChannel(this)

    setupMediaSession()
    
    // Only add MPV observer if MPV is initialized.
    // 先 remove 再 add：服务异常重建（未走 onDestroy）时避免同一 observer 重复注册，
    // 否则属性/事件回调会同时打到新旧两个实例上。
    try {
      MPVLib.removeObserver(this)
      MPVLib.addObserver(this)
      // Observe properties
      MPVLib.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
      MPVLib.observeProperty("media-title", MPVLib.MpvFormat.MPV_FORMAT_STRING)
      MPVLib.observeProperty("metadata/artist", MPVLib.MpvFormat.MPV_FORMAT_STRING)
      // 不观察 time-pos：该属性播放中高频变更，回调发生在 MPV native 事件线程，
      // 每次变更都要同步分发全部 observers 并持 observers 锁，而本服务最终只需要
      // 1Hz 的通知更新，代价远超收益。位置/进度改由下方 1Hz 轻量轮询驱动。
      Log.d(TAG, "MPV observer registered")
    } catch (e: Exception) {
      Log.e(TAG, "Error registering MPV observer", e)
    }

    // 位置/播放进度 1Hz 轮询（pause/标题等事件仍即时生效）
    positionUpdateJob = serviceScope.launch {
      while (isActive) {
        updatePlaybackPosition()
        updateNotification()
        delay(notificationUpdateIntervalMs)
      }
    }
  }

  override fun onBind(intent: Intent): IBinder = binder

  @SuppressLint("ForegroundServiceType")
  override fun onStartCommand(
    intent: Intent?,
    flags: Int,
    startId: Int,
  ): Int {
    Log.d(TAG, "Service starting with startId: $startId")

    // Handle media button events
    intent?.let {
      MediaButtonReceiver.handleIntent(mediaSession, it)
      
      // Get media info from intent extras if available
      val title = it.getStringExtra("media_title")
      val artist = it.getStringExtra("media_artist")
      
      if (!title.isNullOrBlank()) {
        mediaTitle = title
        mediaArtist = artist ?: ""
        Log.d(TAG, "Media info from intent: $mediaTitle")
      }
    }

    // Fallback: Read current state from MPV if not provided via intent
    if (mediaTitle.isBlank()) {
      mediaTitle = MPVLib.getPropertyString("media-title") ?: ""
      mediaArtist = MPVLib.getPropertyString("metadata/artist") ?: ""
    }
    
    paused = MPVLib.getPropertyBoolean("pause") == true

    updateMediaSession()

    // Always start as foreground service with notification (like YouTube)
    try {
      val type =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
          0
        }
      ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
      Log.d(TAG, "Foreground service started successfully")
    } catch (e: Exception) {
      Log.e(TAG, "Error starting foreground service", e)
    }

    // Return START_NOT_STICKY so service doesn't restart if killed
    return START_NOT_STICKY
  }

  override fun onGetRoot(
    clientPackageName: String,
    clientUid: Int,
    rootHints: android.os.Bundle?,
  ) = BrowserRoot("root_id", null)

  override fun onLoadChildren(
    parentId: String,
    result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
  ) {
    result.sendResult(mutableListOf())
  }

  fun setMediaInfo(
    title: String,
    artist: String,
    thumbnail: Bitmap? = null,
  ) {
    MediaPlaybackService.thumbnail = thumbnail
    mediaTitle = title
    mediaArtist = artist
    updateMediaSession()
  }

  private fun setupMediaSession() {
    mediaSession =
      MediaSessionCompat(this, TAG).apply {
        setCallback(
          object : MediaSessionCompat.Callback() {
            override fun onPlay() {
              Log.d(TAG, "onPlay called")
              MPVLib.setPropertyBoolean("pause", false)
            }

            override fun onPause() {
              Log.d(TAG, "onPause called")
              MPVLib.setPropertyBoolean("pause", true)
            }

            override fun onStop() {
              Log.d(TAG, "onStop called")
              stopSelf()
            }

            override fun onSkipToNext() {
              Log.d(TAG, "onSkipToNext called")
              // Use precise seeking for videos shorter than 2 minutes (120 seconds) or if preference is enabled
              val duration = MPVLib.getPropertyInt("duration") ?: 0
              val shouldUsePreciseSeeking = playerPreferences.usePreciseSeeking.get() || duration < 120
              val seekMode = if (shouldUsePreciseSeeking) "relative+exact" else "relative+keyframes"
              MPVLib.command("seek", "10", seekMode)
            }

            override fun onSkipToPrevious() {
              Log.d(TAG, "onSkipToPrevious called")
              // Use precise seeking for videos shorter than 2 minutes (120 seconds) or if preference is enabled
              val duration = MPVLib.getPropertyInt("duration") ?: 0
              val shouldUsePreciseSeeking = playerPreferences.usePreciseSeeking.get() || duration < 120
              val seekMode = if (shouldUsePreciseSeeking) "relative+exact" else "relative+keyframes"
              MPVLib.command("seek", "-10", seekMode)
            }

            override fun onSeekTo(pos: Long) {
              Log.d(TAG, "onSeekTo called: $pos")
              MPVLib.setPropertyDouble("time-pos", pos / 1000.0)
            }
          },
        )

        // Set flags to handle media buttons and transport controls
        setFlags(
          MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
            MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS,
        )

        isActive = true
      }
    sessionToken = mediaSession.sessionToken
  }

  private fun updateMediaSession() {
    try {
      // metadata（含封面大图）仅在签名变化时重建：setMetadata 每秒重塞
      // 大位图会造成持续的大对象 parcel 与分配，这是通知/Session 更新卡顿的来源
      val title = mediaTitle.ifBlank { "未知视频" }
      val duration = runCatching {
        MPVLib.getPropertyDouble("duration")?.times(1000)?.toLong()
      }.getOrNull() ?: 0L

      val signature = "$title|$mediaArtist|$duration"
      if (signature != lastMetadataSignature) {
        lastMetadataSignature = signature

        val metadataBuilder =
          MediaMetadataCompat
            .Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, mediaArtist)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, duration)

        thumbnail?.let {
          metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it)
          metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, it)
        }
        mediaSession.setMetadata(metadataBuilder.build())
      }

      // Update playback state
      updatePlaybackPosition()

      // Update notification
      updateNotification()
    } catch (e: Exception) {
      Log.e(TAG, "Error updating MediaSession", e)
    }
  }

  /**
   * 只更新播放位置/状态（轻量路径，供 1Hz 轮询与 pause 事件调用）。
   */
  private fun updatePlaybackPosition() {
    try {
      val position = runCatching {
        MPVLib.getPropertyDouble("time-pos")?.times(1000)?.toLong()
      }.getOrNull() ?: 0L

      val state = if (paused) PlaybackStateCompat.STATE_PAUSED else PlaybackStateCompat.STATE_PLAYING

      mediaSession.setPlaybackState(
        PlaybackStateCompat
          .Builder()
          .setActions(
            PlaybackStateCompat.ACTION_PLAY or
              PlaybackStateCompat.ACTION_PAUSE or
              PlaybackStateCompat.ACTION_PLAY_PAUSE or
              PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
              PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
              PlaybackStateCompat.ACTION_STOP or
              PlaybackStateCompat.ACTION_SEEK_TO,
          ).setState(state, position, 1.0f)
          .build(),
      )
    } catch (e: Exception) {
      Log.e(TAG, "Error updating playback state", e)
    }
  }

  private fun updateNotification() {
    try {
      val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
      notificationManager.notify(NOTIFICATION_ID, buildNotification())
    } catch (e: Exception) {
      Log.e(TAG, "Error updating notification", e)
    }
  }

  private fun buildNotification(): Notification {
    val openAppIntent =
      Intent(this, PlayerActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pendingIntent =
      PendingIntent.getActivity(
        this,
        0,
        openAppIntent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    // Create notification actions
    val previousAction =
      NotificationCompat.Action(
        android.R.drawable.ic_media_previous,
        "上一个",
        MediaButtonReceiver.buildMediaButtonPendingIntent(
          this,
          PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
        ),
      )

    val playPauseAction =
      NotificationCompat.Action(
        if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
        if (paused) "播放" else "暂停",
        MediaButtonReceiver.buildMediaButtonPendingIntent(
          this,
          PlaybackStateCompat.ACTION_PLAY_PAUSE,
        ),
      )

    val nextAction =
      NotificationCompat.Action(
        android.R.drawable.ic_media_next,
        "下一个",
        MediaButtonReceiver.buildMediaButtonPendingIntent(
          this,
          PlaybackStateCompat.ACTION_SKIP_TO_NEXT,
        ),
      )

    return NotificationCompat
      .Builder(this, NOTIFICATION_CHANNEL_ID)
      .setContentTitle(mediaTitle.ifBlank { "未知视频" })
      .setContentText(mediaArtist.ifBlank { getString(R.string.notification_playing) })
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setLargeIcon(thumbnail)
      .setContentIntent(pendingIntent)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOnlyAlertOnce(true)
      .setOngoing(!paused)
      .addAction(previousAction)
      .addAction(playPauseAction)
      .addAction(nextAction)
      .setStyle(
        androidx.media.app.NotificationCompat
          .MediaStyle()
          .setMediaSession(mediaSession.sessionToken)
          .setShowActionsInCompactView(0, 1, 2),
      ).setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  // ==================== MPV Event Observers ====================

  override fun eventProperty(property: String) {}

  override fun eventProperty(
    property: String,
    value: Long,
  ) {}

  override fun eventProperty(
    property: String,
    value: Boolean,
  ) {
    if (property == "pause") {
      paused = value
      updateMediaSession()
    }
  }

  override fun eventProperty(
    property: String,
    value: String,
  ) {
    when (property) {
      "media-title" -> {
        if (value.isNotBlank()) {
          mediaTitle = value
          updateMediaSession()
        }
      }
      "metadata/artist" -> {
        mediaArtist = value
        updateMediaSession()
      }
    }
  }

  override fun eventProperty(
    property: String,
    value: Double,
  ) {
    // 不再通过 time-pos 驱动更新（见 onCreate 的 1Hz 轮询）
  }

  override fun eventProperty(
    property: String,
    value: MPVNode,
  ) {}

  override fun event(eventId: Int, data: MPVNode) {
    if (eventId == MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN) {
      Log.d(TAG, "MPV shutdown event received, stopping service")
      stopSelf()
    }
  }

  override fun onDestroy() {
    try {
      Log.d(TAG, "Service destroyed")

      isServiceRunning = false

      // 停止 1Hz 位置轮询及整个服务作用域
      positionUpdateJob?.cancel()
      serviceScope.cancel()
      lastMetadataSignature = null

      // Remove MPV observer safely
      try {
        MPVLib.removeObserver(this)
      } catch (e: Exception) {
        Log.e(TAG, "Error removing MPV observer", e)
      }
      
      // Stop foreground and remove notification explicitly
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
          @Suppress("DEPRECATION")
          stopForeground(true)
        }
      } catch (e: Exception) {
        Log.e(TAG, "Error stopping foreground", e)
      }
      
      // Cancel notification explicitly to ensure cleanup
      try {
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
      } catch (e: Exception) {
        Log.e(TAG, "Error canceling notification", e)
      }
      
      // Release media session
      try {
        mediaSession.isActive = false
        mediaSession.release()
      } catch (e: Exception) {
        Log.e(TAG, "Error releasing media session", e)
      }
      
      // Clear thumbnail to prevent memory leak
      thumbnail = null
      
      Log.d(TAG, "Service cleanup completed")
      super.onDestroy()
    } catch (e: Exception) {
      Log.e(TAG, "Error in onDestroy", e)
      super.onDestroy()
    }
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    Log.d(TAG, "Task removed - killing playback and cleaning up service")
    try {
      // Kill MPV playback immediately when task is removed
      try {
        MPVLib.command("quit")
        Log.d(TAG, "MPV quit command sent")
      } catch (e: Exception) {
        Log.e(TAG, "Error sending quit command to MPV", e)
      }
      
      // Stop foreground and remove notification when task is removed
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
          @Suppress("DEPRECATION")
          stopForeground(true)
        }
      } catch (e: Exception) {
        Log.e(TAG, "Error stopping foreground in onTaskRemoved", e)
      }
      
      // Cancel notification explicitly
      try {
        val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
      } catch (e: Exception) {
        Log.e(TAG, "Error canceling notification in onTaskRemoved", e)
      }
      
      // Clear thumbnail
      thumbnail = null
      
      // Stop the service which will trigger cleanup
      stopSelf()
      
      // Force kill the process to ensure everything stops
      android.os.Process.killProcess(android.os.Process.myPid())
    } catch (e: Exception) {
      Log.e(TAG, "Error in onTaskRemoved", e)
      // Force kill even if there's an error
      android.os.Process.killProcess(android.os.Process.myPid())
    }
    super.onTaskRemoved(rootIntent)
  }
}
