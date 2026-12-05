package com.viceren.tplayer.domain.ai

import java.util.Locale
import java.util.TimeZone

/**
 * AI 语音转字幕 —— 模型目录与下载地址构造。
 *
 * 移植自 NeoPlayer live.alist.mpv.repository.p016ai 的模型目录（6 个本地 ASR 模型），
 * 下载源：中国大陆优先 ModelScope → hf-mirror → HuggingFace，海外优先 HuggingFace。
 */
enum class AiSubtitleModelType {
    SENSE_VOICE, DOLPHIN, PARAFORMER, TRANSDUCER, MOONSHINE
}

data class AiSubtitleModel(
    val id: String,
    val displayName: String,
    val hint: String,
    val dir: String,
    val type: AiSubtitleModelType,
    val approxSizeMB: Int,
    val languages: String,
    val files: List<ModelFile>
) {
    data class ModelFile(
        val name: String,
        val minSize: Long,
        val hfRepo: String,
        val msRepo: String? = null
    )
}

object AiSubtitleModels {

    val ALL: List<AiSubtitleModel> = listOf(
        AiSubtitleModel(
            id = "sense-voice",
            displayName = "SenseVoice-Small",
            hint = "中 / 英 / 日 / 韩 / 粤 · 全能主力，自带标点与归一化（推荐）",
            dir = "sherpa_models/sense-voice",
            type = AiSubtitleModelType.SENSE_VOICE,
            approxSizeMB = 240,
            languages = "中英日韩粤",
            files = listOf(
                AiSubtitleModel.ModelFile(
                    "model.int8.onnx", 229686720,
                    "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17",
                    "pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue"
                ),
                AiSubtitleModel.ModelFile(
                    "tokens.txt", 204800,
                    "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17",
                    "pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue"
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
                    "csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02"
                ),
                AiSubtitleModel.ModelFile("tokens.txt", 409600, "csukuangfj/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02")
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
                AiSubtitleModel.ModelFile("model.int8.onnx", 209715200, "csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09", "pengzhendong/sherpa-onnx-paraformer-zh"),
                AiSubtitleModel.ModelFile("tokens.txt", 51200, "csukuangfj/sherpa-onnx-paraformer-zh-2024-03-09", "pengzhendong/sherpa-onnx-paraformer-zh")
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

    /** 单文件候选下载地址（按区域排序） */
    fun downloadUrls(file: AiSubtitleModel.ModelFile): List<String> {
        val ms = file.msRepo?.let { "https://www.modelscope.cn/models/$it/resolve/master/${file.name}" }
        val hf = "https://huggingface.co/${file.hfRepo}/resolve/main/${file.name}"
        val mirror = "https://hf-mirror.com/${file.hfRepo}/resolve/main/${file.name}"
        val cn = Locale.getDefault().country.equals("CN", true) ||
            TimeZone.getDefault().id in setOf("Asia/Shanghai", "Asia/Chongqing", "Asia/Harbin", "Asia/Urumqi")
        return if (cn) listOfNotNull(ms, mirror, hf) else listOfNotNull(hf, mirror, ms)
    }
}