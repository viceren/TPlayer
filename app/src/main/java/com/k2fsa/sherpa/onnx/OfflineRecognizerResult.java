package com.k2fsa.sherpa.onnx;

import java.util.Arrays;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineRecognizerResult {
    private final float[] durations;
    private final String emotion;
    private final String event;
    private final String lang;
    private final String text;
    private final float[] timestamps;
    private final String[] tokens;

    public OfflineRecognizerResult(String str, String[] strArr, float[] fArr, String str2, String str3, String str4, float[] fArr2) {
        str.getClass();
        strArr.getClass();
        fArr.getClass();
        str2.getClass();
        str3.getClass();
        str4.getClass();
        fArr2.getClass();
        this.text = str;
        this.tokens = strArr;
        this.timestamps = fArr;
        this.lang = str2;
        this.emotion = str3;
        this.event = str4;
        this.durations = fArr2;
    }


    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getText() {
        return this.text;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String[] getTokens() {
        return this.tokens;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final float[] getTimestamps() {
        return this.timestamps;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getLang() {
        return this.lang;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final String getEmotion() {
        return this.emotion;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final String getEvent() {
        return this.event;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final float[] getDurations() {
        return this.durations;
    }

    public final OfflineRecognizerResult copy(String text, String[] tokens, float[] timestamps, String lang, String emotion, String event, float[] durations) {
        text.getClass();
        tokens.getClass();
        timestamps.getClass();
        lang.getClass();
        emotion.getClass();
        event.getClass();
        durations.getClass();
        return new OfflineRecognizerResult(text, tokens, timestamps, lang, emotion, event, durations);
    }










}
