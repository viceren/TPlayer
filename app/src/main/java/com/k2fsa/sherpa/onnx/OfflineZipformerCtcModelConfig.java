package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineZipformerCtcModelConfig {
    private String model;
    private QnnConfig qnnConfig;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getModel() {
        return this.model;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final QnnConfig getQnnConfig() {
        return this.qnnConfig;
    }

    public final OfflineZipformerCtcModelConfig copy(String model, QnnConfig qnnConfig) {
        model.getClass();
        qnnConfig.getClass();
        return new OfflineZipformerCtcModelConfig(model, qnnConfig);
    }





    public final void setModel(String str) {
        str.getClass();
        this.model = str;
    }

    public final void setQnnConfig(QnnConfig qnnConfig) {
        qnnConfig.getClass();
        this.qnnConfig = qnnConfig;
    }


    public OfflineZipformerCtcModelConfig(String str, QnnConfig qnnConfig) {
        this.model = str == null ? "" : str;
        this.qnnConfig = qnnConfig == null ? new QnnConfig() : qnnConfig;
    }

    /* JADX WARN: Multi-variable type inference failed */
    public OfflineZipformerCtcModelConfig() {
        this(null, null);
    }
}
