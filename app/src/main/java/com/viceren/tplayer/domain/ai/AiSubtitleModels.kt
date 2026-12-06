package com.viceren.tplayer.domain.ai

/**
 * AI 语音转字幕 —— 模型目录与下载地址构造。
 *
 * 移植自 NeoPlayer live.alist.mpv.repository.p016ai 的模型目录（6 个本地 ASR 模型），
 * 下载源：ModelScope（魔塔社区，优先）→ hf-mirror → HuggingFace；无魔塔仓库的模型仅走 HF。
 */
enum class AiSubtitleModelType {
    SENSE_VOICE, DOLPHIN, PARAFORMER, TRANSDUCER, MOONSHINE, WHISPER,
    // NeMo 编码器-解码器 CTC（单文件 model.onnx），如 Parakeet TDT-CTC
    NEMO_CTC
}

data class AiSubtitleModel(
    val id: String,
    val displayName: String,
    val hint: String,
    val dir: String,
    val type: AiSubtitleModelType,
    val approxSizeMB: Int,
    val languages: String,
    val files: List<ModelFile>,
    // 模型可确定的源语言（ISO 639-1）；多语或自动检测模型为 null
    val sourceLanguage: String? = null,
) {
    data class ModelFile(
        val name: String,
        val minSize: Long,
        val hfRepo: String,
        val msRepo: String? = null,
        // 魔塔社区的组织/用户；仅当 msRepo 非空时生效
        val msOwner: String = "pengzhendong",
        // 上游锁定的精确字节数（0 表示仅校验 minSize）；来源于 Muum Player 模型清单
        val exactSize: Long = 0L,
        // 上游锁定的 SHA-256（空表示跳过校验）；Muum 对每个模型文件均做强校验
        val sha256: String = "",
        // HuggingFace 锁定 commit（对齐 Muum 的 resolve/<commit> 固定版本下载）
        val hfRevision: String = "",
    )
}

object AiSubtitleModels {

