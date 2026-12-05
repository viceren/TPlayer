package com.k2fsa.sherpa.onnx;


/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class EndpointRule {
    private float minTrailingSilence;
    private float minUtteranceLength;
    private boolean mustContainNonSilence;

    public EndpointRule(boolean z, float f, float f2) {
        this.mustContainNonSilence = z;
        this.minTrailingSilence = f;
        this.minUtteranceLength = f2;
    }


    /* JADX INFO: renamed from: component1, reason: from getter */
    public final boolean getMustContainNonSilence() {
        return this.mustContainNonSilence;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final float getMinTrailingSilence() {
        return this.minTrailingSilence;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final float getMinUtteranceLength() {
        return this.minUtteranceLength;
    }

    public final EndpointRule copy(boolean mustContainNonSilence, float minTrailingSilence, float minUtteranceLength) {
        return new EndpointRule(mustContainNonSilence, minTrailingSilence, minUtteranceLength);
    }





    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v1, types: [int] */
    /* JADX WARN: Type inference failed for: r0v4 */
    /* JADX WARN: Type inference failed for: r0v5 */

    public final void setMinTrailingSilence(float f) {
        this.minTrailingSilence = f;
    }

    public final void setMinUtteranceLength(float f) {
        this.minUtteranceLength = f;
    }

    public final void setMustContainNonSilence(boolean z) {
        this.mustContainNonSilence = z;
    }

}
