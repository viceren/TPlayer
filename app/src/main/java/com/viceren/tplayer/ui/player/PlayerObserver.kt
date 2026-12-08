package com.viceren.tplayer.ui.player

import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode

class PlayerObserver(
  private val activity: PlayerActivity,
) : MPVLib.EventObserver {
  override fun eventProperty(property: String) {
    if (activity.player.isExiting) return
    activity.runOnUiThread { activity.onObserverEvent(property) }
  }

  override fun eventProperty(
    property: String,
    value: Long,
  ) {
    if (activity.player.isExiting) return
    activity.runOnUiThread { activity.onObserverEvent(property, value) }
  }

  override fun eventProperty(
    property: String,
    value: Boolean,
  ) {
    if (activity.player.isExiting) return
    activity.runOnUiThread { activity.onObserverEvent(property, value) }
  }

  override fun eventProperty(
    property: String,
    value: String,
  ) {
    if (activity.player.isExiting) return
    activity.runOnUiThread { activity.onObserverEvent(property, value) }
  }

  override fun eventProperty(
    property: String,
    value: Double,
  ) {
    if (activity.player.isExiting) return
    activity.runOnUiThread { activity.onObserverEvent(property, value) }
  }

  @Suppress("EmptyFunctionBlock")
  override fun eventProperty(
    property: String,
    value: MPVNode,
  ) {
    if (activity.player.isExiting) return
    activity.runOnUiThread { activity.onObserverEvent(property, value) }
  }

  override fun event(eventId: Int, data: MPVNode) {
    // #44 根因修复：isExiting 守卫原先无条件拦截所有事件，形成自锁死——
    // 它是 cleanupMPV 里置 true、唯一由 PLAYBACK_RESTART 置回 false 的，
    // 而 PLAYBACK_RESTART 本身又被同一个守卫拦下，导致一旦退出流程与
    // 首次加载交叠，FILE_LOADED/PLAYBACK_RESTART 双双丢失且永不复位。
    // 修复：PLAYBACK_RESTART 作为"退出态反转"的信号必须放行。
    if (activity.player.isExiting && eventId != MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART) return
    activity.runOnUiThread { activity.event(eventId) }
  }
}
