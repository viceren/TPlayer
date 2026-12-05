package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class OfflineRecognizerConfig {
    private float blankPenalty;
    private String decodingMethod;
    private FeatureConfig featConfig;
    private String hotwordsFile;
    private float hotwordsScore;
    private HomophoneReplacerConfig hr;
    private int maxActivePaths;
    private OfflineModelConfig modelConfig;
    private String ruleFars;
    private String ruleFsts;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final FeatureConfig getFeatConfig() {
        return this.featConfig;
    }

    /* JADX INFO: renamed from: component10, reason: from getter */
    public final float getBlankPenalty() {
        return this.blankPenalty;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final OfflineModelConfig getModelConfig() {
        return this.modelConfig;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final HomophoneReplacerConfig getHr() {
        return this.hr;
    }

    /* JADX INFO: renamed from: component4, reason: from getter */
    public final String getDecodingMethod() {
        return this.decodingMethod;
    }

    /* JADX INFO: renamed from: component5, reason: from getter */
    public final int getMaxActivePaths() {
        return this.maxActivePaths;
    }

    /* JADX INFO: renamed from: component6, reason: from getter */
    public final String getHotwordsFile() {
        return this.hotwordsFile;
    }

    /* JADX INFO: renamed from: component7, reason: from getter */
    public final float getHotwordsScore() {
        return this.hotwordsScore;
    }

    /* JADX INFO: renamed from: component8, reason: from getter */
    public final String getRuleFsts() {
        return this.ruleFsts;
    }

    /* JADX INFO: renamed from: component9, reason: from getter */
    public final String getRuleFars() {
        return this.ruleFars;
    }

    public final OfflineRecognizerConfig copy(FeatureConfig featConfig, OfflineModelConfig modelConfig, HomophoneReplacerConfig hr, String decodingMethod, int maxActivePaths, String hotwordsFile, float hotwordsScore, String ruleFsts, String ruleFars, float blankPenalty) {
        featConfig.getClass();
        modelConfig.getClass();
        hr.getClass();
        decodingMethod.getClass();
        hotwordsFile.getClass();
        ruleFsts.getClass();
        ruleFars.getClass();
        return new OfflineRecognizerConfig(featConfig, modelConfig, hr, decodingMethod, maxActivePaths, hotwordsFile, hotwordsScore, ruleFsts, ruleFars, blankPenalty);
    }













    public final void setBlankPenalty(float f) {
        this.blankPenalty = f;
    }

    public final void setDecodingMethod(String str) {
        str.getClass();
        this.decodingMethod = str;
    }

    public final void setFeatConfig(FeatureConfig featureConfig) {
        featureConfig.getClass();
        this.featConfig = featureConfig;
    }

    public final void setHotwordsFile(String str) {
        str.getClass();
        this.hotwordsFile = str;
    }

    public final void setHotwordsScore(float f) {
        this.hotwordsScore = f;
    }

    public final void setHr(HomophoneReplacerConfig homophoneReplacerConfig) {
        homophoneReplacerConfig.getClass();
        this.hr = homophoneReplacerConfig;
    }

    public final void setMaxActivePaths(int i) {
        this.maxActivePaths = i;
    }

    public final void setModelConfig(OfflineModelConfig offlineModelConfig) {
        offlineModelConfig.getClass();
        this.modelConfig = offlineModelConfig;
    }

    public final void setRuleFars(String str) {
        str.getClass();
        this.ruleFars = str;
    }

    public final void setRuleFsts(String str) {
        str.getClass();
        this.ruleFsts = str;
    }


    public OfflineRecognizerConfig(FeatureConfig featureConfig, OfflineModelConfig offlineModelConfig, HomophoneReplacerConfig homophoneReplacerConfig, String str, int i, String str2, float f, String str3, String str4, float f2) {
        if (featureConfig == null) featureConfig = new FeatureConfig();
        if (offlineModelConfig == null) offlineModelConfig = new OfflineModelConfig();
        if (homophoneReplacerConfig == null) homophoneReplacerConfig = new HomophoneReplacerConfig();
        if (str == null) str = "greedy_search";
        if (str2 == null) str2 = "";
        if (str3 == null) str3 = "";
        if (str4 == null) str4 = "";
        this.featConfig = featureConfig;
        this.modelConfig = offlineModelConfig;
        this.hr = homophoneReplacerConfig;
        this.decodingMethod = str;
        this.maxActivePaths = i;
        this.hotwordsFile = str2;
        this.hotwordsScore = f;
        this.ruleFsts = str3;
        this.ruleFars = str4;
        this.blankPenalty = f2;
    }

    public OfflineRecognizerConfig() {
        this(null, null, null, null, 0, null, 0.0f, null, null, 0.0f);
    }
}