    val ALL: List<AiSubtitleModel> = listOf(
        AiSubtitleModel(
            id = "whisper-tiny",
            displayName = "Whisper-Tiny",
            hint = "约 99 种语言 · 约 103MB，速度最快，适合低配设备/快速预览",
            dir = "sherpa_models/whisper-tiny",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 103,
            languages = "约 99 种语言",
            files = listOf(
                AiSubtitleModel.ModelFile("tiny-encoder.int8.onnx", 12_937_772, "csukuangfj/sherpa-onnx-whisper-tiny", "pengzhendong/sherpa-onnx-whisper-tiny"),
                AiSubtitleModel.ModelFile("tiny-decoder.int8.onnx", 89_855_401, "csukuangfj/sherpa-onnx-whisper-tiny", "pengzhendong/sherpa-onnx-whisper-tiny"),
                AiSubtitleModel.ModelFile("tiny-tokens.txt", 816_730, "csukuangfj/sherpa-onnx-whisper-tiny", "pengzhendong/sherpa-onnx-whisper-tiny")
            )
        ),
        AiSubtitleModel(
            id = "whisper-base",
            displayName = "Whisper-Base",
            hint = "约 99 种语言 · 约 160MB，速度与多语言覆盖均衡",
            dir = "sherpa_models/whisper-base",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 160,
            languages = "约 99 种语言",
            files = listOf(
                AiSubtitleModel.ModelFile("base-encoder.int8.onnx", 29_120_534, "csukuangfj/sherpa-onnx-whisper-base", "pengzhendong/sherpa-onnx-whisper-base"),
                AiSubtitleModel.ModelFile("base-decoder.int8.onnx", 130_672_026, "csukuangfj/sherpa-onnx-whisper-base", "pengzhendong/sherpa-onnx-whisper-base"),
                AiSubtitleModel.ModelFile("base-tokens.txt", 816_730, "csukuangfj/sherpa-onnx-whisper-base", "pengzhendong/sherpa-onnx-whisper-base")
            )
        ),
        AiSubtitleModel(
            id = "whisper-small",
            displayName = "Whisper-Small",
            hint = "约 99 种语言 · 约 375MB，多语言精度明显优于 Base（推荐）",
            dir = "sherpa_models/whisper-small",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 375,
            languages = "约 99 种语言",
            files = listOf(
                AiSubtitleModel.ModelFile("small-encoder.int8.onnx", 112_442_483, "csukuangfj/sherpa-onnx-whisper-small", "pengzhendong/sherpa-onnx-whisper-small"),
                AiSubtitleModel.ModelFile("small-decoder.int8.onnx", 262_226_114, "csukuangfj/sherpa-onnx-whisper-small", "pengzhendong/sherpa-onnx-whisper-small"),
                AiSubtitleModel.ModelFile("small-tokens.txt", 816_730, "csukuangfj/sherpa-onnx-whisper-small", "pengzhendong/sherpa-onnx-whisper-small")
            )
        ),
        AiSubtitleModel(
            id = "whisper-turbo",
            displayName = "Whisper-Turbo（旗舰）",
            hint = "Large-v3-Turbo · 约 1GB，多语言精度最高，建议 Wi-Fi 下载",
            dir = "sherpa_models/whisper-turbo",
            type = AiSubtitleModelType.WHISPER,
            approxSizeMB = 1036,
            languages = "约 99 种语言",
            files = listOf(
                AiSubtitleModel.ModelFile("turbo-encoder.int8.onnx", 674_716_297, "csukuangfj/sherpa-onnx-whisper-turbo", "pengzhendong/sherpa-onnx-whisper-turbo"),
                AiSubtitleModel.ModelFile("turbo-decoder.int8.onnx", 361_080_764, "csukuangfj/sherpa-onnx-whisper-turbo", "pengzhendong/sherpa-onnx-whisper-turbo"),
                AiSubtitleModel.ModelFile("turbo-tokens.txt", 816_730, "csukuangfj/sherpa-onnx-whisper-turbo", "pengzhendong/sherpa-onnx-whisper-turbo")
            )
        ),
        AiSubtitleModel(
            id = "sense-voice",
            displayName = "SenseVoice-Small",
            hint = "中 / 英 / 日 / 韩 / 粤 · 全能主力，自带标点与归一化（推荐，Muum 同款锁定版本）",
            dir = "sherpa_models/sense-voice",
            type = AiSubtitleModelType.SENSE_VOICE,
            approxSizeMB = 240,
            languages = "中英日韩粤",
            files = listOf(
                AiSubtitleModel.ModelFile(
                    "model.int8.onnx", 229686720,
                    "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17",
                    "pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue",
                    exactSize = 239_233_841L,
                    sha256 = "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51",
                    hfRevision = "2365baeacb507f821a0c8120fcee3d484dba7a07",
                ),
                AiSubtitleModel.ModelFile(
                    "tokens.txt", 204800,
                    "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17",
                    "pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue",
                    exactSize = 315_894L,
                    sha256 = "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc",
                    hfRevision = "2365baeacb507f821a0c8120fcee3d484dba7a07",
                )
            )
        ),
        AiSubtitleModel(
            id = "dolphin-base",
            displayName = "Dolphin-Base（清华）",
            hint = "亚洲 40 语 + 22 种中文方言 · 约 104MB 轻量，自动语种识别（不支持英语）",
            dir = "sherpa_models/dolphin-base",
            type = AiSubtitleModelType.DOLPHIN,
            approxSizeMB = 104,
            languages = "亚洲40语+22中文方言",
            files = listOf(
                AiSubtitleModel.ModelFile(
                    "model.int8.onnx", 94371840,
                    "csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02",
                    "csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02",
                    "csukuangfj"
                ),
                AiSubtitleModel.ModelFile(
                    "tokens.txt", 409600,
                    "csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02",
                    "csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02",
                    "csukuangfj"
                )
            )
        ),
        AiSubtitleModel(
            id = "paraformer-zh",
            displayName = "Paraformer-Large（中英专精）",
            hint = "阿里达摩院中英模型 · 国产剧/纪录片/综艺字准率高",
            dir = "sherpa_models/paraformer-zh",
            type = AiSubtitleModelType.PARAFORMER,
            approxSizeMB = 228,
            languages = "中文普通话/英语",
            files = listOf(
                AiSubtitleModel.ModelFile(
                    "model.int8.onnx", 209715200,
                    "csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09",
                    "pengzhendong/sherpa-onnx-paraformer-zh"
                ),
                AiSubtitleModel.ModelFile(
                    "tokens.txt", 51200,
                    "csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09",
                    "pengzhendong/sherpa-onnx-paraformer-zh"
                )
            )
        ),
        AiSubtitleModel(
            id = "nemo-fast-conformer-eu",
            displayName = "NeMo FastConformer（欧美）",
            hint = "NVIDIA 欧美多语模型 · fp32 精度，体积较大（原 int8 仓库已下架）",
            dir = "sherpa_models/nemo-fast-conformer-eu",
            type = AiSubtitleModelType.TRANSDUCER,
            approxSizeMB = 486,
            languages = "英法德西意俄乌波等10语",
            files = listOf(
                AiSubtitleModel.ModelFile("tokens.txt", 10240, "csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k"),
                AiSubtitleModel.ModelFile("joiner.onnx", 9000000, "csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k"),
                AiSubtitleModel.ModelFile("decoder.onnx", 18000000, "csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k"),
                AiSubtitleModel.ModelFile("encoder.onnx", 430000000, "csukuangfj/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k")
            )
        ),
        AiSubtitleModel(
            id = "moonshine-tiny-en",
            displayName = "Moonshine-Tiny（极速英语）",
            hint = "移动端极速英语模型 · 低功耗，适合生肉美剧/公开课",
            dir = "sherpa_models/moonshine-tiny-en",
            type = AiSubtitleModelType.MOONSHINE,
            approxSizeMB = 124,
            languages = "英语",
            sourceLanguage = "en",
            files = listOf(
                AiSubtitleModel.ModelFile("tokens.txt", 50000, "csukuangfj/sherpa-onnx-moonshine-tiny-en-int8"),
                AiSubtitleModel.ModelFile("preprocess.onnx", 5000000, "csukuangfj/sherpa-onnx-moonshine-tiny-en-int8"),
                AiSubtitleModel.ModelFile("encode.int8.onnx", 15000000, "csukuangfj/sherpa-onnx-moonshine-tiny-en-int8"),
                AiSubtitleModel.ModelFile("cached_decode.int8.onnx", 40000000, "csukuangfj/sherpa-onnx-moonshine-tiny-en-int8"),
                AiSubtitleModel.ModelFile("uncached_decode.int8.onnx", 45000000, "csukuangfj/sherpa-onnx-moonshine-tiny-en-int8")
            )
        ),
        AiSubtitleModel(
            id = "nemo-parakeet-tdt-v3",
            displayName = "Parakeet-TDT v3（欧洲25语旗舰）",
            hint = "NVIDIA 旗舰 · 自带标点大小写，精度高体积大（建议 Wi-Fi）",
            dir = "sherpa_models/nemo-parakeet-tdt-v3",
            type = AiSubtitleModelType.TRANSDUCER,
            approxSizeMB = 671,
            languages = "全欧洲25语",
            files = listOf(
                AiSubtitleModel.ModelFile("tokens.txt", 50000, "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"),
                AiSubtitleModel.ModelFile("joiner.int8.onnx", 5000000, "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"),
                AiSubtitleModel.ModelFile("decoder.int8.onnx", 10000000, "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"),
                AiSubtitleModel.ModelFile("encoder.int8.onnx", 550000000, "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8")
            )
        ),
        AiSubtitleModel(
            id = "nemo-parakeet-tdt-ctc-0.6b-ja",
            displayName = "Parakeet TDT-CTC 0.6B（NVIDIA · CC-BY-4.0）",
            hint = "NVIDIA 日语旗舰 · TDT-CTC 混合架构单文件模型，日语精度高、体积大（建议 Wi-Fi）",
            dir = "sherpa_models/nemo-parakeet-tdt-ctc-0.6b-ja",
            type = AiSubtitleModelType.NEMO_CTC,
            approxSizeMB = 626,
            languages = "日语",
            sourceLanguage = "ja",
            files = listOf(
                AiSubtitleModel.ModelFile(
                    "model.int8.onnx", 650000000, "csukuangfj/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8",
                    exactSize = 655_542_604L,
                    sha256 = "3addd00ef5bd1742078389e540b77394e4a508bdf2f4c9ad1b4a76d93e76598e",
                    hfRevision = "bef18eb066808c90bd0f5df5be685767b0732de8",
                ),
                AiSubtitleModel.ModelFile(
                    "tokens.txt", 20000, "csukuangfj/sherpa-onnx-nemo-parakeet-tdt_ctc-0.6b-ja-35000-int8",
                    exactSize = 28_557L,
                    sha256 = "732f64c53909f2620c713f4106b487d92e6f54a6915b3cd3d1dbd32f9f4f392a",
                    hfRevision = "bef18eb066808c90bd0f5df5be685767b0732de8",
                )
            )
        )
    )

