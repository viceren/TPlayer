package com.viceren.tplayer.ui.player

import android.app.Activity
import android.util.Log
import android.widget.Toast
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.viceren.tplayer.preferences.PlayerPreferences
import `is`.xyz.mpv.MPVLib
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.lang.ref.WeakReference

/**
 * Cast Manager for Chromecast / media-route devices.
 *
 * Note: This wires up basic MediaRouter discovery and exposes a dialog entry point.
 * Full remote playback requires the Google Cast SDK or a custom MediaRouteProvider;
 * that part is intentionally left as a placeholder.
 */
class CastManager : KoinComponent {
  private val playerPreferences: PlayerPreferences by inject()

  private var activityRef: WeakReference<Activity>? = null
  private var callback: MediaRouter.Callback? = null

  private val activity: Activity?
    get() = activityRef?.get()?.takeIf { !it.isFinishing }

  private val mediaRouter: MediaRouter?
    get() = activity?.let { MediaRouter.getInstance(it) }

  private val routeSelector: MediaRouteSelector by lazy {
    MediaRouteSelector.Builder()
      .addControlCategory(androidx.mediarouter.media.MediaControlIntent.CATEGORY_LIVE_AUDIO)
      .addControlCategory(androidx.mediarouter.media.MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)
      .build()
  }

  fun attach(activity: Activity) {
    activityRef = WeakReference(activity)
  }

  fun startDiscovery() {
    if (!playerPreferences.castEnabled.get()) {
      Log.d("CastManager", "Cast disabled, skip discovery")
      return
    }
    val router = mediaRouter ?: return
    if (callback == null) {
      callback = object : MediaRouter.Callback() {
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo) {
          Log.d("CastManager", "Route selected: ${route.name}")
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
          Log.d("CastManager", "Route unselected: ${route.name}, reason=$reason")
        }
      }
    }
    router.addCallback(routeSelector, callback!!, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
    Log.d("CastManager", "Started Cast discovery")
  }

  fun stopDiscovery() {
    callback?.let { mediaRouter?.removeCallback(it) }
    callback = null
  }

  fun showCastDialog() {
    val activity = activity
    if (activity == null) return
    if (!playerPreferences.castEnabled.get()) {
      Toast.makeText(activity, "投屏已在设置中禁用", Toast.LENGTH_SHORT).show()
      return
    }
    // Trigger route discovery so the system picker has fresh results.
    startDiscovery()
    Toast.makeText(
      activity,
      "请使用系统的投屏 / 屏幕镜像选择器选择设备",
      Toast.LENGTH_SHORT,
    ).show()
  }

  fun isCasting(): Boolean {
    val router = mediaRouter ?: return false
    return router.selectedRoute != router.defaultRoute
  }

  fun castCurrentVideo() {
    val activity = activity ?: return
    val path = MPVLib.getPropertyString("path")
    if (path.isNullOrBlank()) return
    // Placeholder: real remote playback needs Google Cast SDK integration.
    Log.d("CastManager", "castCurrentVideo requested for: $path")
    Toast.makeText(activity, "投屏需要集成 Google Cast SDK", Toast.LENGTH_SHORT).show()
  }

  fun stopCasting() {
    mediaRouter?.let { router ->
      val selected = router.selectedRoute
      if (selected != null && selected != router.defaultRoute) {
        router.selectRoute(router.defaultRoute)
      }
    }
  }

  fun release() {
    stopDiscovery()
    activityRef = null
  }
}
