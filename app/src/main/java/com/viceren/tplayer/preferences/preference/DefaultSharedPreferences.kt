package com.viceren.tplayer.preferences.preference

import android.content.Context
import android.content.SharedPreferences

/**
 * 默认 SharedPreferences（#37 依赖治理）。
 *
 * 替代已归档的 `androidx.preference:preference-ktx`——全工程对该库的唯一用法
 * 就是 `PreferenceManager.getDefaultSharedPreferences(context)`，其实现等价于
 * 下面两行：
 *
 * ```
 * PreferenceManager.getDefaultSharedPreferencesName(context) == context.packageName + "_preferences"
 * getDefaultSharedPreferences(context) == getSharedPreferences(name, MODE_PRIVATE)
 * ```
 *
 * 文件名与访问模式保持不变，因此升级后用户既有偏好数据零迁移；
 * 同时移除 lint 基线与该库 `@string/copy` 资源冲突的两条存量告警。
 */
fun defaultSharedPreferences(context: Context): SharedPreferences =
  context.getSharedPreferences(
    "${context.packageName}_preferences",
    Context.MODE_PRIVATE,
  )