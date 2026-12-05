package com.k2fsa.sherpa.onnx;

import android.content.res.AssetManager;
import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final class SpokenLanguageIdentification {
    private long ptr;

    static {
        System.loadLibrary("sherpa-onnx-jni");
    }

    public SpokenLanguageIdentification(AssetManager assetManager, SpokenLanguageIdentificationConfig spokenLanguageIdentificationConfig) {
        spokenLanguageIdentificationConfig.getClass();
        this.ptr = assetManager != null ? newFromAsset(assetManager, spokenLanguageIdentificationConfig) : newFromFile(spokenLanguageIdentificationConfig);
    }

    private final native String compute(long ptr, long streamPtr);

    private final native long createStream(long ptr);

    private final native void delete(long ptr);

    private final native long newFromAsset(AssetManager assetManager, SpokenLanguageIdentificationConfig config);

    private final native long newFromFile(SpokenLanguageIdentificationConfig config);

    public final String compute(OfflineStream stream) {
        stream.getClass();
        return compute(this.ptr, stream.getPtr());
    }

    public final OfflineStream createStream() {
        return new OfflineStream(createStream(this.ptr));
    }

    public final void finalize() {
        long j = this.ptr;
        if (j != 0) {
            delete(j);
            this.ptr = 0L;
        }
    }

    public final void release() {
        finalize();
    }

}
