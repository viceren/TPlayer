package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineFireRedAsrModelConfig {
    private String decoder;
    private String encoder;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getDecoder() {
        return this.decoder;
    }

    public final OfflineFireRedAsrModelConfig copy(String encoder, String decoder) {
        encoder.getClass();
        decoder.getClass();
        return new OfflineFireRedAsrModelConfig(encoder, decoder);
    }





    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }


    public OfflineFireRedAsrModelConfig(String str, String str2) {
        this.encoder = str == null ? "" : str;
        this.decoder = str2 == null ? "" : str2;
    }

    /* JADX WARN: Multi-variable type inference failed */
    public OfflineFireRedAsrModelConfig() {
        this(null, null);
    }
}
