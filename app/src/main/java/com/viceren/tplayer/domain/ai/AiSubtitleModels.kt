package com.viceren.tplayer.domain.ai

import android.content.Context

/**
 * AI 语音转字幕 —— 模型目录与下载地址构造。
 *
 * 参考 Muum Player 实现：
 * - 每个模型文件包含 SHA256、精确大小、多源下载 URL（魔塔优先 → hf-mirror → HF）
 * - 支持断点续传、校验、WiFi 优先
 * - 模型文件统一结构：model.int8.onnx + tokens.txt + (silero_vad.onnx)
 */
enum class AiSubtitleModelType {
    SENSE_VOICE,       // SenseVoice (单文件 model.int8.onnx)
    PARAKEET_TDT_CTC,  // Parakeet TDT-CTC (单文件 model.int8.onnx)
    PARAFORMER,        // Paraformer (单文件 model.int8.onnx)
    DOLPHIN,           // Dolphin (单文件 model.int8.onnx)
    MOONSHINE,         // Moonshine (多文件)
    WHISPER,           // Whisper (encoder/decoder/tokens)
    TRANSDUCER,        // NeMo Transducer (encoder/decoder/joiner/tokens)
    NEMO_CTC           // NeMo EncDec CTC (单文件 model.onnx) - 保留兼容
}

/** 单个模型文件的完整规格（参考 Muum 的 p0 类） */
data class ModelFileSpec(
    val name: String,                    // 文件名
    val size: Long,                      // 精确字节数
    val sha256: String,                  // SHA256 校验
    val primaryUrl: String,              // 主下载地址（魔塔社区 modelscope.cn）
    val mirrorUrl: String,               // 镜像地址（hf-mirror.com）
    val fallbackUrl: String,             // 兜底地址（huggingface.co）
    val isRequired: Boolean = true,      // 是否必需（可选文件如 vad）
)

