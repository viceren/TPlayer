package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineTransducerModelConfig {
    private String decoder;
    private String encoder;
    private String joiner;
    private QnnConfig qnnConfig;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getEncoder() {
        return this.encoder;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getDecoder() {
        return this.decoder;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getJoiner() {
        return this.joiner;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final QnnConfig getQnnConfig() {
        return this.qnnConfig;
    }

    public final OfflineTransducerModelConfig copy(String encoder, String decoder, String joiner, QnnConfig qnnConfig) {
        encoder.getClass();
        decoder.getClass();
        joiner.getClass();
        qnnConfig.getClass();
        return new OfflineTransducerModelConfig(encoder, decoder, joiner, qnnConfig);
    }







    public final void setDecoder(String str) {
        str.getClass();
        this.decoder = str;
    }

    public final void setEncoder(String str) {
        str.getClass();
        this.encoder = str;
    }

    public final void setJoiner(String str) {
        str.getClass();
        this.joiner = str;
    }

    public final void setQnnConfig(QnnConfig qnnConfig) {
        qnnConfig.getClass();
        this.qnnConfig = qnnConfig;
    }


    public OfflineTransducerModelConfig(String str, String str2, String str3, QnnConfig qnnConfig) {
        this.encoder = str == null ? "" : str;
        this.decoder = str2 == null ? "" : str2;
        this.joiner = str3 == null ? "" : str3;
        this.qnnConfig = qnnConfig == null ? new QnnConfig() : qnnConfig;
    }

    public OfflineTransducerModelConfig() {
        this(null, null, null, null);
    }
}
