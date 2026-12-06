package com.viceren.tplayer.domain.translate

import java.io.File
import java.io.RandomAccessFile

/**
 * GGUF 文件头探测：读取架构名与张量量化类型，用于在加载前判断
 * 当前 llama.cpp 内核是否支持该模型。
 *
 * 本机预编译内核基于 ggml-org/llama.cpp PR #22836（腾讯 STQ1_0 支持）分支，
 * 并打了编号补丁：腾讯 Hy-MT 1.25-bit GGUF 落盘类型编号为 42（42B/256 权重，
 * 1.3125 bpw），上游原编号为 42=Q2_0 / 43=STQ1_0，补丁将 42 映射为 STQ1_0，
 * 所以 1.25-bit 模型可正常加载。内核支持的类型见 [SUPPORTED_TYPES]。
 *
 * 纯 Kotlin 实现，不依赖原生库；解析失败时返回 null（调用方按原流程尝试加载）。
 */
object GgufProbe {

    /** 探测结果 */
    data class Probe(
        val valid: Boolean,
        val arch: String,
        /** 文件中出现的张量类型编号集合 */
        val tensorTypes: Set<Int>,
        /** 当前内核不支持的类型 */
        val unsupportedTypes: Set<Int>,
    ) {
        val compatible: Boolean get() = valid && unsupportedTypes.isEmpty()
    }

    /**
     * 预编译内核支持的 ggml 类型（PR #22836 + 42=STQ1_0 编号补丁）：
     * 0/1/2/3 = F32/F16/Q4_0/Q4_1；6..15 = Q5_0..Q8_K；16..30 = IQ2_XXS..BF16；
     * 34/35 = TQ1_0/TQ2_0；39/40 = MXFP4/NVFP4；41 = Q1_0；
     * 42 = STQ1_0（腾讯 1.25-bit）；43 = Q2_0。
     * 4/5 与 31..33/36..38 为已移除的历史类型，其余为新版/自定义类型。
     */
    val SUPPORTED_TYPES: Set<Int> = buildSet {
        addAll(listOf(0, 1, 2, 3))
        addAll(6..15)
        addAll(16..30)
        addAll(listOf(34, 35, 39, 40, 41, 42, 43))
    }

    private val scalarSizes = mapOf(
        0 to 1, 1 to 1, 2 to 2, 3 to 2, 4 to 4, 5 to 4, 6 to 4, 7 to 1,
    )

    /**
     * 探测 [file]。异常/解析失败返回 null。
     * 只读文件头（元数据 + 张量信息），不触碰张量数据。
     */
    fun probe(file: File): Probe? = runCatching {
        if (!file.isFile || file.length() < 24) return null
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(24)
            raf.readFully(header)
            if (String(header, 0, 4, Charsets.US_ASCII) != "GGUF") return null
            val version = le32(header, 4)
            if (version < 2 || version > 3) return null
            val tensorCount = le64(header, 8)
            val kvCount = le64(header, 16)
            if (kvCount !in 0..100_000 || tensorCount !in 0..10_000_000) return null

            var pos = 24L
            var arch = ""

            repeat(kvCount.toInt()) {
                val keyLen = raf.le64(pos)
                pos += 8
                val key = raf.readString(pos, keyLen)
                pos += keyLen
                val vt = raf.le32(pos)
                pos += 4
                pos = when (vt.toInt()) {
                    in 0..7 -> pos + (scalarSizes[vt.toInt()] ?: return null)
                    8 -> {
                        val len = raf.le64(pos)
                        if (key == "general.architecture") {
                            arch = raf.readString(pos + 8, len)
                        }
                        pos + 8 + len
                    }
                    9 -> {
                        val et = raf.le32(pos)
                        pos += 4
                        val cnt = raf.le64(pos)
                        pos += 8
                        if (et.toInt() == 8) {
                            for (i in 0 until cnt) {
                                val s = raf.le64(pos)
                                pos += 8 + s
                            }
                            pos
                        } else {
                            pos + (scalarSizes[et.toInt()] ?: 0) * cnt
                        }
                    }
                    else -> return null
                }
            }

            val types = HashSet<Int>()
            repeat(tensorCount.toInt()) {
                val nameLen = raf.le64(pos)
                pos += 8 + nameLen
                val nDims = raf.le32(pos)
                pos += 4 + nDims * 8L
                val tt = raf.le32(pos).toInt()
                pos += 4 + 8L // type + tensor-data offset
                types.add(tt)
            }
            val unsupported = types.filterNot { it in SUPPORTED_TYPES }.toSet()
            Probe(
                valid = true,
                arch = arch,
                tensorTypes = types,
                unsupportedTypes = unsupported,
            )
        }
    }.getOrNull()

    private fun RandomAccessFile.readString(pos: Long, len: Long): String {
        if (len < 0 || len > 4L * 1024 * 1024) return ""
        val buf = ByteArray(len.toInt())
        seek(pos)
        readFully(buf)
        return String(buf, Charsets.UTF_8)
    }

    private fun le32(buf: ByteArray, off: Int): Long =
        (buf[off].toLong() and 0xFF) or
            ((buf[off + 1].toLong() and 0xFF) shl 8) or
            ((buf[off + 2].toLong() and 0xFF) shl 16) or
            ((buf[off + 3].toLong() and 0xFF) shl 24)

    private fun le64(buf: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0..7) {
            v = v or ((buf[off + i].toLong() and 0xFF) shl (8 * i))
        }
        return v
    }

    private fun RandomAccessFile.le32(pos: Long): Long {
        val buf = ByteArray(4)
        seek(pos)
        readFully(buf)
        return le32(buf, 0)
    }

    private fun RandomAccessFile.le64(pos: Long): Long {
        val buf = ByteArray(8)
        seek(pos)
        readFully(buf)
        return le64(buf, 0)
    }
}