package com.viceren.tplayer.domain.translate

/**
 * 自编译 llama.cpp 的 JNI 绑定（仅 arm64-v8a，baseline ARMv8-a，CPU-only）。
 *
 * 内核基于 ggml-org/llama.cpp PR #22836（腾讯 STQ1_0，即 1.25-bit 量化）分支，
 * 并打了编号补丁（42=STQ1_0），可加载 Muum 同款 Hy-MT2-1.8B-1.25Bit.gguf。
 * 详见 app/src/main/cpp/llama/llama_jni.cpp 头部注释。
 */
object LlamaNative {

    private const val LIB_NAME = "tplayer_llm"

    @Volatile
    private var loadState = 0 // 0 未加载，1 成功，-1 失败

    private fun ensureLibrary(): Boolean {
        if (loadState == 1) return true
        if (loadState == -1) return false
        synchronized(this) {
            if (loadState != 0) return loadState == 1
            loadState = runCatching { System.loadLibrary(LIB_NAME) }
                .fold(onSuccess = { 1 }, onFailure = { -1 })
            return loadState == 1
        }
    }

    fun isAvailable(): Boolean = ensureLibrary()

    /** GPU（Vulkan）后端是否可用。 */
    fun supportsGpu(): Boolean = ensureLibrary() && runCatching { nativeSupportsGpu() }.getOrDefault(false)

    /** 加载 GGUF；失败返回 0。gpuLayers = 99 表示全部层卸载到 GPU。 */
    fun load(
        modelPath: String,
        threads: Int,
        contextSize: Int,
        flashAttention: Boolean,
        gpuLayers: Int,
    ): Long =
        if (!ensureLibrary()) 0L
        else runCatching {
            nativeLoad(modelPath, threads, contextSize, flashAttention, gpuLayers)
        }.getOrDefault(0L)

    fun generate(
        handle: Long,
        system: String,
        user: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        repeatPenalty: Float,
    ): String =
        if (handle == 0L || !ensureLibrary()) ""
        else runCatching {
            nativeGenerate(handle, system, user, maxTokens, temperature, topK, topP, repeatPenalty)
        }.getOrDefault("")

    fun cancel(handle: Long) {
        if (handle != 0L && ensureLibrary()) runCatching { nativeCancel(handle) }
    }

    fun contextSize(handle: Long): Int =
        if (handle == 0L || !ensureLibrary()) 0
        else runCatching { nativeContextSize(handle) }.getOrDefault(0)

    fun modelInfo(handle: Long): String =
        if (handle == 0L || !ensureLibrary()) ""
        else runCatching { nativeModelInfo(handle) }.getOrDefault("")

    fun free(handle: Long) {
        if (handle != 0L && ensureLibrary()) runCatching { nativeFree(handle) }
    }

    private external fun nativeSupportsGpu(): Boolean

    private external fun nativeLoad(
        modelPath: String,
        threads: Int,
        contextSize: Int,
        flashAttention: Boolean,
        gpuLayers: Int,
    ): Long

    private external fun nativeGenerate(
        handle: Long,
        system: String,
        user: String,
        maxTokens: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        repeatPenalty: Float,
    ): String

    private external fun nativeCancel(handle: Long)

    private external fun nativeContextSize(handle: Long): Int

    private external fun nativeModelInfo(handle: Long): String

    private external fun nativeFree(handle: Long)
}
