package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class QnnConfig {
    private String backendLib;
    private String contextBinary;
    private String systemLib;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getBackendLib() {
        return this.backendLib;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getContextBinary() {
        return this.contextBinary;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getSystemLib() {
        return this.systemLib;
    }

    public final QnnConfig copy(String backendLib, String contextBinary, String systemLib) {
        backendLib.getClass();
        contextBinary.getClass();
        systemLib.getClass();
        return new QnnConfig(backendLib, contextBinary, systemLib);
    }






    public final void setBackendLib(String str) {
        str.getClass();
        this.backendLib = str;
    }

    public final void setContextBinary(String str) {
        str.getClass();
        this.contextBinary = str;
    }

    public final void setSystemLib(String str) {
        str.getClass();
        this.systemLib = str;
    }


    public QnnConfig(String str, String str2, String str3) {
        // Kotlin 默认参数为空字符串，显式 null 也按空串处理
        this.backendLib = str == null ? "" : str;
        this.contextBinary = str2 == null ? "" : str2;
        this.systemLib = str3 == null ? "" : str3;
    }

    public QnnConfig() {
        this(null, null, null);
    }
}
