package com.viceren.tplayer.database.repository

import com.viceren.tplayer.database.entities.PlaybackStateEntity
import com.viceren.tplayer.database.MpvExDatabase
import com.viceren.tplayer.domain.playbackstate.repository.PlaybackStateRepository

class PlaybackStateRepositoryImpl(
  private val database: MpvExDatabase,
) : PlaybackStateRepository {
  private companion object {
    /** SQLite 变量数上限约 999，留足余量分片（#19） */
    const val BATCH_CHUNK_SIZE = 400
  }
  override suspend fun upsert(playbackState: PlaybackStateEntity) {
    database.videoDataDao().upsert(playbackState)
  }

  override suspend fun getVideoDataByTitle(mediaTitle: String): PlaybackStateEntity? =
    database.videoDataDao().getVideoDataByTitle(mediaTitle)

  override suspend fun getVideoDataByTitles(mediaTitles: Collection<String>): Map<String, PlaybackStateEntity> {
    if (mediaTitles.isEmpty()) return emptyMap()
    val result = HashMap<String, PlaybackStateEntity>(mediaTitles.size * 2)
    // SQLite 变量数上限约 999，逐片执行 IN 查询（#19）
    mediaTitles.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
      database.videoDataDao().getVideoDataByTitles(chunk).forEach { entity ->
        result[entity.mediaTitle] = entity
      }
    }
    return result
  }

  override suspend fun clearAllPlaybackStates() {
    database.videoDataDao().clearAllPlaybackStates()
  }

  override suspend fun deleteByTitle(mediaTitle: String) {
    database.videoDataDao().deleteByTitle(mediaTitle)
  }

  override suspend fun updateMediaTitle(
    oldTitle: String,
    newTitle: String,
  ) {
    database.videoDataDao().updateMediaTitle(oldTitle, newTitle)
  }
}
