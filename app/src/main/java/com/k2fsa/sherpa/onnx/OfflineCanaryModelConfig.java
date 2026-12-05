package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineCanaryModelConfig {
    private String decoder;
    private String encoder;
    private String srcLang;
    private String tgtLang;
    private boolean usePnc;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getDecoder() {
        return this.decoder;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getSrcLang() {
        return this.srcLang;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getTgtLang() {
        return this.tgtLang;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final boolean getUsePnc() {
        return this.usePnc;
    }

    public final OfflineCanaryModelConfig copy(String encoder, String decoder, String srcLang, String tgtLang, boolean usePnc) {
        encoder.getClass();
        decoder.getClass();
        srcLang.getClass();
        tgtLang.getClass();
        return new OfflineCanaryModelConfig(encoder, decoder, srcLang, tgtLang, usePnc);
    }







    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v6, types: [int] */
    /* JADX WARN: Type inference failed for: r3v2, types: [int] */
    /* JADX WARN: Type inference failed for: r3v3 */
    /* JADX WARN: Type inference failed for: r3v4 */

    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setSrcLang(String str) {
        str.getClass();
        this.srcLang = str;
    }

    public final void setTgtLang(String str) {
        str.getClass();
        this.tgtLang = str;
    }

    public final void setUsePnc(boolean z) {
        this.usePnc = z;
    }


    public OfflineCanaryModelConfig(String str, String str2, String str3, String str4, boolean z) {
        this.encoder = str == null ? "" : str;
        this.decoder = str2 == null ? "" : str2;
        this.srcLang = str3 == null ? "en" : str3;
        this.tgtLang = str4 == null ? "en" : str4;
        this.usePnc = z;
    }

    public OfflineCanaryModelConfig() {
        this(null, null, null, null, false);
    }
}
