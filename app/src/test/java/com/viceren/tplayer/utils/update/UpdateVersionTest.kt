package com.viceren.tplayer.utils.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新功能核心逻辑测试（#32：从 UpdateManager 抽出的纯逻辑）。
 *
 * 这两条路径错了用户侧直接可感知：
 * - `compare` 错 → 收不到更新（漏报）或被报错版本（误报）
 * - `selectBestApkAsset` 错 → 下载到不兼容架构的包装不上
 */
class UpdateVersionTest {
    private fun asset(name: String, url: String = "https://x/$name") =
        Asset(downloadUrl = url, name = name, size = 1, contentType = "application/vnd.android.package-archive")

    // ---------- 版本比较 ----------

    @Test
    fun `higher major is newer`() {
        assertTrue(UpdateVersion.compare("2.0.0", "1.9.9"))
    }

    @Test
    fun `higher minor is newer`() {
        assertTrue(UpdateVersion.compare("1.10.0", "1.9.0"))
    }

    @Test
    fun `higher patch is newer`() {
        assertTrue(UpdateVersion.compare("1.2.10", "1.2.9"))
    }

    @Test
    fun `equal versions are not newer`() {
        assertFalse(UpdateVersion.compare("1.2.3", "1.2.3"))
    }

    @Test
    fun `remote with fewer segments is not newer when prefix equal`() {
        // "1.2" 与 "1.2.0" 等价 → 不是更新
        assertFalse(UpdateVersion.compare("1.2", "1.2.0"))
        // 但 "1.3" > "1.2.9"（缺省段按 0，1.3.0 vs 1.2.9 → minor 3>2）
        assertTrue(UpdateVersion.compare("1.3", "1.2.9"))
    }

    @Test
    fun `remote longer with trailing zeros is not newer`() {
        assertFalse(UpdateVersion.compare("1.2.3.0", "1.2.3"))
    }

    @Test
    fun `lower version is never newer`() {
        assertFalse(UpdateVersion.compare("1.2.2", "1.2.3"))
        assertFalse(UpdateVersion.compare("0.9.9", "1.0.0"))
    }

    @Test
    fun `non numeric segments degrade to zero`() {
        // 保守策略：预发布/脏数据不会被误报为更新（除非主版本号确实更高）
        assertFalse(UpdateVersion.compare("1.2.3-beta", "1.2.3"))
        assertFalse(UpdateVersion.compare("v1.2.3", "1.2.3"))
        assertTrue(UpdateVersion.compare("2.0.0-rc1", "1.9.9"))
    }

    @Test
    fun `completely malformed input is not newer`() {
        assertFalse(UpdateVersion.compare("", ""))
        assertFalse(UpdateVersion.compare("abc", "def"))
        assertTrue("remote 有合法主版本而 current 非法，视为更新", UpdateVersion.compare("1.0.0", "abc"))
    }

    @Test
    fun `leading v prefix on current is handled via zero degradation`() {
        // current 带 "v" 前缀 → v1.2.3 解析为 0.2.3（v→0），remote 1.2.4 仍判为更新
        assertTrue(UpdateVersion.compare("1.2.4", "v1.2.3"))
    }

    // ---------- APK 资产选择 ----------

    @Test
    fun `device arch specific apk wins`() {
        val assets =
            listOf(
                asset("TPlayer-universal.apk"),
                asset("TPlayer-arm64-v8a.apk"),
                asset("TPlayer-armeabi-v7a.apk"),
            )

        val picked = UpdateVersion.selectBestApkAsset(assets, "arm64-v8a")
        assertEquals("TPlayer-arm64-v8a.apk", picked?.name)
    }

    @Test
    fun `arch matching is case insensitive`() {
        val assets = listOf(asset("app-ARM64-V8A.apk"), asset("app-x86.apk"))

        val picked = UpdateVersion.selectBestApkAsset(assets, "arm64-v8a")
        assertEquals("app-ARM64-V8A.apk", picked?.name)
    }

    @Test
    fun `universal is preferred when no arch match`() {
        val assets =
            listOf(
                asset("TPlayer-x86_64.apk"),
                asset("TPlayer-universal.apk"),
            )

        val picked = UpdateVersion.selectBestApkAsset(assets, "arm64-v8a")
        assertEquals("TPlayer-universal.apk", picked?.name)
    }

    @Test
    fun `any apk is last resort`() {
        val assets =
            listOf(
                asset("TPlayer-x86_64.apk"),
                asset("source.tar.gz"),
            )

        val picked = UpdateVersion.selectBestApkAsset(assets, "arm64-v8a")
        assertEquals("TPlayer-x86_64.apk", picked?.name)
    }

    @Test
    fun `non apk assets are ignored`() {
        val assets = listOf(asset("source.zip"), asset("proguard.zip"))

        assertNull(UpdateVersion.selectBestApkAsset(assets, "arm64-v8a"))
    }

    @Test
    fun `empty asset list yields null`() {
        assertNull(UpdateVersion.selectBestApkAsset(emptyList(), "arm64-v8a"))
    }

    @Test
    fun `arch specific takes precedence over earlier universal in list`() {
        // 顺序无关：即使 universal 在前，架构专属仍应胜出
        val assets =
            listOf(
                asset("TPlayer-universal.apk"),
                asset("TPlayer-arm64-v8a.apk"),
            )

        val picked = UpdateVersion.selectBestApkAsset(assets, "arm64-v8a")
        assertEquals("TPlayer-arm64-v8a.apk", picked?.name)
    }
}