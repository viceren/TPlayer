package com.k2fsa.sherpa.onnx;

import kotlin.jvm.functions.Function1;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final class OfflineStream {
    private long ptr;

    static {
        System.loadLibrary("sherpa-onnx-jni");
    }

    public OfflineStream(long j) {
        this.ptr = j;
    }

    private final native void acceptWaveform(long ptr, float[] samples, int sampleRate);

    private final native void delete(long ptr);

    private final native String getOption(long ptr, String key);

    private final native void setOption(long ptr, String key, String value);

    public final void acceptWaveform(float[] samples, int sampleRate) {
        samples.getClass();
        acceptWaveform(this.ptr, samples, sampleRate);
    }

    public final void finalize() {
        long j = this.ptr;
        if (j != 0) {
            delete(j);
            this.ptr = 0L;
        }
    }

    public final String getOption(String key) {
        key.getClass();
        return getOption(this.ptr, key);
    }

    public final long getPtr() {
        return this.ptr;
    }

    public final void release() {
        finalize();
    }

    public final void setOption(String key, String value) {
        key.getClass();
        value.getClass();
        setOption(this.ptr, key, value);
    }

    public final void setPtr(long j) {
        this.ptr = j;
    }

    public final void use(Function1 block) {
        block.getClass();
        try {
            block.invoke(this);
        } finally {
            release();
        }
    }
}
