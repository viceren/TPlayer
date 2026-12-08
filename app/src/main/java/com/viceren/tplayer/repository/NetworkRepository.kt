package com.viceren.tplayer.repository

import com.viceren.tplayer.database.dao.NetworkConnectionDao
import com.viceren.tplayer.domain.network.ConnectionStatus
import com.viceren.tplayer.domain.network.NetworkConnection
import com.viceren.tplayer.domain.network.NetworkFile
import com.viceren.tplayer.ui.browser.networkstreaming.clients.NetworkClient
import com.viceren.tplayer.ui.browser.networkstreaming.clients.NetworkClientFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Repository for managing network connections and file browsing
 */
class NetworkRepository(
  private val dao: NetworkConnectionDao,
) {
  // Active network clients（并发访问：多个 viewModelScope/IO 线程与 Binder 线程池）
  private val activeClients = ConcurrentHashMap<Long, NetworkClient>()

  /**
   * 应用级作用域：ViewModel.onCleared() 时 viewModelScope 已被取消，
   * 在其中 launch 的清理协程不会执行，断开全部连接必须放在这里。
   */
  private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  // Connection statuses
  private val _connectionStatuses = MutableStateFlow<Map<Long, ConnectionStatus>>(emptyMap())
  val connectionStatuses: StateFlow<Map<Long, ConnectionStatus>> = _connectionStatuses.asStateFlow()

  /**
   * Get all saved connections as a Flow
   *
   * distinctUntilChanged（#19）：Room 的同值刷新（如仅时间戳变化的 UPDATE）
   * 原样透传会让“网络连接”页每次都重组整表（含口令对象）。
   */
  fun getAllConnections(): Flow<List<NetworkConnection>> = dao.getAllConnections().distinctUntilChanged()

  /**
   * Get connections that should auto-connect on launch
   */
  suspend fun getAutoConnectConnections(): List<NetworkConnection> = dao.getAutoConnectConnections()

  /**
   * Get a connection by ID
   */
  suspend fun getConnectionById(id: Long): NetworkConnection? = dao.getConnectionById(id)

  /**
   * Add a new connection
   */
  suspend fun addConnection(connection: NetworkConnection): Long = dao.insert(connection)

  /**
   * Update an existing connection
   */
  suspend fun updateConnection(connection: NetworkConnection) {
    dao.update(connection)
    // Disconnect and remove cached client if it exists
    // This ensures the next connection uses the updated credentials
    activeClients[connection.id]?.let { client ->
      try {
        client.disconnect()
      } catch (e: Exception) {
        // Ignore errors during cleanup
      }
      activeClients.remove(connection.id)
      // Update status to disconnected
      updateConnectionStatus(
        connection.id,
        ConnectionStatus(
          connectionId = connection.id,
          isConnected = false,
          isConnecting = false,
        ),
      )
    }
  }

  /**
   * Delete a connection
   */
  suspend fun deleteConnection(connection: NetworkConnection) {
    dao.delete(connection)
    // Clean up connection status
    _connectionStatuses.value -= connection.id
    // Disconnect if active
    activeClients[connection.id]?.let { client ->
      try {
        client.disconnect()
      } catch (e: Exception) {
        // Ignore errors during cleanup
      }
      activeClients.remove(connection.id)
    }
  }

  /**
   * Connect to a network share
   */
  suspend fun connect(connection: NetworkConnection): Result<Unit> {
    // Update status to connecting
    updateConnectionStatus(
      connection.id,
      ConnectionStatus(
        connectionId = connection.id,
        isConnecting = true,
      ),
    )

    val client = try {
      NetworkClientFactory.createClient(connection)
    } catch (e: Exception) {
      updateConnectionStatus(
        connection.id,
        ConnectionStatus(
          connectionId = connection.id,
          isConnected = false,
          isConnecting = false,
          error = e.message ?: "连接失败",
        ),
      )
      return Result.failure(e)
    }

    return try {
      // Attempt to connect
      client.connect().onSuccess {
        // Store the active client
        activeClients[connection.id] = client

        // Update last connected time
        dao.updateLastConnected(connection.id, System.currentTimeMillis())

        // Update status to connected
        updateConnectionStatus(
          connection.id,
          ConnectionStatus(
            connectionId = connection.id,
            isConnected = true,
            isConnecting = false,
          ),
        )
      }.onFailure { e ->
        // Update status with error
        updateConnectionStatus(
          connection.id,
          ConnectionStatus(
            connectionId = connection.id,
            isConnected = false,
            isConnecting = false,
            error = e.message ?: "连接失败",
          ),
        )
        // 失败路径必须断开已创建的客户端：SMB 可能已建立 TCP/会话、
        // Sardine 已建 OkHttpClient，不关闭会随每次失败尝试与网络抖动
        // 持续泄漏连接（Wi-Fi 反复重试后连接表耗尽）。
        runCatching { client.disconnect() }
        throw e
      }
      Result.success(Unit)
    } catch (e: Exception) {
      // connect() 直接抛异常（未走 onFailure，如超时）时同样关闭客户端
      runCatching { client.disconnect() }
      updateConnectionStatus(
        connection.id,
        ConnectionStatus(
          connectionId = connection.id,
          isConnected = false,
          isConnecting = false,
          error = e.message ?: "连接失败",
        ),
      )
      Result.failure(e)
    }
  }

  /**
   * Disconnect from a network share
   */
  suspend fun disconnect(connection: NetworkConnection): Result<Unit> =
    try {
      // Get and disconnect the client
      activeClients[connection.id]?.let { client ->
        client.disconnect()
        activeClients.remove(connection.id)
      }

      // Update status to disconnected
      updateConnectionStatus(
        connection.id,
        ConnectionStatus(
          connectionId = connection.id,
          isConnected = false,
          isConnecting = false,
        ),
      )
      Result.success(Unit)
    } catch (e: Exception) {
      // Even if disconnect fails, update status
      updateConnectionStatus(
        connection.id,
        ConnectionStatus(
          connectionId = connection.id,
          isConnected = false,
          isConnecting = false,
          error = e.message,
        ),
      )
      Result.failure(e)
    }

  /**
   * List files in a directory on a network share
   */
  suspend fun listFiles(
    connection: NetworkConnection,
    path: String,
  ): Result<List<NetworkFile>> =
    try {
      // Always fetch the latest connection from database to ensure we have current credentials
      val latestConnection = dao.getConnectionById(connection.id) ?: connection

      // Check if we have an active client
      val existingClient = activeClients[connection.id]

      // If no client exists, or if connection details have changed, create a new one
      val client = if (existingClient == null) {
        // Create new client with latest connection settings
        NetworkClientFactory.createClient(latestConnection).also { newClient ->
          try {
            newClient.connect().getOrThrow()
            activeClients[connection.id] = newClient
          } catch (e: Exception) {
            // 新建客户端连接失败：先断开再抛出，避免泄漏控制连接/会话
            runCatching { newClient.disconnect() }
            throw e
          }
        }
      } else {
        existingClient
      }

      // List files
      client.listFiles(path)
    } catch (e: Exception) {
      Result.failure(e)
    }

  /**
   * Get an active client for a connection
   */
  fun getActiveClient(connectionId: Long): NetworkClient? = activeClients[connectionId]

  /**
   * Check if a connection is active
   */
  fun isConnected(connectionId: Long): Boolean = activeClients.containsKey(connectionId)

  /**
   * Disconnect all active connections
   */
  suspend fun disconnectAll() {
    activeClients.values.forEach { client ->
      try {
        client.disconnect()
      } catch (e: Exception) {
        // Ignore errors during cleanup
      }
    }
    activeClients.clear()
    _connectionStatuses.value = emptyMap()
  }

  /**
   * 在应用级作用域中断开全部连接。
   *
   * 供 ViewModel.onCleared() 调用：此时 viewModelScope 已被取消，
   * 在其中 launch 的协程会被立即取消、静默不执行（连接因此永不释放）。
   */
  fun disconnectAllAsync() {
    repositoryScope.launch { disconnectAll() }
  }

  private fun updateConnectionStatus(
    connectionId: Long,
    status: ConnectionStatus,
  ) {
    _connectionStatuses.value += (connectionId to status)
  }
}
