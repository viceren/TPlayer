package com.viceren.tplayer.ui.browser.networkstreaming.proxy

import android.util.Log
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.viceren.tplayer.domain.network.NetworkConnection
import org.apache.commons.net.ftp.FTPClient
import java.io.Closeable
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * SMB / FTP 会话池（#34 第一部分）。
 *
 * 背景：原先 [com.viceren.tplayer.ui.browser.networkstreaming.proxy.NetworkStreamingProxy]
 * 的 SMB seek 每次请求都新建 SMBClient → TCP 连接 → NTLM/协商 → session setup →
 * connectShare，一次 seek 要做完整握手；mpv 拖动进度条时每秒数次 seek，
 * NAS 侧会看到密集的 401/认证风暴，这也是 seek 卡顿的主因。
 *
 * 现在按 connectionId 缓存已认证会话，seek 只在既有 session 上 openFile。
 * 池自身持有 LFU + 空闲超时：会话数有上限、最久未用者优先淘汰。
 *
 * 线程模型：NanoHTTPD 每次请求一个工作线程，全部读写走 [acquire] / [withSession]
 * 的锁保护；单会话同一时刻只服务一个请求（mpv 对同一 URL 的请求本就有序）。
 */
object NetworkSessionPool {
  private const val TAG = "NetworkSessionPool"

  /** 单池最大并发会话数（超出后按 LFU 淘汰最冷者） */
  internal const val MAX_ENTRIES = 4

  /** 空闲超过该时长即回收（保守：播放暂停 10min 以内不会被误杀） */
  internal const val IDLE_TTL_MS = 10 * 60 * 1000L

  // ==================== 淘汰策略（纯逻辑，可单测） ====================

  /**
   * 池条目的可观测快照：淘汰决策只需要这三个字段。
   *
   * 被测对象是**策略**而非 IO——真实会话句柄需要 SMBClient/FTPClient，
   * JVM 单测里无法构造；把决策依据抽象成这 3 个字段后即可完整覆盖
   * LFU/上限/TTL 三条路径。
   */
  internal data class PoolEntrySnapshot(
    val key: Long,
    val lastUsedMs: Long,
    val useCount: Long,
  )

  /**
   * 选出"最该淘汰"的条目：使用次数最少的优先；次数相同时最近最少用的优先。
   *
   * 两者都相同则返回 key 最小者——保证**确定性**（同输入必同输出），
   * 避免淘汰行为随迭代顺序漂移而难以复现。
   */
  internal fun selectEvictionTarget(entries: Collection<PoolEntrySnapshot>): Long? =
    entries
      .minWithOrNull(
        compareBy<PoolEntrySnapshot> { it.useCount }
          .thenBy { it.lastUsedMs }
          .thenBy { it.key },
      )?.key

  /** 在 [nowMs] 时刻已空闲超时的条目 key（供 sweeper 批量回收）。 */
  internal fun selectIdleKeys(
    entries: Collection<PoolEntrySnapshot>,
    nowMs: Long,
    idleTtlMs: Long = IDLE_TTL_MS,
  ): List<Long> =
    entries
      .filter { nowMs - it.lastUsedMs > idleTtlMs }
      .map { it.key }
      .sorted()

  /**
   * 单个 SMB 会话句柄。代理用 [diskShare] 拿 share，读失败时调 [invalidateShare]
   * 触发下次重连；池负责最终 close。
   */
  class SmbSessionHolder(
    val client: SMBClient,
    val connection: com.hierynomus.smbj.connection.Connection,
    val session: Session,
  ) : Closeable {
    /** share 连接可能因对端回收而断开；置 null 后下次 [diskShare] 会重连 */
    @Volatile
    var share: DiskShare? = null

    fun diskShare(shareName: String): DiskShare {
      val existing = share
      if (existing != null) return existing
      val connected = session.connectShare(shareName) as DiskShare
      share = connected
      return connected
    }

    fun invalidateShare() {
      runCatching { share?.close() }
      share = null
    }

    override fun close() {
      runCatching { share?.close() }
      runCatching { session.close() }
      runCatching { connection.close() }
      runCatching { client.close() }
    }
  }

  /** 单个 FTP 会话句柄：长连接 + setRestartOffset 实现 seek */
  class FtpSessionHolder(val client: FTPClient) : Closeable {
    @Volatile
    var closed = false

    override fun close() {
      if (closed) return
      closed = true
      runCatching {
        if (client.isConnected) {
          client.logout()
          client.disconnect()
        }
      }
    }
  }

  private data class Entry(
    val key: Long,
    val smb: SmbSessionHolder?,
    val ftp: FtpSessionHolder?,
    /** 最近一次被使用的时间戳（LFU/LRU 都用它） */
    @Volatile var lastUsed: Long,
    /** 累计使用次数，用于兜底的同温比较 */
    @Volatile var useCount: Long,
  ) : Closeable {
    override fun close() {
      runCatching { smb?.close() }
      runCatching { ftp?.close() }
    }
  }

  private val entries = ConcurrentHashMap<Long, Entry>()
  private val lock = ReentrantLock()

  // ==================== 内部条目 ====================

  /** 关闭全部会话：App 退出/播放结束时调用 */
  fun clearAll() {
    lock.withLock {
      entries.values.forEach { runCatching { it.close() } }
      entries.clear()
    }
  }

