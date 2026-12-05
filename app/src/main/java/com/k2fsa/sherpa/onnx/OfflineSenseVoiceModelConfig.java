package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineSenseVoiceModelConfig {
    private String language;
    private String model;
    private QnnConfig qnnConfig;
    private boolean useInverseTextNormalization;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getModel() {
        return this.model;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getLanguage() {
        return this.language;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final boolean getUseInverseTextNormalization() {
        return this.useInverseTextNormalization;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final QnnConfig getQnnConfig() {
        return this.qnnConfig;
    }

    public final OfflineSenseVoiceModelConfig copy(String model, String language, boolean useInverseTextNormalization, QnnConfig qnnConfig) {
        model.getClass();
        language.getClass();
        qnnConfig.getClass();
        return new OfflineSenseVoiceModelConfig(model, language, useInverseTextNormalization, qnnConfig);
    }






    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference failed for: r0v4, types: [int] */
    /* JADX WARN: Type inference failed for: r2v2, types: [int] */
    /* JADX WARN: Type inference failed for: r2v3 */
    /* JADX WARN: Type inference failed for: r2v4 */

    public final void setLanguage(String str) {
        str.getClass();
        this.language = str;
    }

    public final void setModel(String str) {
        str.getClass();
        this.model = str;
    }

    public final void setQnnConfig(QnnConfig qnnConfig) {
        qnnConfig.getClass();
        this.qnnConfig = qnnConfig;
    }

    public final void setUseInverseTextNormalization(boolean z) {
        this.useInverseTextNormalization = z;
    }


    public OfflineSenseVoiceModelConfig(String str, String str2, boolean z, QnnConfig qnnConfig) {
        this.model = str == null ? "" : str;
        this.language = str2 == null ? "" : str2;
        this.useInverseTextNormalization = z;
        this.qnnConfig = qnnConfig == null ? new QnnConfig() : qnnConfig;
    }

    public OfflineSenseVoiceModelConfig() {
        this(null, null, false, null);
    }
}
