package com.viceren.tplayer.domain.translate

import java.io.File
import java.io.RandomAccessFile

/**
 * GGUF 文件头探测：读取架构名与张量量化类型，用于在加载前判断
 * 当前 llama.cpp 内核是否支持该模型。
 *
 * 背景：Muum 的默认模型是 1.25-bit（BitNet 式自定义量化，约 2bpw），
 * Tencent 的 Hy-MT2-1.8B-1.25Bit.gguf 使用的张量类型超出标准 ggml 枚举，
 * 需要专用内核（Muum 自研 libmuum_hy_mt.so）。本项目的预编译 llama.cpp
 * 仅支持标准量化类型，加载这类模型会失败——探测可提前给出明确原因。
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
        /** 超出标准枚举、当前内核不支持的类型 */
        val unsupportedTypes: Set<Int>,
    ) {
        val compatible: Boolean get() = valid && unsupportedTypes.isEmpty()
    }

    /** 标准 ggml 类型枚举上界（F32=0 .. IQ1_M=29）；≥30 为较新/自定义类型 */
    private const val MAX_STANDARD_TYPE = 29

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
            val unsupported = types.filter { it > MAX_STANDARD_TYPE }.toSet()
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