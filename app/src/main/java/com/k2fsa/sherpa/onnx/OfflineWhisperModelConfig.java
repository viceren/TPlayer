package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineWhisperModelConfig {
    private String decoder;
    private boolean enableSegmentTimestamps;
    private boolean enableTokenTimestamps;
    private String encoder;
    private String language;
    private int tailPaddings;
    private String task;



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
    public final String getTask() {
        return this.task;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final int getTailPaddings() {
        return this.tailPaddings;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final boolean getEnableTokenTimestamps() {
        return this.enableTokenTimestamps;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final boolean getEnableSegmentTimestamps() {
        return this.enableSegmentTimestamps;
    }

    public final OfflineWhisperModelConfig copy(String encoder, String decoder, String language, String task, int tailPaddings, boolean enableTokenTimestamps, boolean enableSegmentTimestamps) {
        encoder.getClass();
        decoder.getClass();
        language.getClass();
        task.getClass();
        return new OfflineWhisperModelConfig(encoder, decoder, language, task, tailPaddings, enableTokenTimestamps, enableSegmentTimestamps);
    }









    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v7, types: [int] */
    /* JADX WARN: Type inference failed for: r0v9, types: [int] */
    /* JADX WARN: Type inference failed for: r2v5, types: [int] */
    /* JADX WARN: Type inference failed for: r2v6 */
    /* JADX WARN: Type inference failed for: r2v7 */
    /* JADX WARN: Type inference failed for: r3v0 */
    /* JADX WARN: Type inference failed for: r3v1, types: [int] */
    /* JADX WARN: Type inference failed for: r3v2 */

    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEnableSegmentTimestamps(boolean z) {
        this.enableSegmentTimestamps = z;
    }

    public final void setEnableTokenTimestamps(boolean z) {
        this.enableTokenTimestamps = z;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setLanguage(String str) {
        str.getClass();
        this.language = str;
    }

    public final void setTailPaddings(int i) {
        this.tailPaddings = i;
    }

    public final void setTask(String str) {
        str.getClass();
        this.task = str;
    }


    public OfflineWhisperModelConfig(String str, String str2, String str3, String str4, int i, boolean z, boolean z2) {
        this.encoder = str == null ? "" : str;
        this.decoder = str2 == null ? "" : str2;
        this.language = str3 == null ? "en" : str3;
        this.task = str4 == null ? "transcribe" : str4;
        this.tailPaddings = i;
        this.enableTokenTimestamps = z;
        this.enableSegmentTimestamps = z2;
    }

    public OfflineWhisperModelConfig() {
        this(null, null, null, null, 0, false, false);
    }
}