  /** 从池中移除指定连接（设置页删除连接时调用） */
  fun evict(connectionId: Long) {
    lock.withLock {
      entries.remove(connectionId)?.let { runCatching { it.close() } }
    }
  }

  /**
   * 获取（或创建）SMB 会话。创建失败返回 null，调用方应回退到旧的
   * "每次新建" 路径而不是直接失败。
   */
  fun smbSession(connection: NetworkConnection, shareName: String): SmbSessionHolder {
    val cached = lock.withLock {
      entries[connection.id]?.smb?.also { touch(connection.id) }
    }
    if (cached != null) return cached

    return lock.withLock {
      // double-check：等锁期间可能已被其他线程创建
      entries[connection.id]?.smb?.also { touch(connection.id) }?.let { return@withLock it }
      if (entries.size >= MAX_ENTRIES) coldestEntry()?.let { evictLocked(it) }
      val holder = createSmb(connection, shareName)
      if (holder == null) {
        // 连接失败：清掉同 id 的旧条目避免脏缓存
        entries.remove(connection.id)
        null
      } else {
        entries[connection.id] = Entry(connection.id, holder, null, System.currentTimeMillis(), 1)
        holder
      }
    } ?: error("SMB session unavailable for ${connection.id}")
  }

  /** 获取（或创建）FTP 会话 */
  fun ftpSession(connection: NetworkConnection): FtpSessionHolder {
    val cached = lock.withLock {
      entries[connection.id]?.ftp?.also { touch(connection.id) }
    }
    // 池里的会话可能已被对端关闭（超时/服务端回收）：失效则剔除并重建，
    // 否则调用方拿到死连接会在第一次 read 时才失败。
    if (cached != null) {
      if (cached.client.isConnected) return cached
      lock.withLock { evictLocked(connection.id) }
    }

    return lock.withLock {
      entries[connection.id]?.ftp?.also { touch(connection.id) }?.let { return@withLock it }
      if (entries.size >= MAX_ENTRIES) coldestEntry()?.let { evictLocked(it) }
      val holder = createFtp(connection)
      if (holder == null) {
        entries.remove(connection.id)
        null
      } else {
        val existing = entries[connection.id]
        entries[connection.id] =
          if (existing != null) {
            existing.copy(ftp = holder, lastUsed = System.currentTimeMillis())
          } else {
            Entry(connection.id, null, holder, System.currentTimeMillis(), 1)
          }
        holder
      }
    } ?: error("FTP session unavailable for ${connection.id}")
  }

  private fun touch(key: Long) {
    entries[key]?.let {
      it.lastUsed = System.currentTimeMillis()
      it.useCount++
    }
  }

  /** 持锁调用：选出最该淘汰的条目。委托 [selectEvictionTarget] 保证策略单一真相源。 */
  private fun coldestEntry(): Long? =
    selectEvictionTarget(
      entries.values.map { PoolEntrySnapshot(it.key, it.lastUsed, it.useCount) },
    )

  /** 持锁调用：移除并关闭指定会话 */
  private fun evictLocked(key: Long) {
    entries.remove(key)?.let { runCatching { it.close() } }
  }

  private fun createSmb(connection: NetworkConnection, shareName: String): SmbSessionHolder? = try {
    val smbConfig = SmbConfig.builder()
      .withTimeout(120000, TimeUnit.MILLISECONDS)
      .withSoTimeout(120000, TimeUnit.MILLISECONDS)
      .withReadTimeout(120000, TimeUnit.MILLISECONDS)
      .build()
    val client = SMBClient(smbConfig)
    val conn = client.connect(connection.host, connection.port)
    val auth =
      if (connection.isAnonymous) {
        AuthenticationContext.anonymous()
      } else {
        AuthenticationContext(connection.username, connection.password.toCharArray(), null)
      }
    val session = conn.authenticate(auth)
    val holder = SmbSessionHolder(client, conn, session)
    holder.share = session.connectShare(shareName) as DiskShare
    holder
  } catch (e: Exception) {
    Log.w(TAG, "create SMB session failed for ${connection.id}: ${e.message}")
    null
  }

  private fun createFtp(connection: NetworkConnection): FtpSessionHolder? = try {
    val client = FTPClient()
    client.connect(connection.host, connection.port)
    val ok =
      if (connection.isAnonymous) client.login("anonymous", "") else client.login(connection.username, connection.password)
    if (!ok) {
      runCatching { client.disconnect() }
      return null
    }
    // 二进制模式 + 被动模式：播放器按字节偏移读，文本模式会损坏数据
    client.setFileType(FTPClient.BINARY_FILE_TYPE)
    client.enterLocalPassiveMode()
    FtpSessionHolder(client)
  } catch (e: Exception) {
    Log.w(TAG, "create FTP session failed for ${connection.id}: ${e.message}")
    null
  }

  /** 周期性清理空闲会话：由代理的 sweeper 线程调用。判定委托 [selectIdleKeys]。 */
  fun sweepIdle(nowMs: Long = System.currentTimeMillis()) {
    lock.withLock {
      val idleKeys =
        selectIdleKeys(
          entries.values.map { PoolEntrySnapshot(it.key, it.lastUsed, it.useCount) },
          nowMs,
        ).toSet()
      if (idleKeys.isNotEmpty()) {
        entries.entries.removeAll { (key, entry) ->
          if (key in idleKeys) {
            runCatching { entry.close() }
            Log.d(TAG, "recycled idle session: $key")
            true
          } else {
            false
          }
        }
      }
    }
  }
}
