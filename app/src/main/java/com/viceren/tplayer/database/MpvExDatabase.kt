package com.viceren.tplayer.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.viceren.tplayer.database.converters.NetworkProtocolConverter
import com.viceren.tplayer.database.dao.NetworkConnectionDao
import com.viceren.tplayer.database.dao.PlaybackStateDao
import com.viceren.tplayer.database.dao.PlaylistDao
import com.viceren.tplayer.database.dao.RecentlyPlayedDao
import com.viceren.tplayer.database.dao.VideoMetadataDao
import com.viceren.tplayer.database.entities.PlaybackStateEntity
import com.viceren.tplayer.database.entities.PlaylistEntity
import com.viceren.tplayer.database.entities.PlaylistItemEntity
import com.viceren.tplayer.database.entities.RecentlyPlayedEntity
import com.viceren.tplayer.database.entities.VideoMetadataEntity
import com.viceren.tplayer.domain.network.NetworkConnection

@Database(
  entities = [
    PlaybackStateEntity::class,
    RecentlyPlayedEntity::class,
    VideoMetadataEntity::class,
    NetworkConnection::class,
    PlaylistEntity::class,
    PlaylistItemEntity::class,
  ],
  // 10：为 RecentlyPlayedEntity / PlaylistItemEntity 补索引（#19，见 MIGRATION_9_10）
  version = 10,
  exportSchema = true,
)
@TypeConverters(NetworkProtocolConverter::class)
abstract class MpvExDatabase : RoomDatabase() {
  abstract fun videoDataDao(): PlaybackStateDao

  abstract fun recentlyPlayedDao(): RecentlyPlayedDao

  abstract fun videoMetadataDao(): VideoMetadataDao

  abstract fun networkConnectionDao(): NetworkConnectionDao

  abstract fun playlistDao(): PlaylistDao
}
