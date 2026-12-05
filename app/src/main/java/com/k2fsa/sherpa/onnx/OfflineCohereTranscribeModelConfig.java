package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineCohereTranscribeModelConfig {
    private String decoder;
    private String encoder;
    private String language;
    private boolean useItn;
    private boolean usePunct;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getDecoder() {
        return this.decoder;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getLanguage() {
        return this.language;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final boolean getUsePunct() {
        return this.usePunct;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final boolean getUseItn() {
        return this.useItn;
    }

    public final OfflineCohereTranscribeModelConfig copy(String encoder, String decoder, String language, boolean usePunct, boolean useItn) {
        encoder.getClass();
        decoder.getClass();
        language.getClass();
        return new OfflineCohereTranscribeModelConfig(encoder, decoder, language, usePunct, useItn);
    }







    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v5, types: [int] */
    /* JADX WARN: Type inference failed for: r0v7, types: [int] */
    /* JADX WARN: Type inference failed for: r2v3, types: [int] */
    /* JADX WARN: Type inference failed for: r2v4 */
    /* JADX WARN: Type inference failed for: r2v5 */
    /* JADX WARN: Type inference failed for: r3v0 */
    /* JADX WARN: Type inference failed for: r3v1, types: [int] */
    /* JADX WARN: Type inference failed for: r3v2 */

    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setLanguage(String str) {
        str.getClass();
        this.language = str;
    }

    public final void setUseItn(boolean z) {
        this.useItn = z;
    }

    public final void setUsePunct(boolean z) {
        this.usePunct = z;
    }


    public OfflineCohereTranscribeModelConfig(String str, String str2, String str3, boolean z, boolean z2) {
        this.encoder = str == null ? "" : str;
        this.decoder = str2 == null ? "" : str2;
        this.language = str3 == null ? "" : str3;
        this.usePunct = z;
        this.useItn = z2;
    }

    public OfflineCohereTranscribeModelConfig() {
        this(null, null, null, false, false);
    }
}
