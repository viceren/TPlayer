package com.viceren.tplayer.database.repository

import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import com.viceren.tplayer.database.dao.PlaylistDao
import com.viceren.tplayer.database.entities.PlaylistEntity
import com.viceren.tplayer.database.entities.PlaylistItemEntity
import com.viceren.tplayer.utils.media.M3UParser
import com.viceren.tplayer.utils.media.M3UParseResult
import com.viceren.tplayer.utils.media.M3UPlaylistItem
import kotlinx.coroutines.flow.Flow

class PlaylistRepository(private val playlistDao: PlaylistDao) {
  // Playlist operations
  suspend fun createPlaylist(name: String): Long {
    val now = System.currentTimeMillis()
    return playlistDao.insertPlaylist(
      PlaylistEntity(
        name = name,
        createdAt = now,
        updatedAt = now,
      ),
    )
  }

  suspend fun updatePlaylist(playlist: PlaylistEntity) {
    playlistDao.updatePlaylist(playlist.copy(updatedAt = System.currentTimeMillis()))
  }

  suspend fun deletePlaylist(playlist: PlaylistEntity) {
    playlistDao.deletePlaylist(playlist)
  }

  fun observeAllPlaylists(): Flow<List<PlaylistEntity>> = playlistDao.observeAllPlaylists()

  suspend fun getAllPlaylists(): List<PlaylistEntity> = playlistDao.getAllPlaylists()

  suspend fun getPlaylistById(playlistId: Int): PlaylistEntity? = playlistDao.getPlaylistById(playlistId)

  fun observePlaylistById(playlistId: Int): Flow<PlaylistEntity?> = playlistDao.observePlaylistById(playlistId)

  // Playlist item operations
  // 注意：以下写操作全部委托给 PlaylistDao 的 @Transaction 默认方法
  // （position 计算、updatedAt 刷新与写入在同一事务内完成），避免仓库层多次
  // 往返导致观察者看到中间态、并发添加 position 重复（#19 仓库层小项）。
  suspend fun addItemToPlaylist(playlistId: Int, filePath: String, fileName: String) {
    playlistDao.appendItems(playlistId, listOf(filePath to fileName))
  }

  suspend fun addItemsToPlaylist(playlistId: Int, items: List<Pair<String, String>>) {
    playlistDao.appendItems(playlistId, items)
  }

  suspend fun removeItemFromPlaylist(item: PlaylistItemEntity) {
    playlistDao.deleteItemsAndTouchPlaylist(listOf(item))
  }

  suspend fun removeItemsFromPlaylist(items: List<PlaylistItemEntity>) {
    playlistDao.deleteItemsAndTouchPlaylist(items)
  }

  suspend fun removeItemById(itemId: Int) {
    playlistDao.deletePlaylistItemById(itemId)
  }

  suspend fun clearPlaylist(playlistId: Int) {
    playlistDao.clearItemsAndTouchPlaylist(playlistId)
  }

  fun observePlaylistItems(playlistId: Int): Flow<List<PlaylistItemEntity>> =
    playlistDao.observePlaylistItems(playlistId)

  suspend fun getPlaylistItems(playlistId: Int): List<PlaylistItemEntity> =
    playlistDao.getPlaylistItems(playlistId)

  fun observePlaylistItemCount(playlistId: Int): Flow<Int> =
    playlistDao.observePlaylistItemCount(playlistId)

  suspend fun getPlaylistItemCount(playlistId: Int): Int =
    playlistDao.getPlaylistItemCount(playlistId)

  suspend fun reorderPlaylistItems(playlistId: Int, newOrder: List<Int>) {
    // 全部条目重排 + updatedAt 刷新在 DAO 的同一事务内完成（#19）
    playlistDao.reorderPlaylistItemsAndTouch(playlistId, newOrder)
  }

  // Helper to get playlist items as URIs for playback
  suspend fun getPlaylistItemsAsUris(playlistId: Int): List<Uri> {
    return getPlaylistItems(playlistId).map { (it.filePath).toUri() }
  }

  /**
   * Get a windowed subset of playlist items as URIs to avoid loading huge playlists at once.
   * This prevents ANR issues and TransactionTooLargeException with large M3U playlists.
   * 
   * @param playlistId The playlist ID
   * @param centerIndex The index to center the window around (typically current playing position)
   * @param windowSize Total number of items to load (default 100)
   * @return List of URIs in the windowed range
   */
  suspend fun getPlaylistItemsWindowAsUris(
    playlistId: Int, 
    centerIndex: Int = 0, 
    windowSize: Int = 100
  ): List<Uri> {
    val totalCount = getPlaylistItemCount(playlistId)
    if (totalCount == 0) return emptyList()
    
    // If playlist is small enough, return all items
    if (totalCount <= windowSize) {
      return getPlaylistItemsAsUris(playlistId)
    }
    
    // Calculate window boundaries
    val halfWindow = windowSize / 2
    val startPosition = (centerIndex - halfWindow).coerceAtLeast(0)
    val endPosition = (startPosition + windowSize).coerceAtMost(totalCount)
    
    // Get items in range
    return playlistDao.getPlaylistItemsInRange(playlistId, startPosition, endPosition)
      .map { (it.filePath).toUri() }
  }

