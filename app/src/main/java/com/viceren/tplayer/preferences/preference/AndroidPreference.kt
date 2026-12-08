package com.viceren.tplayer.preferences.preference

import android.content.SharedPreferences
import android.content.SharedPreferences.Editor
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

sealed class AndroidPreference<T>(
  private val preferences: SharedPreferences,
  private val keyFlow: Flow<String?>,
  private val scope: CoroutineScope,
  private val key: String,
  private val defaultValue: T,
) : Preference<T> {
  abstract fun read(
    preferences: SharedPreferences,
    key: String,
    defaultValue: T,
  ): T

  abstract fun write(
    key: String,
    value: T,
  ): Editor.() -> Unit

  override fun key(): String = key

  override fun get(): T =
    try {
      read(preferences, key, defaultValue)
    } catch (_: ClassCastException) {
      delete()
      defaultValue
    }

  override fun set(value: T) {
    preferences.edit(action = write(key, value))
  }

  override fun isSet(): Boolean = preferences.contains(key)

  override fun delete() {
    preferences.edit {
      remove(key)
    }
  }

  override fun defaultValue(): T = defaultValue

  override fun changes(): Flow<T> =
    keyFlow
      .filter { it == key || it == null }
      .onStart { emit("ignition") }
      .map { get() }
      .conflate()

  override fun stateIn(scope: CoroutineScope): StateFlow<T> = changes().stateIn(scope, SharingStarted.Eagerly, get())

  /**
   * 共享 StateFlow（#17）：每个偏好实例只构建一次，全部订阅者（屏幕上每张
   * 卡片）共用；订阅者全部退出 5s 后释放上游，重新订阅时以当前值启动。
   */
  private val sharedState: StateFlow<T> by lazy {
    changes().stateIn(scope, SharingStarted.WhileSubscribed(5_000), get())
  }

  override fun sharedStateFlow(): StateFlow<T> = sharedState

  class StringPrimitive(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: String,
  ) : AndroidPreference<String>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: String,
    ): String = preferences.getString(key, defaultValue) ?: defaultValue

    override fun write(
      key: String,
      value: String,
    ): Editor.() -> Unit =
      {
        putString(key, value)
      }
  }

  class LongPrimitive(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: Long,
  ) : AndroidPreference<Long>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: Long,
    ): Long = preferences.getLong(key, defaultValue)

    override fun write(
      key: String,
      value: Long,
    ): Editor.() -> Unit =
      {
        putLong(key, value)
      }
  }

  class IntPrimitive(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: Int,
  ) : AndroidPreference<Int>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: Int,
    ): Int = preferences.getInt(key, defaultValue)

    override fun write(
      key: String,
      value: Int,
    ): Editor.() -> Unit =
      {
        putInt(key, value)
      }
  }

  class FloatPrimitive(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: Float,
  ) : AndroidPreference<Float>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: Float,
    ): Float = preferences.getFloat(key, defaultValue)

    override fun write(
      key: String,
      value: Float,
    ): Editor.() -> Unit =
      {
        putFloat(key, value)
      }
  }

  class BooleanPrimitive(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: Boolean,
  ) : AndroidPreference<Boolean>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: Boolean,
    ): Boolean = preferences.getBoolean(key, defaultValue)

    override fun write(
      key: String,
      value: Boolean,
    ): Editor.() -> Unit =
      {
        putBoolean(key, value)
      }
  }

  class StringSetPrimitive(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: Set<String>,
  ) : AndroidPreference<Set<String>>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: Set<String>,
    ): Set<String> = preferences.getStringSet(key, defaultValue) ?: defaultValue

    override fun write(
      key: String,
      value: Set<String>,
    ): Editor.() -> Unit =
      {
        putStringSet(key, value)
      }
  }

  class Object<T>(
    preferences: SharedPreferences,
    keyFlow: Flow<String?>,
    scope: CoroutineScope,
    key: String,
    defaultValue: T,
    val serializer: (T) -> String,
    val deserializer: (String) -> T,
  ) : AndroidPreference<T>(preferences, keyFlow, scope, key, defaultValue) {
    override fun read(
      preferences: SharedPreferences,
      key: String,
      defaultValue: T,
    ): T =
      try {
        preferences.getString(key, null)?.let(deserializer) ?: defaultValue
      } catch (_: Exception) {
        defaultValue
      }

    override fun write(
      key: String,
      value: T,
    ): Editor.() -> Unit =
      {
        putString(key, serializer(value))
      }
  }
}
