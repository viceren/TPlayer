package com.viceren.tplayer.ui.browser.networkstreaming.clients

import com.viceren.tplayer.domain.network.NetworkConnection
import com.viceren.tplayer.domain.network.NetworkProtocol

object NetworkClientFactory {
  fun createClient(connection: NetworkConnection): NetworkClient =
    when (connection.protocol) {
      NetworkProtocol.SMB -> SmbClient(connection)
      NetworkProtocol.FTP -> FtpClient(connection)
      NetworkProtocol.WEBDAV -> WebDavClient(connection)
    }
}
