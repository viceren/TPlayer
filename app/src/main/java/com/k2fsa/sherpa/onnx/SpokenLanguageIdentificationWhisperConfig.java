package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class SpokenLanguageIdentificationWhisperConfig {
    private String decoder;
    private String encoder;
    private int tailPaddings;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getDecoder() {
        return this.decoder;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final int getTailPaddings() {
        return this.tailPaddings;
    }

    public final SpokenLanguageIdentificationWhisperConfig copy(String encoder, String decoder, int tailPaddings) {
        encoder.getClass();
        decoder.getClass();
        return new SpokenLanguageIdentificationWhisperConfig(encoder, decoder, tailPaddings);
    }






    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setTailPaddings(int i) {
        this.tailPaddings = i;
    }


    public SpokenLanguageIdentificationWhisperConfig(String str, String str2, int i) {
        str.getClass();
        str2.getClass();
        this.encoder = str;
        this.decoder = str2;
        this.tailPaddings = i;
    }

    public SpokenLanguageIdentificationWhisperConfig() {
        this(null, null, 0);
    }
}
