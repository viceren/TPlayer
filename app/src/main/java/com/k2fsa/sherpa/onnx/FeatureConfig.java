package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class FeatureConfig {
    private float dither;
    private int featureDim;
    private int sampleRate;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final int getSampleRate() {
        return this.sampleRate;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final int getFeatureDim() {
        return this.featureDim;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final float getDither() {
        return this.dither;
    }

    public final FeatureConfig copy(int sampleRate, int featureDim, float dither) {
        return new FeatureConfig(sampleRate, featureDim, dither);
    }






    public final void setDither(float f) {
        this.dither = f;
    }

    public final void setFeatureDim(int i) {
        this.featureDim = i;
    }

    public final void setSampleRate(int i) {
        this.sampleRate = i;
    }


    public FeatureConfig(int i, int i2, float f) {
        this.sampleRate = i;
        this.featureDim = i2;
        this.dither = f;
    }

    public FeatureConfig() {
        this(0, 0, 0.0f);
    }
}
