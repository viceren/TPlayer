package com.viceren.tplayer.database.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "RecentlyPlayedEntity",
  // #19：写路径全部按 filePath 等值查询、维护按 timestamp 清理，此前全表扫描
  indices = [Index("filePath"), Index("timestamp"), Index("playlistId")],
)
data class RecentlyPlayedEntity(
  @PrimaryKey(autoGenerate = true) val id: Int = 0,
  val filePath: String,
  val fileName: String,
  val videoTitle: String? = null,
  val duration: Long = 0,
  val fileSize: Long = 0,
  val width: Int = 0,
  val height: Int = 0,
  val timestamp: Long,
  val launchSource: String? = null,
  val playlistId: Int? = null,
)
