package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final class VersionInfo {

    /* JADX INFO: renamed from: Companion, reason: from kotlin metadata */
    static {
        System.loadLibrary("sherpa-onnx-jni");
    }

    /* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
    public static final class Companion {

        public final String getGitDate() {
            return getGitDate2();
        }

        public final native String getGitDate2();

        public final String getGitSha1() {
            return getGitSha12();
        }

        public final native String getGitSha12();

        public final String getVersion() {
            return getVersionStr2();
        }

        public final native String getVersionStr2();

        private Companion() {
        }
    }
}