  // Play history operations
  suspend fun updatePlayHistory(playlistId: Int, filePath: String, position: Long = 0) {
    playlistDao.updatePlayHistory(playlistId, filePath, System.currentTimeMillis(), position)
  }

  suspend fun getRecentlyPlayedInPlaylist(playlistId: Int, limit: Int = 20): List<PlaylistItemEntity> {
    return playlistDao.getRecentlyPlayedInPlaylist(playlistId, limit)
  }

  fun observeRecentlyPlayedInPlaylist(playlistId: Int, limit: Int = 20): Flow<List<PlaylistItemEntity>> {
    return playlistDao.observeRecentlyPlayedInPlaylist(playlistId, limit)
  }

  suspend fun getPlaylistItemByPath(playlistId: Int, filePath: String): PlaylistItemEntity? {
    return playlistDao.getPlaylistItemByPath(playlistId, filePath)
  }

  // M3U Playlist operations
  suspend fun createM3UPlaylist(url: String): Result<Long> {
    return try {
      val parseResult = M3UParser.parseFromUrl(url)
      
      when (parseResult) {
        is M3UParseResult.Success -> {
          val now = System.currentTimeMillis()
          val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(
              name = parseResult.playlistName,
              createdAt = now,
              updatedAt = now,
              m3uSourceUrl = url,
              isM3uPlaylist = true
            )
          )
          
          // Add all items from the M3U playlist
          val items = parseResult.items.mapIndexed { index, m3uItem ->
            PlaylistItemEntity(
              playlistId = playlistId.toInt(),
              filePath = m3uItem.url,
              fileName = m3uItem.title ?: "Item ${index + 1}",
              position = index,
              addedAt = now
            )
          }
          
          playlistDao.insertPlaylistItems(items)
          
          Result.success(playlistId)
        }
        is M3UParseResult.Error -> {
          Result.failure(Exception(parseResult.message, parseResult.exception))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun createM3UPlaylistFromFile(context: Context, uri: Uri): Result<Long> {
    return try {
      val parseResult = M3UParser.parseFromUri(context, uri)
      
      when (parseResult) {
        is M3UParseResult.Success -> {
          val now = System.currentTimeMillis()
          val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(
              name = parseResult.playlistName,
              createdAt = now,
              updatedAt = now,
              m3uSourceUrl = null, // Local file, no URL to refresh from
              isM3uPlaylist = true
            )
          )
          
          // Add all items from the M3U playlist
          val items = parseResult.items.mapIndexed { index, m3uItem ->
            PlaylistItemEntity(
              playlistId = playlistId.toInt(),
              filePath = m3uItem.url,
              fileName = m3uItem.title ?: "Item ${index + 1}",
              position = index,
              addedAt = now
            )
          }
          
          playlistDao.insertPlaylistItems(items)
          
          Result.success(playlistId)
        }
        is M3UParseResult.Error -> {
          Result.failure(Exception(parseResult.message, parseResult.exception))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun refreshM3UPlaylist(playlistId: Int): Result<Unit> {
    return try {
      val playlist = getPlaylistById(playlistId)
        ?: return Result.failure(Exception("Playlist not found"))
      
      if (!playlist.isM3uPlaylist || playlist.m3uSourceUrl == null) {
        return Result.failure(Exception("Not an M3U playlist or no source URL available"))
      }
      
      val parseResult = M3UParser.parseFromUrl(playlist.m3uSourceUrl)
      
      when (parseResult) {
        is M3UParseResult.Success -> {
          // Clear existing items
          playlistDao.deleteAllItemsFromPlaylist(playlistId)
          
          // Add refreshed items
          val now = System.currentTimeMillis()
          val items = parseResult.items.mapIndexed { index, m3uItem ->
            PlaylistItemEntity(
              playlistId = playlistId,
              filePath = m3uItem.url,
              fileName = m3uItem.title ?: "Item ${index + 1}",
              position = index,
              addedAt = now
            )
          }
          
          playlistDao.insertPlaylistItems(items)
          updatePlaylist(playlist)
          
          Result.success(Unit)
        }
        is M3UParseResult.Error -> {
          Result.failure(Exception(parseResult.message, parseResult.exception))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }
}
