package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineQwen3AsrModelConfig {
    private String convFrontend;
    private String decoder;
    private String encoder;
    private String hotwords;
    private int maxNewTokens;
    private int maxTotalLen;
    private int seed;
    private float temperature;
    private String tokenizer;
    private float topP;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getConvFrontend() {
        return this.convFrontend;
    }

    /* JADX INFO: renamed from: component10, reason: from getter */
    public final String getHotwords() {
        return this.hotwords;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getDecoder() {
        return this.decoder;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getTokenizer() {
        return this.tokenizer;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final int getMaxTotalLen() {
        return this.maxTotalLen;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final int getMaxNewTokens() {
        return this.maxNewTokens;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final float getTemperature() {
        return this.temperature;
    }

    /* JADX INFO: renamed from: component8, reason: from getter */
    public final float getTopP() {
        return this.topP;
    }

    /* JADX INFO: renamed from: component9, reason: from getter */
    public final int getSeed() {
        return this.seed;
    }

    public final OfflineQwen3AsrModelConfig copy(String convFrontend, String encoder, String decoder, String tokenizer, int maxTotalLen, int maxNewTokens, float temperature, float topP, int seed, String hotwords) {
        convFrontend.getClass();
        encoder.getClass();
        decoder.getClass();
        tokenizer.getClass();
        hotwords.getClass();
        return new OfflineQwen3AsrModelConfig(convFrontend, encoder, decoder, tokenizer, maxTotalLen, maxNewTokens, temperature, topP, seed, hotwords);
    }













    public final void setConvFrontend(String str) {
        str.getClass();
        this.convFrontend = str;
    }

    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setHotwords(String str) {
        str.getClass();
        this.hotwords = str;
    }

    public final void setMaxNewTokens(int i) {
        this.maxNewTokens = i;
    }

    public final void setMaxTotalLen(int i) {
        this.maxTotalLen = i;
    }

    public final void setSeed(int i) {
        this.seed = i;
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


    public OfflineQwen3AsrModelConfig(String str, String str2, String str3, String str4, int i, int i2, float f, float f2, int i3, String str5) {
        this.convFrontend = str == null ? "" : str;
        this.encoder = str2 == null ? "" : str2;
        this.decoder = str3 == null ? "" : str3;
        this.tokenizer = str4 == null ? "" : str4;
        this.maxTotalLen = i;
        this.maxNewTokens = i2;
        this.temperature = f;
        this.topP = f2;
        this.seed = i3;
        this.hotwords = str5 == null ? "" : str5;
    }

    public OfflineQwen3AsrModelConfig() {
        this(null, null, null, null, 0, 0, 0.0f, 0.0f, 0, null);
    }
}
