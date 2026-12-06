package com.viceren.tplayer.domain.ai

/** AI 成品字幕缓存签名；所有会改变内容或容器格式的设置都必须参与。 */
internal object AiSubtitleCacheKey {
    // v2：旧键未包含引擎/格式/双语顺序等参数，统一失效
    private const val VERSION = "v2"

    fun create(
        videoUri: String,
        modelId: String,
        language: String,
        translate: Boolean,
        targetLang: String,
        engine: String,
        format: String,
        bilingualOrder: String,
        asrMode: String,
        onlineAsrBaseUrl: String,
        onlineAsrModel: String,
    ): String = createFromValues(
        videoUri, modelId, language, translate.toString(), targetLang,
        engine, format, bilingualOrder, asrMode, onlineAsrBaseUrl, onlineAsrModel,
    )

    /** 测试与参数统一入口：顺序必须与缓存签名约定一致。 */
    fun createFromValues(vararg values: String): String =
        (listOf(VERSION) + values.toList()).joinToString("|").hashCode().toString()
}
