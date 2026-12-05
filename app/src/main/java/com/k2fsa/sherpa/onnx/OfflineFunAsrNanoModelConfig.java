package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineFunAsrNanoModelConfig {
    private String embedding;
    private String encoderAdaptor;
    private String hotwords;
    private boolean itn;
    private String language;
    private String llm;
    private int maxNewTokens;
    private int seed;
    private String systemPrompt;
    private float temperature;
    private String tokenizer;
    private float topP;
    private String userPrompt;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getEncoderAdaptor() {
        return this.encoderAdaptor;
    }

    /* JADX INFO: renamed from: component10, reason: from getter */
    public final int getSeed() {
        return this.seed;
    }

    /* JADX INFO: renamed from: component11, reason: from getter */
    public final String getLanguage() {
        return this.language;
    }

    /* JADX INFO: renamed from: component12, reason: from getter */
    public final boolean getItn() {
        return this.itn;
    }

    /* JADX INFO: renamed from: component13, reason: from getter */
    public final String getHotwords() {
        return this.hotwords;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getLlm() {
        return this.llm;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getEmbedding() {
        return this.embedding;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getTokenizer() {
        return this.tokenizer;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final String getSystemPrompt() {
        return this.systemPrompt;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final String getUserPrompt() {
        return this.userPrompt;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final int getMaxNewTokens() {
        return this.maxNewTokens;
    }

    /* JADX INFO: renamed from: component8, reason: from getter */
    public final float getTemperature() {
        return this.temperature;
    }

    /* JADX INFO: renamed from: component9, reason: from getter */
    public final float getTopP() {
        return this.topP;
    }

    public final OfflineFunAsrNanoModelConfig copy(String encoderAdaptor, String llm, String embedding, String tokenizer, String systemPrompt, String userPrompt, int maxNewTokens, float temperature, float topP, int seed, String language, boolean itn, String hotwords) {
        userPrompt.getClass();
        language.getClass();
        hotwords.getClass();
        return new OfflineFunAsrNanoModelConfig(encoderAdaptor, llm, embedding, tokenizer, systemPrompt, userPrompt, maxNewTokens, temperature, topP, seed, language, itn, hotwords);
    }















    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v13, types: [int] */
    /* JADX WARN: Type inference failed for: r2v11, types: [int] */
    /* JADX WARN: Type inference failed for: r2v12 */
    /* JADX WARN: Type inference failed for: r2v13 */

    public final void setEmbedding(String str) {
        str.getClass();
        this.embedding = str;
    }

    public final void setEncoderAdaptor(String str) {
        str.getClass();
        this.encoderAdaptor = str;
    }

    public final void setHotwords(String str) {
        str.getClass();
        this.hotwords = str;
    }

    public final void setItn(boolean z) {
        this.itn = z;
    }

    public final void setLanguage(String str) {
        str.getClass();
        this.language = str;
    }

    public final void setLlm(String str) {
        str.getClass();
        this.llm = str;
    }

    public final void setMaxNewTokens(int i) {
        this.maxNewTokens = i;
    }

    public final void setSeed(int i) {
        this.seed = i;
    }

    public final void setSystemPrompt(String str) {
        str.getClass();
        this.systemPrompt = str;
    }

    public final void setTemperature(float f) {
        this.temperature = f;
    }

    public final void setTokenizer(String str) {
        str.getClass();
        this.tokenizer = str;
    }

    public final void setTopP(float f) {
        this.topP = f;
    }

    public final void setUserPrompt(String str) {
        str.getClass();
        this.userPrompt = str;
    }


    public OfflineFunAsrNanoModelConfig(String str, String str2, String str3, String str4, String str5, String str6, int i, float f, float f2, int i2, String str7, boolean z, String str8) {
        this.encoderAdaptor = str == null ? "" : str;
        this.llm = str2 == null ? "" : str2;
        this.embedding = str3 == null ? "" : str3;
        this.tokenizer = str4 == null ? "" : str4;
        this.systemPrompt = str5 == null ? "" : str5;
        this.userPrompt = str6 == null ? "" : str6;
        this.maxNewTokens = i;
        this.temperature = f;
        this.topP = f2;
        this.seed = i2;
        this.language = str7 == null ? "" : str7;
        this.itn = z;
        this.hotwords = str8 == null ? "" : str8;
    }

    public OfflineFunAsrNanoModelConfig() {
        this(null, null, null, null, null, null, 0, 0.0f, 0.0f, 0, null, false, null);
    }
}
