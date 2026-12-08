# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# #30 完整：移除 -dontobfuscate，启用 R8 混淆。
# 收益：反编译门槛提高 + 包体缩减（release APK 117.5MB -> 116.66MB，
# 主要收益在 dex 混淆，原生库占了大头）。
# 以下 JNI/序列化 keep 已保证必要符号名不变，因此开混淆不会破坏 native
# 回调或 kotlinx.serialization（原先一直关闭是"保守起见"，未经验证）。

# mpv / MediaInfo 的 JNI 会反向调用 Java 成员，R8 看不到这类引用；
# 不能开 allowoptimization，否则可能裁剪掉 native 回调的方法/字段。
-keep class is.xyz.mpv.** { *; }
-keep class net.mediaarea.mediainfo.lib.** { *; }

# sherpa-onnx JNI 直接按字段名读取配置对象，并通过构造器创建识别结果；
# R8 即使不混淆也可能裁剪“仅被 native 访问”的字段，必须完整保留。
-keep class com.k2fsa.sherpa.onnx.** { *; }
# 自编译 llama.cpp JNI：类名/方法名参与符号解析，不能混淆
-keep class com.viceren.tplayer.domain.translate.LlamaNative { *; }
# libavaudioext JNI 类包名固定为 live.alist.mpv.repository.ai，
# 其字段/方法会被 native 代码直接访问，必须完整保留。
-keep class live.alist.mpv.repository.ai.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# kotlinx.serialization：保留生成的 $$serializer 与 Companion.serializer()，
# 避免 R8 裁剪后 reified decodeFromString/encodeToString 在 release 包运行时失败。
# （注解/嵌套类属性保留见下方「属性保留」统一声明处）
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.viceren.tplayer.**$$serializer { *; }
-keepclassmembers class com.viceren.tplayer.** {
    *** Companion;
}
-keepclasseswithmembers class com.viceren.tplayer.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn org.xmlpull.v1.**
-dontnote org.xmlpull.v1.**
-dontwarn org.slf4j.impl.StaticLoggerBinder

# SMBJ ProGuard Rules
# Keep SMBJ classes
-keep class com.hierynomus.smbj.** { *; }
-keep class com.hierynomus.mssmb2.** { *; }
-keep class com.hierynomus.msdtyp.** { *; }
-keep class com.hierynomus.msfscc.** { *; }
-keep class com.hierynomus.protocol.** { *; }
-keep class com.hierynomus.spnego.** { *; }
-keep class com.hierynomus.ntlm.** { *; }
-keep class com.hierynomus.security.** { *; }

# JGSS (Kerberos/SPNEGO) - Optional, not needed for basic NTLM auth
# These are used for domain authentication, which we don't use
-dontwarn org.ietf.jgss.**
-dontnote org.ietf.jgss.**

# MBassador (event bus used by SMBJ) - EL (Expression Language) is optional
-dontwarn net.engio.mbassy.dispatch.el.**
-dontnote net.engio.mbassy.dispatch.el.**
-dontwarn javax.el.**
-dontnote javax.el.**

# Keep MBassador core classes
-keep class net.engio.mbassy.** { *; }

# BouncyCastle (crypto provider used by SMBJ)
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# ASN.1 classes
-keep class com.hierynomus.asn1.** { *; }

# Keep all classes that use reflection or are loaded dynamically
# ===== 属性保留 =====
# 以下四行是全项目唯一权威声明点（原先在文件内重复声明过三次）：
# - Signature：kotlinx.serialization 等泛型反射需要
# - *Annotation*：Compose Compiler / kotlinx.serialization 生成的注解
# - InnerClasses / EnclosingMethod：serializer 等嵌套类结构
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# Keep serializable classes
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}