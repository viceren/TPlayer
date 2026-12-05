package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineModelConfig {
    private String bpeVocab;
    private OfflineCanaryModelConfig canary;
    private OfflineCohereTranscribeModelConfig cohereTranscribe;
    private boolean debug;
    private OfflineDolphinModelConfig dolphin;
    private OfflineFireRedAsrModelConfig fireRedAsr;
    private OfflineFireRedAsrCtcModelConfig fireRedAsrCtc;
    private OfflineFunAsrNanoModelConfig funasrNano;
    private OfflineMedAsrCtcModelConfig medasr;
    private String modelType;
    private String modelingUnit;
    private OfflineMoonshineModelConfig moonshine;
    private OfflineNemoEncDecCtcModelConfig nemo;
    private int numThreads;
    private OfflineOmnilingualAsrCtcModelConfig omnilingual;
    private OfflineParaformerModelConfig paraformer;
    private String provider;
    private OfflineQwen3AsrModelConfig qwen3Asr;
    private OfflineSenseVoiceModelConfig senseVoice;
    private String teleSpeech;
    private String tokens;
    private OfflineTransducerModelConfig transducer;
    private OfflineWenetCtcModelConfig wenetCtc;
    private OfflineWhisperModelConfig whisper;
    private OfflineZipformerCtcModelConfig zipformerCtc;

    /* JADX WARN: Illegal instructions before constructor call */
    /* JADX WARN: Multi-variable type inference failed */


    /* JADX INFO: renamed from: component1, reason: from getter */
    public final OfflineTransducerModelConfig getTransducer() {
        return this.transducer;
    }

    /* JADX INFO: renamed from: component10, reason: from getter */
    public final OfflineWenetCtcModelConfig getWenetCtc() {
        return this.wenetCtc;
    }

    /* JADX INFO: renamed from: component11, reason: from getter */
    public final OfflineOmnilingualAsrCtcModelConfig getOmnilingual() {
        return this.omnilingual;
    }

    /* JADX INFO: renamed from: component12, reason: from getter */
    public final OfflineMedAsrCtcModelConfig getMedasr() {
        return this.medasr;
    }

    /* JADX INFO: renamed from: component13, reason: from getter */
    public final OfflineFunAsrNanoModelConfig getFunasrNano() {
        return this.funasrNano;
    }

    /* JADX INFO: renamed from: component14, reason: from getter */
    public final OfflineQwen3AsrModelConfig getQwen3Asr() {
        return this.qwen3Asr;
    }

    /* JADX INFO: renamed from: component15, reason: from getter */
    public final OfflineFireRedAsrCtcModelConfig getFireRedAsrCtc() {
        return this.fireRedAsrCtc;
    }

    /* JADX INFO: renamed from: component16, reason: from getter */
    public final OfflineCanaryModelConfig getCanary() {
        return this.canary;
    }

    /* JADX INFO: renamed from: component17, reason: from getter */
    public final OfflineCohereTranscribeModelConfig getCohereTranscribe() {
        return this.cohereTranscribe;
    }

    /* JADX INFO: renamed from: component18, reason: from getter */
    public final String getTeleSpeech() {
        return this.teleSpeech;
    }

    /* JADX INFO: renamed from: component19, reason: from getter */
    public final int getNumThreads() {
        return this.numThreads;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final OfflineParaformerModelConfig getParaformer() {
        return this.paraformer;
    }

    /* JADX INFO: renamed from: component20, reason: from getter */
    public final boolean getDebug() {
        return this.debug;
    }

    /* JADX INFO: renamed from: component21, reason: from getter */
    public final String getProvider() {
        return this.provider;
    }

    /* JADX INFO: renamed from: component22, reason: from getter */
    public final String getModelType() {
        return this.modelType;
    }

    /* JADX INFO: renamed from: component23, reason: from getter */
    public final String getTokens() {
        return this.tokens;
    }

    /* JADX INFO: renamed from: component24, reason: from getter */
    public final String getModelingUnit() {
        return this.modelingUnit;
    }

    /* JADX INFO: renamed from: component25, reason: from getter */
    public final String getBpeVocab() {
        return this.bpeVocab;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final OfflineWhisperModelConfig getWhisper() {
        return this.whisper;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final OfflineFireRedAsrModelConfig getFireRedAsr() {
        return this.fireRedAsr;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final OfflineMoonshineModelConfig getMoonshine() {
        return this.moonshine;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final OfflineNemoEncDecCtcModelConfig getNemo() {
        return this.nemo;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final OfflineSenseVoiceModelConfig getSenseVoice() {
        return this.senseVoice;
    }

    /* JADX INFO: renamed from: component8, reason: from getter */
    public final OfflineDolphinModelConfig getDolphin() {
        return this.dolphin;
    }

    /* JADX INFO: renamed from: component9, reason: from getter */
    public final OfflineZipformerCtcModelConfig getZipformerCtc() {
        return this.zipformerCtc;
    }

    public final OfflineModelConfig copy(OfflineTransducerModelConfig transducer, OfflineParaformerModelConfig paraformer, OfflineWhisperModelConfig whisper, OfflineFireRedAsrModelConfig fireRedAsr, OfflineMoonshineModelConfig moonshine, OfflineNemoEncDecCtcModelConfig nemo, OfflineSenseVoiceModelConfig senseVoice, OfflineDolphinModelConfig dolphin, OfflineZipformerCtcModelConfig zipformerCtc, OfflineWenetCtcModelConfig wenetCtc, OfflineOmnilingualAsrCtcModelConfig omnilingual, OfflineMedAsrCtcModelConfig medasr, OfflineFunAsrNanoModelConfig funasrNano, OfflineQwen3AsrModelConfig qwen3Asr, OfflineFireRedAsrCtcModelConfig fireRedAsrCtc, OfflineCanaryModelConfig canary, OfflineCohereTranscribeModelConfig cohereTranscribe, String teleSpeech, int numThreads, boolean debug, String provider, String modelType, String tokens, String modelingUnit, String bpeVocab) {
        transducer.getClass();
        paraformer.getClass();
        whisper.getClass();
        fireRedAsr.getClass();
        moonshine.getClass();
        nemo.getClass();
        senseVoice.getClass();
        dolphin.getClass();
        zipformerCtc.getClass();
        wenetCtc.getClass();
        omnilingual.getClass();
        medasr.getClass();
        funasrNano.getClass();
        qwen3Asr.getClass();
        fireRedAsrCtc.getClass();
        canary.getClass();
        cohereTranscribe.getClass();
        teleSpeech.getClass();
        provider.getClass();
        modelType.getClass();
        tokens.getClass();
        modelingUnit.getClass();
        bpeVocab.getClass();
        return new OfflineModelConfig(transducer, paraformer, whisper, fireRedAsr, moonshine, nemo, senseVoice, dolphin, zipformerCtc, wenetCtc, omnilingual, medasr, funasrNano, qwen3Asr, fireRedAsrCtc, canary, cohereTranscribe, teleSpeech, numThreads, debug, provider, modelType, tokens, modelingUnit, bpeVocab);
    }



























    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v37, types: [int] */
    /* JADX WARN: Type inference failed for: r2v35, types: [int] */
    /* JADX WARN: Type inference failed for: r2v40 */
    /* JADX WARN: Type inference failed for: r2v41 */

    public final void setBpeVocab(String str) {
        str.getClass();
        this.bpeVocab = str;
    }

    public final void setCanary(OfflineCanaryModelConfig offlineCanaryModelConfig) {
        offlineCanaryModelConfig.getClass();
        this.canary = offlineCanaryModelConfig;
    }

    public final void setCohereTranscribe(OfflineCohereTranscribeModelConfig offlineCohereTranscribeModelConfig) {
        offlineCohereTranscribeModelConfig.getClass();
        this.cohereTranscribe = offlineCohereTranscribeModelConfig;
    }

    public final void setDebug(boolean z) {
        this.debug = z;
    }

    public final void setDolphin(OfflineDolphinModelConfig offlineDolphinModelConfig) {
        offlineDolphinModelConfig.getClass();
        this.dolphin = offlineDolphinModelConfig;
    }

    public final void setFireRedAsr(OfflineFireRedAsrModelConfig offlineFireRedAsrModelConfig) {
        offlineFireRedAsrModelConfig.getClass();
        this.fireRedAsr = offlineFireRedAsrModelConfig;
    }

    public final void setFireRedAsrCtc(OfflineFireRedAsrCtcModelConfig offlineFireRedAsrCtcModelConfig) {
        offlineFireRedAsrCtcModelConfig.getClass();
        this.fireRedAsrCtc = offlineFireRedAsrCtcModelConfig;
    }

    public final void setFunasrNano(OfflineFunAsrNanoModelConfig offlineFunAsrNanoModelConfig) {
        offlineFunAsrNanoModelConfig.getClass();
        this.funasrNano = offlineFunAsrNanoModelConfig;
    }

    public final void setMedasr(OfflineMedAsrCtcModelConfig offlineMedAsrCtcModelConfig) {
        offlineMedAsrCtcModelConfig.getClass();
        this.medasr = offlineMedAsrCtcModelConfig;
    }

    public final void setModelType(String str) {
        str.getClass();
        this.modelType = str;
    }

    public final void setModelingUnit(String str) {
        str.getClass();
        this.modelingUnit = str;
    }

    public final void setMoonshine(OfflineMoonshineModelConfig offlineMoonshineModelConfig) {
        offlineMoonshineModelConfig.getClass();
        this.moonshine = offlineMoonshineModelConfig;
    }

    public final void setNemo(OfflineNemoEncDecCtcModelConfig offlineNemoEncDecCtcModelConfig) {
        offlineNemoEncDecCtcModelConfig.getClass();
        this.nemo = offlineNemoEncDecCtcModelConfig;
    }

    public final void setNumThreads(int i) {
        this.numThreads = i;
    }

    public final void setOmnilingual(OfflineOmnilingualAsrCtcModelConfig offlineOmnilingualAsrCtcModelConfig) {
        offlineOmnilingualAsrCtcModelConfig.getClass();
        this.omnilingual = offlineOmnilingualAsrCtcModelConfig;
    }

    public final void setParaformer(OfflineParaformerModelConfig offlineParaformerModelConfig) {
        offlineParaformerModelConfig.getClass();
        this.paraformer = offlineParaformerModelConfig;
    }

    public final void setProvider(String str) {
        str.getClass();
        this.provider = str;
    }

    public final void setQwen3Asr(OfflineQwen3AsrModelConfig offlineQwen3AsrModelConfig) {
        offlineQwen3AsrModelConfig.getClass();
        this.qwen3Asr = offlineQwen3AsrModelConfig;
    }

    public final void setSenseVoice(OfflineSenseVoiceModelConfig offlineSenseVoiceModelConfig) {
        offlineSenseVoiceModelConfig.getClass();
        this.senseVoice = offlineSenseVoiceModelConfig;
    }

    public final void setTeleSpeech(String str) {
        str.getClass();
        this.teleSpeech = str;
    }

    public final void setTokens(String str) {
        str.getClass();
        this.tokens = str;
    }

    public final void setTransducer(OfflineTransducerModelConfig offlineTransducerModelConfig) {
        offlineTransducerModelConfig.getClass();
        this.transducer = offlineTransducerModelConfig;
    }

    public final void setWenetCtc(OfflineWenetCtcModelConfig offlineWenetCtcModelConfig) {
        offlineWenetCtcModelConfig.getClass();
        this.wenetCtc = offlineWenetCtcModelConfig;
    }

    public final void setWhisper(OfflineWhisperModelConfig offlineWhisperModelConfig) {
        offlineWhisperModelConfig.getClass();
        this.whisper = offlineWhisperModelConfig;
    }

    public final void setZipformerCtc(OfflineZipformerCtcModelConfig offlineZipformerCtcModelConfig) {
        offlineZipformerCtcModelConfig.getClass();
        this.zipformerCtc = offlineZipformerCtcModelConfig;
    }


    public OfflineModelConfig(OfflineTransducerModelConfig offlineTransducerModelConfig, OfflineParaformerModelConfig offlineParaformerModelConfig, OfflineWhisperModelConfig offlineWhisperModelConfig, OfflineFireRedAsrModelConfig offlineFireRedAsrModelConfig, OfflineMoonshineModelConfig offlineMoonshineModelConfig, OfflineNemoEncDecCtcModelConfig offlineNemoEncDecCtcModelConfig, OfflineSenseVoiceModelConfig offlineSenseVoiceModelConfig, OfflineDolphinModelConfig offlineDolphinModelConfig, OfflineZipformerCtcModelConfig offlineZipformerCtcModelConfig, OfflineWenetCtcModelConfig offlineWenetCtcModelConfig, OfflineOmnilingualAsrCtcModelConfig offlineOmnilingualAsrCtcModelConfig, OfflineMedAsrCtcModelConfig offlineMedAsrCtcModelConfig, OfflineFunAsrNanoModelConfig offlineFunAsrNanoModelConfig, OfflineQwen3AsrModelConfig offlineQwen3AsrModelConfig, OfflineFireRedAsrCtcModelConfig offlineFireRedAsrCtcModelConfig, OfflineCanaryModelConfig offlineCanaryModelConfig, OfflineCohereTranscribeModelConfig offlineCohereTranscribeModelConfig, String str, int i, boolean z, String str2, String str3, String str4, String str5, String str6) {
        // 反编译还原时丢失了 Kotlin 默认参数合成构造器。JNI 会逐个读取全部
        // 子配置对象，因此这里把 null 统一替换为上游等价的空配置，避免 NPE
        // 或 GetObjectClass(null) 导致的原生崩溃。
        if (offlineTransducerModelConfig == null) {
            offlineTransducerModelConfig = new OfflineTransducerModelConfig("", "", "", new QnnConfig());
        }
        if (offlineParaformerModelConfig == null) {
            offlineParaformerModelConfig = new OfflineParaformerModelConfig("", new QnnConfig());
        }
        if (offlineWhisperModelConfig == null) {
            offlineWhisperModelConfig = new OfflineWhisperModelConfig("", "", "en", "transcribe", 1000, false, false);
        }
        if (offlineFireRedAsrModelConfig == null) {
            offlineFireRedAsrModelConfig = new OfflineFireRedAsrModelConfig("", "");
        }
        if (offlineMoonshineModelConfig == null) {
            offlineMoonshineModelConfig = new OfflineMoonshineModelConfig("", "", "", "", "");
        }
        if (offlineNemoEncDecCtcModelConfig == null) {
            offlineNemoEncDecCtcModelConfig = new OfflineNemoEncDecCtcModelConfig("");
        }
        if (offlineSenseVoiceModelConfig == null) {
            offlineSenseVoiceModelConfig = new OfflineSenseVoiceModelConfig("", "", true, new QnnConfig());
        }
        if (offlineDolphinModelConfig == null) {
            offlineDolphinModelConfig = new OfflineDolphinModelConfig("");
        }
        if (offlineZipformerCtcModelConfig == null) {
            offlineZipformerCtcModelConfig = new OfflineZipformerCtcModelConfig("", new QnnConfig());
        }
        if (offlineWenetCtcModelConfig == null) {
            offlineWenetCtcModelConfig = new OfflineWenetCtcModelConfig("");
        }
        if (offlineOmnilingualAsrCtcModelConfig == null) {
            offlineOmnilingualAsrCtcModelConfig = new OfflineOmnilingualAsrCtcModelConfig("");
        }
        if (offlineMedAsrCtcModelConfig == null) {
            offlineMedAsrCtcModelConfig = new OfflineMedAsrCtcModelConfig("");
        }
        if (offlineFunAsrNanoModelConfig == null) {
            offlineFunAsrNanoModelConfig = new OfflineFunAsrNanoModelConfig(
                "", "", "", "", "You are a helpful assistant.", "语音转写：",
                512, 1.0e-6f, 0.8f, 42, "", true, ""
            );
        }
        if (offlineQwen3AsrModelConfig == null) {
            offlineQwen3AsrModelConfig = new OfflineQwen3AsrModelConfig(
                "", "", "", "", 512, 128, 1.0e-6f, 0.8f, 42, ""
            );
        }
        if (offlineFireRedAsrCtcModelConfig == null) {
            offlineFireRedAsrCtcModelConfig = new OfflineFireRedAsrCtcModelConfig("");
        }
        if (offlineCanaryModelConfig == null) {
            offlineCanaryModelConfig = new OfflineCanaryModelConfig("", "", "en", "en", true);
        }
        if (offlineCohereTranscribeModelConfig == null) {
            offlineCohereTranscribeModelConfig = new OfflineCohereTranscribeModelConfig("", "", "", true, true);
        }
        if (str == null) str = "";
        if (str2 == null) str2 = "cpu";
        if (str3 == null) str3 = "";
        if (str4 == null) str4 = "";
        if (str5 == null) str5 = "";
        if (str6 == null) str6 = "";
        if (i < 1) i = 1;
        offlineTransducerModelConfig.getClass();
        offlineParaformerModelConfig.getClass();
        offlineWhisperModelConfig.getClass();
        offlineFireRedAsrModelConfig.getClass();
        offlineMoonshineModelConfig.getClass();
        offlineNemoEncDecCtcModelConfig.getClass();
        offlineSenseVoiceModelConfig.getClass();
        offlineDolphinModelConfig.getClass();
        offlineZipformerCtcModelConfig.getClass();
        offlineWenetCtcModelConfig.getClass();
        offlineOmnilingualAsrCtcModelConfig.getClass();
        offlineMedAsrCtcModelConfig.getClass();
        offlineFunAsrNanoModelConfig.getClass();
        offlineQwen3AsrModelConfig.getClass();
        offlineFireRedAsrCtcModelConfig.getClass();
        offlineCanaryModelConfig.getClass();
        offlineCohereTranscribeModelConfig.getClass();
        str.getClass();
        str2.getClass();
        str3.getClass();
        this.transducer = offlineTransducerModelConfig;
        this.paraformer = offlineParaformerModelConfig;
        this.whisper = offlineWhisperModelConfig;
        this.fireRedAsr = offlineFireRedAsrModelConfig;
        this.moonshine = offlineMoonshineModelConfig;
        this.nemo = offlineNemoEncDecCtcModelConfig;
        this.senseVoice = offlineSenseVoiceModelConfig;
        this.dolphin = offlineDolphinModelConfig;
        this.zipformerCtc = offlineZipformerCtcModelConfig;
        this.wenetCtc = offlineWenetCtcModelConfig;
        this.omnilingual = offlineOmnilingualAsrCtcModelConfig;
        this.medasr = offlineMedAsrCtcModelConfig;
        this.funasrNano = offlineFunAsrNanoModelConfig;
        this.qwen3Asr = offlineQwen3AsrModelConfig;
        this.fireRedAsrCtc = offlineFireRedAsrCtcModelConfig;
        this.canary = offlineCanaryModelConfig;
        this.cohereTranscribe = offlineCohereTranscribeModelConfig;
        this.teleSpeech = str;
        this.numThreads = i;
        this.debug = z;
        this.provider = str2;
        this.modelType = str3;
        this.tokens = str4;
        this.modelingUnit = str5;
        this.bpeVocab = str6;
    }

    public OfflineModelConfig() {
        this(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, 0, false, null, null, null, null, null);
    }
}
