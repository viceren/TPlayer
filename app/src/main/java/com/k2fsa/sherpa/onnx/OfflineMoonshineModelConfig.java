package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineMoonshineModelConfig {
    private String cachedDecoder;
    private String encoder;
    private String mergedDecoder;
    private String preprocessor;
    private String uncachedDecoder;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getPreprocessor() {
        return this.preprocessor;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getUncachedDecoder() {
        return this.uncachedDecoder;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getCachedDecoder() {
        return this.cachedDecoder;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final String getMergedDecoder() {
        return this.mergedDecoder;
    }

    public final OfflineMoonshineModelConfig copy(String preprocessor, String encoder, String uncachedDecoder, String cachedDecoder, String mergedDecoder) {
        preprocessor.getClass();
        encoder.getClass();
        uncachedDecoder.getClass();
        cachedDecoder.getClass();
        mergedDecoder.getClass();
        return new OfflineMoonshineModelConfig(preprocessor, encoder, uncachedDecoder, cachedDecoder, mergedDecoder);
    }








    public final void setCachedDecoder(String str) {
        str.getClass();
        this.cachedDecoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setMergedDecoder(String str) {
        str.getClass();
        this.mergedDecoder = str;
    }

    public final void setPreprocessor(String str) {
        str.getClass();
        this.preprocessor = str;
    }

    public final void setUncachedDecoder(String str) {
        str.getClass();
        this.uncachedDecoder = str;
    }


    public OfflineMoonshineModelConfig(String str, String str2, String str3, String str4, String str5) {
        this.preprocessor = str == null ? "" : str;
        this.encoder = str2 == null ? "" : str2;
        this.uncachedDecoder = str3 == null ? "" : str3;
        this.cachedDecoder = str4 == null ? "" : str4;
        this.mergedDecoder = str5 == null ? "" : str5;
    }

    public OfflineMoonshineModelConfig() {
        this(null, null, null, null, null);
    }
}
