package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineZipformerAudioTaggingModelConfig {
    private String model;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getModel() {
        return this.model;
    }

    public final OfflineZipformerAudioTaggingModelConfig copy(String model) {
        model.getClass();
        return new OfflineZipformerAudioTaggingModelConfig(model);
    }




    public final void setModel(String str) {
        str.getClass();
        this.model = str;
    }


    public OfflineZipformerAudioTaggingModelConfig(String str) {
        str.getClass();
        this.model = str;
    }

    /* JADX WARN: Multi-variable type inference failed */
    public OfflineZipformerAudioTaggingModelConfig() {
        this((String) null);
    }
}
