package com.k2fsa.sherpa.onnx;

import java.util.Arrays;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class WaveData {
    private final int sampleRate;
    private final float[] samples;

    public WaveData(float[] fArr, int i) {
        fArr.getClass();
        this.samples = fArr;
        this.sampleRate = i;
    }


    /* JADX INFO: renamed from: component1, reason: from getter */
    public final float[] getSamples() {
        return this.samples;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final int getSampleRate() {
        return this.sampleRate;
    }

    public final WaveData copy(float[] samples, int sampleRate) {
        samples.getClass();
        return new WaveData(samples, sampleRate);
    }





}
