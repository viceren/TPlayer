package com.k2fsa.sherpa.onnx;


/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class AudioEvent {
    private final int index;
    private final String name;
    private final float prob;

    public AudioEvent(String str, int i, float f) {
        str.getClass();
        this.name = str;
        this.index = i;
        this.prob = f;
    }


    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getName() {
        return this.name;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final int getIndex() {
        return this.index;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final float getProb() {
        return this.prob;
    }

    public final AudioEvent copy(String name, int index, float prob) {
        name.getClass();
        return new AudioEvent(name, index, prob);
    }






}
