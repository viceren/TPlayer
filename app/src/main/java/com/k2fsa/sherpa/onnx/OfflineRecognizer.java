package com.k2fsa.sherpa.onnx;

import android.content.res.AssetManager;
import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final class OfflineRecognizer {

    /* JADX INFO: renamed from: Companion, reason: from kotlin metadata */
    private final OfflineRecognizerConfig config;
    private long ptr;

    static {
        System.loadLibrary("sherpa-onnx-jni");
    }

    public OfflineRecognizer(AssetManager assetManager, OfflineRecognizerConfig offlineRecognizerConfig) {
        offlineRecognizerConfig.getClass();
        this.config = offlineRecognizerConfig;
        this.ptr = assetManager != null ? newFromAsset(assetManager, offlineRecognizerConfig) : newFromFile(offlineRecognizerConfig);
    }

    private final native long createStream(long ptr);

    private final native long createStreamWithHotwords(long ptr, String hotwords);

    private final native void decode(long ptr, long streamPtr);

    private final native void delete(long ptr);

    private final native OfflineRecognizerResult getResult(long streamPtr);

    private final native long newFromAsset(AssetManager assetManager, OfflineRecognizerConfig config);

    private final native long newFromFile(OfflineRecognizerConfig config);

    public static final native void prependAdspLibraryPath(String str);

    private final native void setConfig(long ptr, OfflineRecognizerConfig config);

    public final OfflineStream createStream(String hotwords) {
        hotwords.getClass();
        return new OfflineStream(createStreamWithHotwords(this.ptr, hotwords));
    }

    public final void decode(OfflineStream stream) {
        stream.getClass();
        decode(this.ptr, stream.getPtr());
    }

    public final void finalize() {
        long j = this.ptr;
        if (j != 0) {
            delete(j);
            this.ptr = 0L;
        }
    }

    public final OfflineRecognizerConfig getConfig() {
        return this.config;
    }

    public final OfflineRecognizerResult getResult(OfflineStream stream) {
        stream.getClass();
        return getResult(stream.getPtr());
    }

    public final void release() {
        finalize();
    }

    public final void setConfig(OfflineRecognizerConfig config) {
        config.getClass();
        setConfig(this.ptr, config);
    }

    /* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
    public static final class Companion {

        public final void prependAdspLibraryPath(String newPath) {
            OfflineRecognizer.prependAdspLibraryPath(newPath);
        }

        private Companion() {
        }
    }

    public final OfflineStream createStream() {
        return new OfflineStream(createStream(this.ptr));
    }

}
