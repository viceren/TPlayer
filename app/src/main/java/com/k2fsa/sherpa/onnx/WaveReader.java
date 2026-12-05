package com.k2fsa.sherpa.onnx;

import android.content.res.AssetManager;
import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final class WaveReader {

    /* JADX INFO: renamed from: Companion, reason: from kotlin metadata */
    static {
        System.loadLibrary("sherpa-onnx-jni");
    }

    /* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
    public static final class Companion {

        public final WaveData readWave(AssetManager assetManager, String filename) {
            assetManager.getClass();
            filename.getClass();
            return readWaveFromAsset(assetManager, filename);
        }

        public final native WaveData readWaveFromAsset(AssetManager assetManager, String filename);

        public final native WaveData readWaveFromFile(String filename);

        private Companion() {
        }

        public final WaveData readWave(String filename) {
            filename.getClass();
            return readWaveFromFile(filename);
        }
    }
}
