package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class HomophoneReplacerConfig {
    private String dictDir;
    private String lexicon;
    private String ruleFsts;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final String getDictDir() {
        return this.dictDir;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final String getLexicon() {
        return this.lexicon;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final String getRuleFsts() {
        return this.ruleFsts;
    }

    public final HomophoneReplacerConfig copy(String dictDir, String lexicon, String ruleFsts) {
        dictDir.getClass();
        lexicon.getClass();
        ruleFsts.getClass();
        return new HomophoneReplacerConfig(dictDir, lexicon, ruleFsts);
    }






    public final void setDictDir(String str) {
        str.getClass();
        this.dictDir = str;
    }

    public final void setLexicon(String str) {
        str.getClass();
        this.lexicon = str;
    }

    public final void setRuleFsts(String str) {
        str.getClass();
        this.ruleFsts = str;
    }


    public HomophoneReplacerConfig(String str, String str2, String str3) {
        // 上游默认均为空串；JNI 会直接读取这三个字段
        this.dictDir = str == null ? "" : str;
        this.lexicon = str2 == null ? "" : str2;
        this.ruleFsts = str3 == null ? "" : str3;
    }

    public HomophoneReplacerConfig() {
        this(null, null, null);
    }
}
