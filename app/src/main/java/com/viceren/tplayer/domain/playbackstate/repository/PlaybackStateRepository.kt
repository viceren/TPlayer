package com.viceren.tplayer.domain.playbackstate.repository

import com.viceren.tplayer.database.entities.PlaybackStateEntity

interface PlaybackStateRepository {
  suspend fun upsert(playbackState: PlaybackStateEntity)

  suspend fun getVideoDataByTitle(mediaTitle: String): PlaybackStateEntity?

  /**
   * 批量按标题取播放状态，返回 mediaTitle -> 实体 的映射（#19）。
   * 内部按 [BATCH_CHUNK_SIZE] 分片执行 IN 查询，调用方无需关心参数上限。
   */
  suspend fun getVideoDataByTitles(mediaTitles: Collection<String>): Map<String, PlaybackStateEntity>

  suspend fun clearAllPlaybackStates()

  suspend fun deleteByTitle(mediaTitle: String)

  suspend fun updateMediaTitle(
    oldTitle: String,
    newTitle: String,
  )
}
