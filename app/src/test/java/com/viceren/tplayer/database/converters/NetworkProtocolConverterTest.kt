package com.viceren.tplayer.database.converters

import com.viceren.tplayer.domain.network.NetworkProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * NetworkProtocolConverter 单测。
 *
 * 覆盖：三个协议往返、未知协议名/空值不再抛异常（读取即崩的修复）。
 */
class NetworkProtocolConverterTest {
  private val converter = NetworkProtocolConverter()

  @Test
  fun `round trip for all protocols`() {
    NetworkProtocol.entries.forEach { protocol ->
      val stored = converter.fromNetworkProtocol(protocol)
      assertEquals(protocol, converter.toNetworkProtocol(stored))
    }
  }

  @Test
  fun `unknown protocol falls back to SMB instead of crashing`() {
    assertEquals(NetworkProtocol.SMB, converter.toNetworkProtocol("GOPHER"))
    assertEquals(NetworkProtocol.SMB, converter.toNetworkProtocol("smb"))
  }

  @Test
  fun `null or blank falls back to SMB`() {
    assertEquals(NetworkProtocol.SMB, converter.toNetworkProtocol(null))
    assertEquals(NetworkProtocol.SMB, converter.toNetworkProtocol(""))
    assertEquals(NetworkProtocol.SMB, converter.toNetworkProtocol("  "))
  }

  @Test
  fun `fromNetworkProtocol writes enum name`() {
    assertEquals("WEBDAV", converter.fromNetworkProtocol(NetworkProtocol.WEBDAV))
  }
}