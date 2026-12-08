package com.viceren.tplayer.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.viceren.tplayer.database.entities.RecentlyPlayedEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentlyPlayedDao {
  /**
   * 插入或合并“最近播放”记录（#19 仓库层小项）。
   *
   * 读-改-写整体在事务内完成：原实现在仓库层先查再插，同一文件被快速连续
   * 播放两次时会双查双插，产生重复历史行。合并规则与原先一致：
   * - 保留原始 launchSource / playlistId
   * - 新值 > 0 才覆盖已有元数据（时长/尺寸/分辨率）
   * - 标题采纳新值（为空时保留旧值）
   */
  @Transaction
  suspend fun upsertRecentlyPlayed(entity: RecentlyPlayedEntity) {
    val existing = getByFilePath(entity.filePath)
    if (existing != null) {
      insert(
        entity.copy(
          id = existing.id,
          launchSource = existing.launchSource,
          videoTitle = entity.videoTitle ?: existing.videoTitle,
          duration = if (entity.duration > 0) entity.duration else existing.duration,
          fileSize = if (entity.fileSize > 0) entity.fileSize else existing.fileSize,
          width = if (entity.width > 0) entity.width else existing.width,
          height = if (entity.height > 0) entity.height else existing.height,
          playlistId = entity.playlistId ?: existing.playlistId,
        ),
      )
    } else {
      insert(entity)
    }
  }

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(recentlyPlayed: RecentlyPlayedEntity)

  @Query("DELETE FROM RecentlyPlayedEntity WHERE filePath = :filePath")
  suspend fun deleteExistingEntriesForFile(filePath: String)
  
  @Query("SELECT * FROM RecentlyPlayedEntity WHERE filePath = :filePath LIMIT 1")
  suspend fun getByFilePath(filePath: String): RecentlyPlayedEntity?

  @Query("SELECT * FROM RecentlyPlayedEntity ORDER BY timestamp DESC LIMIT 1")
  suspend fun getLastPlayed(): RecentlyPlayedEntity?

  @Query("SELECT * FROM RecentlyPlayedEntity ORDER BY timestamp DESC LIMIT 1")
  fun observeLastPlayed(): Flow<RecentlyPlayedEntity?>

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity 
    WHERE (launchSource IS NULL OR launchSource = '' OR launchSource = 'normal' OR launchSource = 'playlist' OR launchSource = 'video_list')
    AND (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC 
    LIMIT 1
  """,
  )
  suspend fun getLastPlayedForHighlight(): RecentlyPlayedEntity?

  @Query(
    """
    SELECT * FROM RecentlyPlayedEntity 
    WHERE (launchSource IS NULL OR launchSource = '' OR launchSource = 'normal' OR launchSource = 'playlist' OR launchSource = 'video_list')
    AND (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC 
    LIMIT 1
  """,
  )
  fun observeLastPlayedForHighlight(): Flow<RecentlyPlayedEntity?>

  @Query("""
    SELECT * FROM RecentlyPlayedEntity 
    WHERE (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%')) 
    ORDER BY timestamp DESC 
    LIMIT :limit
  """)
  suspend fun getRecentlyPlayed(limit: Int = 10): List<RecentlyPlayedEntity>

  @Query("""
    SELECT * FROM RecentlyPlayedEntity 
    WHERE (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%')) 
    ORDER BY timestamp DESC 
    LIMIT :limit
  """)
  fun observeRecentlyPlayed(limit: Int = 50): Flow<List<RecentlyPlayedEntity>>

  @Query("""
    SELECT * FROM RecentlyPlayedEntity 
    WHERE launchSource = :launchSource
    AND (NOT (filePath LIKE '%.m3u%' OR filePath LIKE '%.m3u8%'))
    ORDER BY timestamp DESC 
    LIMIT :limit
  """)
  suspend fun getRecentlyPlayedBySource(
    launchSource: String,
    limit: Int = 10,
  ): List<RecentlyPlayedEntity>

  @Query("DELETE FROM RecentlyPlayedEntity")
  suspend fun clearAll()

  @Query("DELETE FROM RecentlyPlayedEntity WHERE timestamp < :cutoffTime")
  suspend fun deleteOlderThan(cutoffTime: Long)

  @Query("DELETE FROM RecentlyPlayedEntity WHERE filePath = :filePath")
  suspend fun deleteByFilePath(filePath: String)

  @Query("DELETE FROM RecentlyPlayedEntity WHERE playlistId = :playlistId")
  suspend fun deleteByPlaylistId(playlistId: Int)

  @Query("UPDATE RecentlyPlayedEntity SET filePath = :newPath, fileName = :newFileName WHERE filePath = :oldPath")
  suspend fun updateFilePath(
    oldPath: String,
    newPath: String,
    newFileName: String,
  )

  @Query("UPDATE RecentlyPlayedEntity SET videoTitle = :videoTitle WHERE filePath = :filePath")
  suspend fun updateVideoTitle(
    filePath: String,
    videoTitle: String,
  )

  @Query("UPDATE RecentlyPlayedEntity SET videoTitle = :videoTitle, duration = :duration, fileSize = :fileSize, width = :width, height = :height WHERE filePath = :filePath")
  suspend fun updateVideoMetadata(
    filePath: String,
    videoTitle: String?,
    duration: Long,
    fileSize: Long,
    width: Int,
    height: Int,
  )

  @Query(
    """
    SELECT DISTINCT playlistId, MAX(timestamp) as timestamp
    FROM RecentlyPlayedEntity 
    WHERE playlistId IS NOT NULL
    GROUP BY playlistId
    ORDER BY timestamp DESC
    LIMIT :limit
  """,
  )
  suspend fun getRecentlyPlayedPlaylists(limit: Int = 10): List<RecentlyPlayedPlaylistInfo>

  @Query(
    """
    SELECT DISTINCT playlistId, MAX(timestamp) as timestamp
    FROM RecentlyPlayedEntity 
    WHERE playlistId IS NOT NULL
    GROUP BY playlistId
    ORDER BY timestamp DESC
    LIMIT :limit
  """,
  )
  fun observeRecentlyPlayedPlaylists(limit: Int = 50): Flow<List<RecentlyPlayedPlaylistInfo>>

  data class RecentlyPlayedPlaylistInfo(
    val playlistId: Int,
    val timestamp: Long,
  )

  @Query("SELECT * FROM RecentlyPlayedEntity ORDER BY timestamp DESC")
  suspend fun getAllRecentlyPlayed(): List<RecentlyPlayedEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(items: List<RecentlyPlayedEntity>)
}
