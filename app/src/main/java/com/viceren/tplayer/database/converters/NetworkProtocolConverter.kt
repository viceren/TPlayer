package com.viceren.tplayer.database.converters

import androidx.room.TypeConverter
import com.viceren.tplayer.domain.network.NetworkProtocol

/**
 * Type converter for NetworkProtocol enum
 */
class NetworkProtocolConverter {
  @TypeConverter
  fun fromNetworkProtocol(protocol: NetworkProtocol): String = protocol.name

  /**
   * 读取路径容错：旧库/损坏数据里可能出现未知协议名（或空值），
   * 原先 NetworkProtocol.valueOf 会直接抛异常导致整库读取崩溃。
   * 回退到 SMB（与 SettingsManager.readNetworkConnection 的默认策略一致）。
   */
  @TypeConverter
  fun toNetworkProtocol(value: String?): NetworkProtocol {
    if (value.isNullOrBlank()) return NetworkProtocol.SMB
    return runCatching { NetworkProtocol.valueOf(value) }.getOrDefault(NetworkProtocol.SMB)
  }
}