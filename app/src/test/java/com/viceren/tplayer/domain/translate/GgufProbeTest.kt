package com.viceren.tplayer.domain.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * GGUF 头探测单测：覆盖标准 ggml 类型与越界/不支持量化（含 STQ1_0=42 的 1.25-bit 模型）。
 */
class GgufProbeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun le32(v: Long) = ByteArray(4) { ((v shr (8 * it)) and 0xFF).toByte() }

    private fun le64(v: Long) = ByteArray(8) { ((v shr (8 * it)) and 0xFF).toByte() }

    private fun str(s: String): ByteArray =
        le64(s.length.toLong()) + s.toByteArray(Charsets.UTF_8)

    /** 构造 GGUF：arch + 一个 string KV + 若干张量信息 */
    private fun writeGguf(
        file: File,
        arch: String,
        tensorTypes: List<Pair<String, Int>>,
    ): File {
        val out = java.io.ByteArrayOutputStream()
        out.write("GGUF".toByteArray(Charsets.US_ASCII))
        out.write(le32(3))
        out.write(le64(tensorTypes.size.toLong()))
        out.write(le64(2)) // 2 个 KV
        // KV1: general.architecture = string
        out.write(str("general.architecture"))
        out.write(le32(8))
        out.write(str(arch))
        // KV2: general.name = string（占位，触发 KV 跳过逻辑）
        out.write(str("general.name"))
        out.write(le32(8))
        out.write(str("synthetic"))
        // 张量信息
        tensorTypes.forEach { (name, type) ->
            out.write(str(name))
            out.write(le32(2)) // n_dims
            out.write(le64(64))
            out.write(le64(64))
            out.write(le32(type.toLong()))
            out.write(le64(0)) // offset
        }
        // 张量数据占位（探测不读，但保证文件长度合理）
        out.write(ByteArray(64))
        file.writeBytes(out.toByteArray())
        return file
    }

    @Test
    fun `probe reads arch and standard tensor types`() {
        val f = writeGguf(
            tmp.newFile("ok.gguf"),
            "hunyuan-dense",
            listOf(
                "token_embd.weight" to 12, // Q4_K
                "blk.0.attn_q.weight" to 8, // Q8_0
                "output.weight" to 0, // F32
            ),
        )
        val probe = GgufProbe.probe(f)!!
        assertTrue(probe.valid)
        assertEquals("hunyuan-dense", probe.arch)
        assertEquals(setOf(12, 8, 0), probe.tensorTypes)
        assertTrue(probe.unsupportedTypes.isEmpty())
        assertTrue(probe.compatible)
    }

    @Test
    fun `probe flags unsupported tensor type`() {
        // 44 号类型：超出预编译内核支持范围（llama.cpp PR #22836 + STQ1_0=42 之后的新类型）
        val f = writeGguf(
            tmp.newFile("custom.gguf"),
            "hunyuan-dense",
            listOf(
                "token_embd.weight" to 44,
                "blk.0.attn_q.weight" to 42,
            ),
        )
        val probe = GgufProbe.probe(f)!!
        assertTrue(probe.valid)
        assertEquals("hunyuan-dense", probe.arch)
        assertEquals(setOf(42, 44), probe.tensorTypes)
        assertEquals(setOf(44), probe.unsupportedTypes)
        assertFalse(probe.compatible)
    }

    @Test
    fun `probe accepts STQ1_0 type 42 (Hy-MT one-point-two-five-bit)`() {
        // 42 = STQ1_0（腾讯 1.25-bit）：编号补丁后内核支持，不再拦截
        val f = writeGguf(
            tmp.newFile("stq1.gguf"),
            "hunyuan-dense",
            listOf(
                "token_embd.weight" to 42,
                "blk.0.attn_q.weight" to 42,
            ),
        )
        val probe = GgufProbe.probe(f)!!
        assertTrue(probe.valid)
        assertEquals(setOf(42), probe.tensorTypes)
        assertTrue(probe.unsupportedTypes.isEmpty())
        assertTrue(probe.compatible)
    }

    @Test
    fun `probe accepts newer standard types`() {
        val f = writeGguf(
            tmp.newFile("newer.gguf"),
            "llama",
            listOf(
                "token_embd.weight" to 30, // BF16
                "blk.0.attn_q.weight" to 34, // TQ1_0
                "blk.0.ffn_up.weight" to 39, // MXFP4
                "blk.1.attn_q.weight" to 41, // Q1_0
                "blk.1.ffn_up.weight" to 43, // Q2_0
            ),
        )
        val probe = GgufProbe.probe(f)!!
        assertTrue(probe.compatible)
    }

    @Test
    fun `probe boundary type 29 is standard`() {
        val f = writeGguf(
            tmp.newFile("iq1m.gguf"),
            "llama",
            listOf("token_embd.weight" to 29), // IQ1_M
        )
        val probe = GgufProbe.probe(f)!!
        assertTrue(probe.compatible)
    }

    @Test
    fun `probe returns null on invalid file`() {
        val bad = tmp.newFile("bad.gguf")
        bad.writeBytes(ByteArray(200))
        assertNull(GgufProbe.probe(bad))

        val empty = tmp.newFile("empty.gguf")
        empty.writeBytes(ByteArray(0))
        assertNull(GgufProbe.probe(empty))
    }

    @Test
    fun `probe returns null for non-existent file`() {
        assertNull(GgufProbe.probe(File(tmp.newFolder(), "missing.gguf")))
    }
}