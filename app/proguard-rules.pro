# NoteBelle R8 / ProGuard keep rules (release build)

# Protobuf Lite generated messages (scene.proto / journal)
-keep class com.notebelle.engine.document.proto.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
    public static final ** DEFAULT_INSTANCE;
    public static ** parser();
}

# Kotlinx Serialization / Data models
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep class com.notebelle.core.model.** { *; }
-keep class com.notebelle.core.data.ai.** { *; }
-keep class com.notebelle.core.data.update.** { *; }

# Sherpa-ONNX JNI & native ASR models
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# Apache Commons Compress (usiamo solo .tar.bz2 per modelli ASR offline)
-keep class org.apache.commons.compress.archivers.tar.** { *; }
-keep class org.apache.commons.compress.compressors.bzip2.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**

# Room Database & SQLite driver
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Jetpack Ink JNI & native bridges
-keep class androidx.ink.** { *; }
-dontwarn androidx.ink.**

# ProfileInstaller (Baseline Profiles & Macrobenchmark)
-keep class androidx.profileinstaller.ProfileInstallReceiver { *; }

# PdfBox-Android (reflection/font resources)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# JLatexMath-Android (formule LaTeX offline)
-keep class ru.noties.jlatexmath.** { *; }
-keep class org.scilab.forge.jlatexmath.** { *; }
-dontwarn ru.noties.jlatexmath.**
-dontwarn org.scilab.forge.jlatexmath.**
