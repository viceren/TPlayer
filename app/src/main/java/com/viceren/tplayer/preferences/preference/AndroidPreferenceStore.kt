package com.viceren.tplayer.preferences.preference

import android.content.Context
import android.content.SharedPreferences
import com.viceren.tplayer.preferences.preference.AndroidPreference.BooleanPrimitive
import com.viceren.tplayer.preferences.preference.AndroidPreference.FloatPrimitive
import com.viceren.tplayer.preferences.preference.AndroidPreference.IntPrimitive
import com.viceren.tplayer.preferences.preference.AndroidPreference.LongPrimitive
import com.viceren.tplayer.preferences.preference.AndroidPreference.Object
import com.viceren.tplayer.preferences.preference.AndroidPreference.StringPrimitive
import com.viceren.tplayer.preferences.preference.AndroidPreference.StringSetPrimitive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.shareIn

class AndroidPreferenceStore(
  context: Context,
  // #37：替代 androidx.preference（已归档）。文件名/模式保持完全一致，
  // 用户既有偏好数据无需迁移。
  private val sharedPreferences: SharedPreferences = defaultSharedPreferences(context),
) : PreferenceStore {
  /** 进程级作用域：偏好共享流的宿主（store 本身是 Koin 单例，与进程同寿命） */
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  /**
   * key 变更流：shareIn 之后整个进程只注册一个 SharedPreferences 监听器（#17）。
   *
   * 原先每个 `collectAsState()` 订阅都从同一个 callbackFlow 重新收集，
   * 每次收集都会 register/unregister 一个监听器——卡片列表滚动一次就是上百个
   * 监听器的反复注册/注销。现在上游全局共享，订阅数不再影响监听器数量。
   */
  private val keyFlow: SharedFlow<String?> =
    sharedPreferences.keyFlow.shareIn(scope, SharingStarted.Eagerly, replay = 0)

  override fun getString(
    key: String,
    defaultValue: String,
  ): Preference<String> = StringPrimitive(sharedPreferences, keyFlow, scope, key, defaultValue)

  override fun getLong(
    key: String,
    defaultValue: Long,
  ): Preference<Long> = LongPrimitive(sharedPreferences, keyFlow, scope, key, defaultValue)

  override fun getInt(
    key: String,
    defaultValue: Int,
  ): Preference<Int> = IntPrimitive(sharedPreferences, keyFlow, scope, key, defaultValue)

  override fun getFloat(
    key: String,
    defaultValue: Float,
  ): Preference<Float> = FloatPrimitive(sharedPreferences, keyFlow, scope, key, defaultValue)

  override fun getBoolean(
    key: String,
    defaultValue: Boolean,
  ): Preference<Boolean> = BooleanPrimitive(sharedPreferences, keyFlow, scope, key, defaultValue)

  override fun getStringSet(
    key: String,
    defaultValue: Set<String>,
  ): Preference<Set<String>> = StringSetPrimitive(sharedPreferences, keyFlow, scope, key, defaultValue)

  override fun <T> getObject(
    key: String,
    defaultValue: T,
    serializer: (T) -> String,
    deserializer: (String) -> T,
  ): Preference<T> =
    Object(
      preferences = sharedPreferences,
      keyFlow = keyFlow,
      scope = scope,
      key = key,
      defaultValue = defaultValue,
      serializer = serializer,
      deserializer = deserializer,
    )

  override fun getAll(): Map<String, *> = sharedPreferences.all ?: emptyMap<String, Any>()
}

private val SharedPreferences.keyFlow
  get() =
    callbackFlow {
      val listener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key: String? ->
          trySend(
            key,
          )
        }
      registerOnSharedPreferenceChangeListener(listener)
      awaitClose {
        unregisterOnSharedPreferenceChangeListener(listener)
      }
    }
