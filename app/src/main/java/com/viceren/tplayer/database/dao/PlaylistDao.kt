package com.viceren.tplayer.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.viceren.tplayer.database.entities.PlaylistEntity
import com.viceren.tplayer.database.entities.PlaylistItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
  // ==================== 组合事务（#19 仓库层小项）====================
  // 原仓库层写法：getMaxPosition -> insert -> getPlaylistById -> updatePlaylist，
  // 四次独立往返、观察者先看到中间态（列表闪烁）、并发添加读到同一个
  // maxPosition 导致 position 重复。改为 DAO 默认方法 + @Transaction 后，
  // 写入与观察者通知都是单次原子提交。

  /** 追加条目（position 在事务内计算）并刷新播放列表 updatedAt */
  @Transaction
  suspend fun appendItems(
    playlistId: Int,
    items: List<Pair<String, String>>,
  ): List<PlaylistItemEntity> {
    val maxPosition = getMaxPosition(playlistId) ?: -1
    val now = System.currentTimeMillis()
    val entities =
      items.mapIndexed { index, (filePath, fileName) ->
        PlaylistItemEntity(
          playlistId = playlistId,
          filePath = filePath,
          fileName = fileName,
          position = maxPosition + 1 + index,
          addedAt = now,
        )
      }
    insertPlaylistItems(entities)
    getPlaylistById(playlistId)?.let { playlist ->
      updatePlaylist(playlist.copy(updatedAt = now))
    }
    return entities
  }

  /** 批量删除条目并刷新 updatedAt */
  @Transaction
  suspend fun deleteItemsAndTouchPlaylist(items: List<PlaylistItemEntity>) {
    if (items.isEmpty()) return
    deletePlaylistItems(items)
    getPlaylistById(items.first().playlistId)?.let { playlist ->
      updatePlaylist(playlist.copy(updatedAt = System.currentTimeMillis()))
    }
  }

  /** 清空条目并刷新 updatedAt */
  @Transaction
  suspend fun clearItemsAndTouchPlaylist(playlistId: Int) {
    deleteAllItemsFromPlaylist(playlistId)
    getPlaylistById(playlistId)?.let { playlist ->
      updatePlaylist(playlist.copy(updatedAt = System.currentTimeMillis()))
    }
  }

  // Playlist operations
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylist(playlist: PlaylistEntity): Long

  @Update
  suspend fun updatePlaylist(playlist: PlaylistEntity)

  @Delete
  suspend fun deletePlaylist(playlist: PlaylistEntity)

  @Query("SELECT * FROM PlaylistEntity ORDER BY updatedAt DESC")
  fun observeAllPlaylists(): Flow<List<PlaylistEntity>>

  @Query("SELECT * FROM PlaylistEntity ORDER BY updatedAt DESC")
  suspend fun getAllPlaylists(): List<PlaylistEntity>

  @Query("SELECT * FROM PlaylistEntity WHERE id = :playlistId")
  suspend fun getPlaylistById(playlistId: Int): PlaylistEntity?

  @Query("SELECT * FROM PlaylistEntity WHERE id = :playlistId")
  fun observePlaylistById(playlistId: Int): Flow<PlaylistEntity?>

  // Playlist item operations
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylistItem(item: PlaylistItemEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylistItems(items: List<PlaylistItemEntity>)

  @Update
  suspend fun updatePlaylistItem(item: PlaylistItemEntity)

  @Delete
  suspend fun deletePlaylistItem(item: PlaylistItemEntity)

  @Delete
  suspend fun deletePlaylistItems(items: List<PlaylistItemEntity>)

  @Query("DELETE FROM PlaylistItemEntity WHERE id = :itemId")
  suspend fun deletePlaylistItemById(itemId: Int)

  @Query("DELETE FROM PlaylistItemEntity WHERE id IN (:itemIds)")
  suspend fun deletePlaylistItemsByIds(itemIds: List<Int>)

  @Query("SELECT * FROM PlaylistItemEntity WHERE playlistId = :playlistId ORDER BY position ASC")
  fun observePlaylistItems(playlistId: Int): Flow<List<PlaylistItemEntity>>

  @Query("SELECT * FROM PlaylistItemEntity WHERE playlistId = :playlistId ORDER BY position ASC")
  suspend fun getPlaylistItems(playlistId: Int): List<PlaylistItemEntity>

  @Query("SELECT COUNT(*) FROM PlaylistItemEntity WHERE playlistId = :playlistId")
  suspend fun getPlaylistItemCount(playlistId: Int): Int

  @Query("SELECT COUNT(*) FROM PlaylistItemEntity WHERE playlistId = :playlistId")
  fun observePlaylistItemCount(playlistId: Int): Flow<Int>

  @Query("DELETE FROM PlaylistItemEntity WHERE playlistId = :playlistId")
  suspend fun deleteAllItemsFromPlaylist(playlistId: Int)

  @Query("UPDATE PlaylistItemEntity SET position = :newPosition WHERE id = :itemId")
  suspend fun updateItemPosition(itemId: Int, newPosition: Int)

  @Transaction
  suspend fun reorderPlaylistItems(playlistId: Int, newOrder: List<Int>) {
    newOrder.forEachIndexed { index, itemId ->
      updateItemPosition(itemId, index)
    }
  }

  /** 重排并在同一事务内刷新 updatedAt（#19：原仓库层分三次独立完成） */
  @Transaction
  suspend fun reorderPlaylistItemsAndTouch(playlistId: Int, newOrder: List<Int>) {
    newOrder.forEachIndexed { index, itemId ->
      updateItemPosition(itemId, index)
    }
    getPlaylistById(playlistId)?.let { playlist ->
      updatePlaylist(playlist.copy(updatedAt = System.currentTimeMillis()))
    }
  }

  @Query("SELECT MAX(position) FROM PlaylistItemEntity WHERE playlistId = :playlistId")
  suspend fun getMaxPosition(playlistId: Int): Int?

  // Play history operations
  @Query(
    """
    UPDATE PlaylistItemEntity 
    SET lastPlayedAt = :timestamp, playCount = playCount + 1, lastPosition = :position
    WHERE playlistId = :playlistId AND filePath = :filePath
    """,
  )
  suspend fun updatePlayHistory(playlistId: Int, filePath: String, timestamp: Long, position: Long)

  @Query(
    """
    SELECT * FROM PlaylistItemEntity 
    WHERE playlistId = :playlistId 
    ORDER BY lastPlayedAt DESC
    LIMIT :limit
    """,
  )
  suspend fun getRecentlyPlayedInPlaylist(playlistId: Int, limit: Int): List<PlaylistItemEntity>

  @Query(
    """
    SELECT * FROM PlaylistItemEntity 
    WHERE playlistId = :playlistId 
    ORDER BY lastPlayedAt DESC
    LIMIT :limit
    """,
  )
  fun observeRecentlyPlayedInPlaylist(playlistId: Int, limit: Int): Flow<List<PlaylistItemEntity>>

  @Query(
    """
    SELECT * FROM PlaylistItemEntity 
    WHERE playlistId = :playlistId AND filePath = :filePath
    """,
  )
  suspend fun getPlaylistItemByPath(playlistId: Int, filePath: String): PlaylistItemEntity?

  // Pagination support for large playlists
  @Query(
    """
    SELECT * FROM PlaylistItemEntity 
    WHERE playlistId = :playlistId 
    ORDER BY position ASC 
    LIMIT :limit OFFSET :offset
    """,
  )
  suspend fun getPlaylistItemsWindow(playlistId: Int, offset: Int, limit: Int): List<PlaylistItemEntity>

  @Query(
    """
    SELECT * FROM PlaylistItemEntity 
    WHERE playlistId = :playlistId AND position >= :startPosition AND position < :endPosition
    ORDER BY position ASC
    """,
  )
  suspend fun getPlaylistItemsInRange(playlistId: Int, startPosition: Int, endPosition: Int): List<PlaylistItemEntity>
}