data class AiSubtitleModel(
    val id: String,                      // 内部 ID（nemo- 前缀触发 nemo_transducer/nemo_ctc）
    val displayName: String,             // 显示名
    val hint: String,                    // 提示文本
    val dir: String,                     // 相对目录：filesDir/sherpa_models/xxx
    val type: AiSubtitleModelType,
    val approxSizeMB: Int,               // 大致总大小（MB，用于 UI 预估）
    val languages: String,               // 支持语言
    val files: List<ModelFileSpec>,      // 完整文件规格（含 SHA256、多源 URL）
    val vadAsset: String = "silero_vad.onnx", // VAD 资源文件名
) {
    /** 总下载字节（必需文件） */
    val totalBytes: Long get() = files.filter { it.isRequired }.sumOf { it.size }

    /** 模型目录绝对路径 */
    fun modelDir(context: Context): java.io.File {
        val dir = java.io.File(context.filesDir, dir)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** 指定文件的绝对路径 */
    fun filePath(context: Context, fileName: String): String =
        java.io.File(modelDir(context), fileName).absolutePath

    /** 指定文件的 File 对象 */
    fun file(context: Context, fileName: String): java.io.File =
        java.io.File(modelDir(context), fileName)

    /** 获取 model 文件路径（单文件模型通用） */
    fun modelPath(context: Context): String = filePath(context, "model.int8.onnx")

    /** 获取 tokens 文件路径 */
    fun tokensPath(context: Context): String = filePath(context, "tokens.txt")

    /** 获取 VAD 文件路径（assets 或下载） */
    fun vadPath(context: Context): String = filePath(context, vadAsset)
}

object AiSubtitleModels {

    // 常用仓库基础 URL
    private const val MS_BASE = "https://www.modelscope.cn/models"
    private const val HF_BASE = "https://huggingface.co"
    private const val MIRROR_BASE = "https://hf-mirror.com"

    /** 构建下载 URL：魔塔 → 镜像 → HF */
    private fun downloadUrls(msOwner: String, msRepo: String, hfRepo: String, fileName: String): List<String> = listOf(
        "$MS_BASE/$msOwner/$msRepo/resolve/master/$fileName",
        "$MIRROR_BASE/$hfRepo/resolve/main/$fileName",
        "$HF_BASE/$hfRepo/resolve/main/$fileName"
    )

    val ALL: List<AiSubtitleModel> = listOf(
        // ===== SenseVoice (主力多语言) =====
        AiSubtitleModel(
            id = "sense-voice",
            displayName = "SenseVoice-Small（全能主力）",
            hint = "中/英/日/韩/粤 · 自带标点归一化，精度高、体积适中（推荐首选）",
            dir = "sherpa_models/sense-voice",
            type = AiSubtitleModelType.SENSE_VOICE,
            approxSizeMB = 240,
            languages = "中英日韩粤",
            files = listOf(
                ModelFileSpec(
                    name = "model.int8.onnx",
                    size = 229_686_720,
                    sha256 = "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue/resolve/master/model.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/model.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/model.int8.onnx"
                ),
                ModelFileSpec(
                    name = "tokens.txt",
                    size = 204_800,
                    sha256 = "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/2365baeacb507f821a0c8120fcee3d484dba7a07/tokens.txt"
                ),
                ModelFileSpec(
                    name = "silero_vad.onnx",
                    size = 2_327_524,
                    sha256 = "2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f",
                    primaryUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    mirrorUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    fallbackUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    isRequired = false  // VAD 可选，assets 中也有
                )
            )
        ),

        // ===== Parakeet TDT-CTC 0.6B (日语快速) =====
        AiSubtitleModel(
            id = "nemo-parakeet-tdt-ctc-0.6b-ja",
            displayName = "Parakeet TDT-CTC 0.6B（日语旗舰）",
            hint = "NVIDIA · CC-BY-4.0 · TDT-CTC 混合架构单文件，日语精度极高（建议 Wi-Fi）",
            dir = "sherpa_models/nemo-parakeet-tdt-ctc-0.6b-ja",
            type = AiSubtitleModelType.PARAKEET_TDT_CTC,
            approxSizeMB = 626,
            languages = "日语",
            files = listOf(
                ModelFileSpec(
                    name = "model.int8.onnx",
                    size = 655_542_604,
                    sha256 = "3addd00ef5bd1742078389e540b77394e4a508bdf2f4c9ad1b4a76d93e76598e",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja/resolve/master/model.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8/resolve/bef18eb066808c90bd0f5df5be685767b0732de8/model.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8/resolve/bef18eb066808c90bd0f5df5be685767b0732de8/model.int8.onnx"
                ),
                ModelFileSpec(
                    name = "tokens.txt",
                    size = 28_557,
                    sha256 = "732f64c53909f2620c713f4106b487d92e6f54a6915b3cd3d1dbd32f9f4f392a",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8/resolve/bef18eb066808c90bd0f5df5be685767b0732de8/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8/resolve/bef18eb066808c90bd0f5df5be685767b0732de8/tokens.txt"
                ),
                ModelFileSpec(
                    name = "silero_vad.onnx",
                    size = 2_327_524,
                    sha256 = "2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f",
                    primaryUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    mirrorUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    fallbackUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    isRequired = false
                )
            )
        ),

        // ===== Paraformer-Zh (中英专精) =====
        AiSubtitleModel(
            id = "paraformer-zh",
            displayName = "Paraformer-Large（中英专精）",
            hint = "阿里达摩院 · 国产剧/纪录片/综艺中英文识别准确率高",
            dir = "sherpa_models/paraformer-zh",
            type = AiSubtitleModelType.PARAFORMER,
            approxSizeMB = 228,
            languages = "中文普通话/英语",
            files = listOf(
                ModelFileSpec(
                    name = "model.int8.onnx",
                    size = 209_715_200,
                    sha256 = "TODO_SHA256", // 需补全
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-paraformer-zh/resolve/master/model.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09/resolve/main/model.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09/resolve/main/model.int8.onnx"
                ),
                ModelFileSpec(
                    name = "tokens.txt",
                    size = 51_200,
                    sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-paraformer-zh/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09/resolve/main/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09/resolve/main/tokens.txt"
                ),
                ModelFileSpec(
                    name = "silero_vad.onnx",
                    size = 2_327_524,
                    sha256 = "2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f",
                    primaryUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    mirrorUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    fallbackUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    isRequired = false
                )
            )
        ),

        // ===== Dolphin-Base (亚洲多语言) =====
        AiSubtitleModel(
            id = "dolphin-base",
            displayName = "Dolphin-Base（亚洲多语言）",
            hint = "清华 · 亚洲 40 语 + 22 中文方言 · 轻量 104MB（不支持英语）",
            dir = "sherpa_models/dolphin-base",
            type = AiSubtitleModelType.DOLPHIN,
            approxSizeMB = 104,
            languages = "亚洲40语+22中文方言",
            files = listOf(
                ModelFileSpec(
                    name = "model.int8.onnx",
                    size = 94_371_840,
                    sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02/resolve/master/model.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02/resolve/main/model.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02/resolve/main/model.int8.onnx"
                ),
                ModelFileSpec(
                    name = "tokens.txt",
                    size = 409_600,
                    sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02/resolve/main/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02/resolve/main/tokens.txt"
                ),
                ModelFileSpec(
                    name = "silero_vad.onnx",
                    size = 2_327_524,
                    sha256 = "2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f",
                    primaryUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    mirrorUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    fallbackUrl = "https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx",
                    isRequired = false
                )
            )
        ),

        // ===== Whisper 系列 (保留兼容，不推荐新用户) =====
        AiSubtitleModel(
            id = "whisper-tiny",
            displayName = "Whisper-Tiny（已弃用）",
            hint = "约 99 语言 · 103MB · sherpa-onnx 版本，建议改用 SenseVoice",
            dir = "sherpa_models/whisper-tiny",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 103,
            languages = "约 99 种语言",
            files = listOf(
                ModelFileSpec(
                    name = "tiny-encoder.int8.onnx", size = 12_937_772, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-tiny/resolve/master/tiny-encoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-encoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-encoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "tiny-decoder.int8.onnx", size = 89_855_401, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-tiny/resolve/master/tiny-decoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-decoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-decoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "tiny-tokens.txt", size = 816_730, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-tiny/resolve/master/tiny-tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-tokens.txt"
                )
            )
        ),
        AiSubtitleModel(
            id = "whisper-base",
            displayName = "Whisper-Base（已弃用）",
            hint = "约 99 语言 · 160MB · sherpa-onnx 版本，建议改用 SenseVoice",
            dir = "sherpa_models/whisper-base",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 160,
            languages = "约 99 种语言",
            files = listOf(
                ModelFileSpec(
                    name = "base-encoder.int8.onnx", size = 29_120_534, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-base/resolve/master/base-encoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-encoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-encoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "base-decoder.int8.onnx", size = 130_672_026, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-base/resolve/master/base-decoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-decoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-decoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "base-tokens.txt", size = 816_730, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-base/resolve/master/base-tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-tokens.txt"
                )
            )
        ),
        AiSubtitleModel(
            id = "whisper-small",
            displayName = "Whisper-Small（已弃用）",
            hint = "约 99 语言 · 375MB · sherpa-onnx 版本，建议改用 SenseVoice",
            dir = "sherpa_models/whisper-small",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 375,
            languages = "约 99 种语言",
            files = listOf(
                ModelFileSpec(
                    name = "small-encoder.int8.onnx", size = 112_442_483, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-small/resolve/master/small-encoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-small/resolve/main/small-encoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-small/resolve/main/small-encoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "small-decoder.int8.onnx", size = 262_226_114, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-small/resolve/master/small-decoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-small/resolve/main/small-decoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-small/resolve/main/small-decoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "small-tokens.txt", size = 816_730, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-small/resolve/master/small-tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-small/resolve/main/small-tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-small/resolve/main/small-tokens.txt"
                )
            )
        ),
        AiSubtitleModel(
            id = "whisper-turbo",
            displayName = "Whisper-Turbo（已弃用）",
            hint = "Large-v3-Turbo · 约 1GB · sherpa-onnx 版本，建议改用 SenseVoice",
            dir = "sherpa_models/whisper-turbo",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 1036,
            languages = "约 99 种语言",
            files = listOf(
                ModelFileSpec(
                    name = "turbo-encoder.int8.onnx", size = 674_716_297, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-turbo/resolve/master/turbo-encoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main/turbo-encoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main/turbo-encoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "turbo-decoder.int8.onnx", size = 361_080_764, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-turbo/resolve/master/turbo-decoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main/turbo-decoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main/turbo-decoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "turbo-tokens.txt", size = 816_730, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/pengzhendong/sherpa-onnx-whisper-turbo/resolve/master/turbo-tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main/turbo-tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-whisper-turbo/resolve/main/turbo-tokens.txt"
                )
            )
        ),

        // ===== NeMo FastConformer (欧美多语，已弃用 fp32 仓库) =====
        AiSubtitleModel(
            id = "nemo-fast-conformer-eu",
            displayName = "NeMo FastConformer（欧美·已弃用）",
            hint = "fp32 精度体积大、int8 仓库已下架，保留仅兼容旧下载",
            dir = "sherpa_models/nemo-fast-conformer-eu",
            type = AiSubtitleModelType.TRANSDUCER,
            approxSizeMB = 486,
            languages = "英法德西意俄乌波等10语",
            files = listOf(
                ModelFileSpec(
                    name = "tokens.txt", size = 10_240, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/tokens.txt"
                ),
                ModelFileSpec(
                    name = "joiner.onnx", size = 9_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/master/joiner.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/joiner.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/joiner.onnx"
                ),
                ModelFileSpec(
                    name = "decoder.onnx", size = 18_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/master/decoder.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/decoder.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/decoder.onnx"
                ),
                ModelFileSpec(
                    name = "encoder.onnx", size = 430_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/master/encoder.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/encoder.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k/resolve/main/encoder.onnx"
                )
            )
        ),

        // ===== Moonshine (英语极速) =====
        AiSubtitleModel(
            id = "moonshine-tiny-en",
            displayName = "Moonshine-Tiny（极速英语）",
            hint = "移动端极速英语模型 · 低功耗，适合生肉美剧/公开课",
            dir = "sherpa_models/moonshine-tiny-en",
            type = AiSubtitleModelType.MOONSHINE,
            approxSizeMB = 124,
            languages = "英语",
            files = listOf(
                ModelFileSpec(
                    name = "tokens.txt", size = 50_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/tokens.txt"
                ),
                ModelFileSpec(
                    name = "preprocess.onnx", size = 5_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/master/preprocess.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/preprocess.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/preprocess.onnx"
                ),
                ModelFileSpec(
                    name = "encode.int8.onnx", size = 15_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/master/encode.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/encode.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/encode.int8.onnx"
                ),
                ModelFileSpec(
                    name = "cached_decode.int8.onnx", size = 40_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/master/cached_decode.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/cached_decode.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/cached_decode.int8.onnx"
                ),
                ModelFileSpec(
                    name = "uncached_decode.int8.onnx", size = 45_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/master/uncached_decode.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/uncached_decode.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/uncached_decode.int8.onnx"
                )
            )
        ),

        // ===== Parakeet-TDT v3 (欧洲 25 语旗舰，Transducer) =====
        AiSubtitleModel(
            id = "nemo-parakeet-tdt-v3",
            displayName = "Parakeet-TDT v3（欧洲25语旗舰）",
            hint = "NVIDIA 旗舰 · 自带标点大小写，精度高体积大（建议 Wi-Fi）",
            dir = "sherpa_models/nemo-parakeet-tdt-v3",
            type = AiSubtitleModelType.TRANSDUCER,
            approxSizeMB = 671,
            languages = "全欧洲25语",
            files = listOf(
                ModelFileSpec(
                    name = "tokens.txt", size = 50_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/master/tokens.txt",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/tokens.txt",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/tokens.txt"
                ),
                ModelFileSpec(
                    name = "joiner.int8.onnx", size = 5_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/master/joiner.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/joiner.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/joiner.int8.onnx"
                ),
                ModelFileSpec(
                    name = "decoder.int8.onnx", size = 10_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/master/decoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/decoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/decoder.int8.onnx"
                ),
                ModelFileSpec(
                    name = "encoder.int8.onnx", size = 550_000_000, sha256 = "TODO_SHA256",
                    primaryUrl = "$MS_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/master/encoder.int8.onnx",
                    mirrorUrl = "$MIRROR_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/encoder.int8.onnx",
                    fallbackUrl = "$HF_BASE/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/resolve/main/encoder.int8.onnx"
                )
            )
        )
    )

    val DEFAULT: AiSubtitleModel = ALL.first()

    fun byId(id: String?): AiSubtitleModel = ALL.firstOrNull { it.id == id } ?: DEFAULT

    /**
     * 获取模型文件的所有下载地址（魔塔优先 → 镜像 → HF）
     * 兼容旧 ModelFile 与新 ModelFileSpec
     */
    @Suppress("DEPRECATION")
    fun downloadUrls(file: Any): List<String> = when (file) {
        is ModelFileSpec -> listOf(file.primaryUrl, file.mirrorUrl, file.fallbackUrl)
        is ModelFile -> {
            val ms = file.msRepo?.let { "https://www.modelscope.cn/models/${file.msOwner}/$it/resolve/master/${file.name}" }
            val hf = "https://huggingface.co/${file.hfRepo}/resolve/main/${file.name}"
            val mirror = "https://hf-mirror.com/${file.hfRepo}/resolve/main/${file.name}"
            listOfNotNull(ms, mirror, hf)
        }
        else -> emptyList()
    }

    /** @deprecated 旧版 ModelFile，仅为兼容旧代码 */
    @Deprecated("使用 ModelFileSpec", ReplaceWith("ModelFileSpec(...)"))
    data class ModelFile(
        val name: String,
        val minSize: Long,
        val hfRepo: String,
        val msRepo: String? = null,
        val msOwner: String = "pengzhendong"
    )
}