package com.viceren.tplayer.preferences.preference

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface Preference<T> {
  fun key(): String

  fun get(): T

  fun set(value: T)

  fun isSet(): Boolean

  fun delete()

  fun defaultValue(): T

  fun changes(): Flow<T>

  fun stateIn(scope: CoroutineScope): StateFlow<T>

  /**
   * 进程内共享的 StateFlow（#17）。
   *
   * 卡片列表等海量组合场景下，[collectAsState] 不能再让每个 item 各自订阅
   * [changes]——每次订阅都会向 SharedPreferences 注册/注销一个监听器
   * （20 个可见卡片 × 8 个偏好 = 160+ 监听器的反复注册/注销，滚动卡顿的直接
   * 来源）。本实现每个偏好只缓存一个 stateIn 结果，全部订阅者共享一条上游；
   * 上游本身也已在 store 层 shareIn（全进程仅一个 SP 监听器）。
   */
  fun sharedStateFlow(): StateFlow<T>
}

inline fun <reified T> Preference<T>.deleteAndGet(): T {
  delete()
  return get()
}

operator fun <T> Preference<Set<T>>.plusAssign(item: T) {
  set(get() + item)
}

operator fun <T> Preference<Set<T>>.minusAssign(item: T) {
  set(get() - item)
}

@Composable
fun <T> Preference<T>.collectAsState(): State<T> = sharedStateFlow().collectAsState()
