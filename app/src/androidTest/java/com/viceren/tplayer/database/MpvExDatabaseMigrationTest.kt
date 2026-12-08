package com.viceren.tplayer.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.viceren.tplayer.database.entities.VideoMetadataEntity
import com.viceren.tplayer.di.MIGRATION_5_6
import com.viceren.tplayer.di.MIGRATION_6_7
import com.viceren.tplayer.di.MIGRATION_7_8
import com.viceren.tplayer.di.MIGRATION_8_9
import com.viceren.tplayer.di.MIGRATION_9_10
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Room 数据库迁移测试（#32 首批）。
 *
 * - [migrateFrom5To9] / [migrateFrom9To10_createsIndices]：用 app/schemas 导出的
 *   schema 建库后逐步迁移到最新版本，`runMigrationsAndValidate` 会校验迁移结果与
 *   导出的 schema 完全等价（含被删表的检查）。注意：导出的 schema 最早只到 5.json
 *   （v1-v4 历史 schema 未保留），全链路测试从 5 开始。
 * - [daoReadWriteAfterMigrationToLatest]：迁移后用真实 Room 实例做 DAO 读写断言，
 *   确认迁移后的表结构与 DAO 查询匹配（column 缺失会在运行期暴露）。
 *
 * 运行：需连接设备/模拟器（`./gradlew connectedStandardDebugAndroidTest`）。
 */
@RunWith(AndroidJUnit4::class)
class MpvExDatabaseMigrationTest {

  @get:Rule
  val helper: MigrationTestHelper = MigrationTestHelper(
    InstrumentationRegistry.getInstrumentation(),
    MpvExDatabase::class.java,
  )

  @After
  fun tearDown() {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    listOf(DB_5_TO_9, DB_9_TO_10, DB_DAO).forEach { context.deleteDatabase(it) }
  }

  @Test
  fun migrateFrom5To9_createsExpectedSchema() {
    helper.createDatabase(DB_5_TO_9, 5).close()
    helper.runMigrationsAndValidate(
      DB_5_TO_9,
      9,
      true,
      MIGRATION_5_6,
      MIGRATION_6_7,
      MIGRATION_7_8,
      MIGRATION_8_9,
    ).close()
  }

  @Test
  fun migrateFrom9To10_createsIndices() {
    helper.createDatabase(DB_9_TO_10, 9).close()
    helper.runMigrationsAndValidate(
      DB_9_TO_10,
      10,
      true,
      MIGRATION_9_10,
    ).close()
  }

  @Test
  fun daoReadWriteAfterMigrationToLatest() {
    helper.createDatabase(DB_DAO, 5).close()

    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val db = Room
      .databaseBuilder(context, MpvExDatabase::class.java, DB_DAO)
      .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
      .build()

    runBlocking {
      val entity = VideoMetadataEntity(
        path = "/storage/emulated/0/Movies/migration-test.mp4",
        size = 2048L,
        dateModified = 1_700_000_000L,
        duration = 120_000L,
        width = 1920,
        height = 1080,
        fps = 23.976f,
        hasEmbeddedSubtitles = true,
        subtitleCodec = "ass",
        lastScanned = 1_700_000_001L,
      )
      db.videoMetadataDao().insertMetadata(entity)

      val read = db.videoMetadataDao().getMetadata(entity.path, entity.dateModified, entity.size)
      assertNotNull("迁移后 video_metadata_cache 表应可读写", read)
      assertEquals(entity.duration, read!!.duration)
      assertEquals(entity.width, read.width)
      assertEquals(entity.subtitleCodec, read.subtitleCodec)
    }

    db.close()
  }

  private companion object {
    const val DB_5_TO_9 = "mig-5to9-test"
    const val DB_9_TO_10 = "mig-9to10-test"
    const val DB_DAO = "mig-dao-test"
  }
}