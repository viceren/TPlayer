package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class SpokenLanguageIdentificationConfig {
    private boolean debug;
    private int numThreads;
    private String provider;
    private SpokenLanguageIdentificationWhisperConfig whisper;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final SpokenLanguageIdentificationWhisperConfig getWhisper() {
        return this.whisper;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final int getNumThreads() {
        return this.numThreads;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final boolean getDebug() {
        return this.debug;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getProvider() {
        return this.provider;
    }

    public final SpokenLanguageIdentificationConfig copy(SpokenLanguageIdentificationWhisperConfig whisper, int numThreads, boolean debug, String provider) {
        whisper.getClass();
        provider.getClass();
        return new SpokenLanguageIdentificationConfig(whisper, numThreads, debug, provider);
    }






    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v4, types: [int] */
    /* JADX WARN: Type inference failed for: r2v2, types: [int] */
    /* JADX WARN: Type inference failed for: r2v3 */
    /* JADX WARN: Type inference failed for: r2v4 */

    public final void setDebug(boolean z) {
        this.debug = z;
    }

    public final void setNumThreads(int i) {
        this.numThreads = i;
    }

    public final void setProvider(String str) {
        str.getClass();
        this.provider = str;
    }

    public final void setWhisper(SpokenLanguageIdentificationWhisperConfig spokenLanguageIdentificationWhisperConfig) {
        spokenLanguageIdentificationWhisperConfig.getClass();
        this.whisper = spokenLanguageIdentificationWhisperConfig;
    }


    public SpokenLanguageIdentificationConfig(SpokenLanguageIdentificationWhisperConfig spokenLanguageIdentificationWhisperConfig, int i, boolean z, String str) {
        spokenLanguageIdentificationWhisperConfig.getClass();
        str.getClass();
        this.whisper = spokenLanguageIdentificationWhisperConfig;
        this.numThreads = i;
        this.debug = z;
        this.provider = str;
    }

    public SpokenLanguageIdentificationConfig() {
        this(null, 0, false, null);
    }
}
