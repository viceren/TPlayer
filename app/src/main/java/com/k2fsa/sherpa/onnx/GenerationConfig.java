package com.k2fsa.sherpa.onnx;

import java.util.Arrays;
import java.util.Map;
import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class GenerationConfig {
    private Map<String, String> extra;
    private int numSteps;
    private float[] referenceAudio;
    private int referenceSampleRate;
    private String referenceText;
    private int sid;
    private float silenceScale;
    private float speed;


    /* JADX WARN: Multi-variable type inference failed */

    /* JADX INFO: renamed from: component1, reason: from getter */
    public final float getSilenceScale() {
        return this.silenceScale;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final float getSpeed() {
        return this.speed;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final int getSid() {
        return this.sid;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final float[] getReferenceAudio() {
        return this.referenceAudio;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final int getReferenceSampleRate() {
        return this.referenceSampleRate;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final String getReferenceText() {
        return this.referenceText;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final int getNumSteps() {
        return this.numSteps;
    }

    public final Map<String, String> component8() {
        return this.extra;
    }

    public final GenerationConfig copy(float silenceScale, float speed, int sid, float[] referenceAudio, int referenceSampleRate, String referenceText, int numSteps, Map<String, String> extra) {
        return new GenerationConfig(silenceScale, speed, sid, referenceAudio, referenceSampleRate, referenceText, numSteps, extra);
    }


    public final Map<String, String> getExtra() {
        return this.extra;
    }









    public final void setExtra(Map<String, String> map) {
        this.extra = map;
    }

    public final void setNumSteps(int i) {
        this.numSteps = i;
    }

    public final void setReferenceAudio(float[] fArr) {
        this.referenceAudio = fArr;
    }

    public final void setReferenceSampleRate(int i) {
        this.referenceSampleRate = i;
    }

    public final void setReferenceText(String str) {
        this.referenceText = str;
    }

    public final void setSid(int i) {
        this.sid = i;
    }

    public final void setSilenceScale(float f) {
        this.silenceScale = f;
    }

    public final void setSpeed(float f) {
        this.speed = f;
    }


    public GenerationConfig(float f, float f2, int i, float[] fArr, int i2, String str, int i3, Map<String, String> map) {
        this.silenceScale = f;
        this.speed = f2;
        this.sid = i;
        this.referenceAudio = fArr;
        this.referenceSampleRate = i2;
        this.referenceText = str;
        this.numSteps = i3;
        this.extra = map;
    }

    public GenerationConfig() {
        this(0.0f, 0.0f, 0, null, 0, null, 0, null);
    }
}