    val DEFAULT: AiSubtitleModel = ALL.first()

    fun byId(id: String?): AiSubtitleModel = ALL.firstOrNull { it.id == id } ?: DEFAULT

    /** 模型文件目录：context.filesDir/<dir> */
    fun modelDir(context: android.content.Context, model: AiSubtitleModel): java.io.File {
        val dir = java.io.File(context.filesDir, model.dir)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * 单文件候选下载地址。
     *
     * 有魔塔仓库时始终优先走 modelscope.cn（国内直连最快），其次 HuggingFace 镜像，最后 huggingface.co。
     * 指定了 hfRevision 时 HF 源改用锁定 commit（resolve/<commit>/），保证拿到与 Muum 校验值一致的字节。
     */
    fun downloadUrls(file: AiSubtitleModel.ModelFile): List<String> {
        val ms = file.msRepo?.let {
            "https://www.modelscope.cn/models/${file.msOwner}/$it/resolve/master/${file.name}"
        }
        val ref = file.hfRevision.ifBlank { "main" }
        val hf = "https://huggingface.co/${file.hfRepo}/resolve/$ref/${file.name}"
        val mirror = "https://hf-mirror.com/${file.hfRepo}/resolve/$ref/${file.name}"
        return listOfNotNull(ms, mirror, hf)
    }
}