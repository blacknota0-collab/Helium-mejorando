# Chat Local — ProGuard / R8 Rules
# Preserve stack traces for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep JNI native method signatures (LiteRT-LM, MediaPipe, local-dream QNN/MNN, etc.)
-keepclasseswithmembernames class * {
    native <methods>;
}

# Google AI Edge LiteRT-LM & MediaPipe (on-device LLM / vision engines)
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

# Jetpack Compose safety rules (without blocking R8 from shrinking unused library composables)
-dontwarn androidx.compose.**

# ML Kit Text Recognition (offline OCR) — focused rules instead of keeping all GMS
-keep class com.google.mlkit.vision.text.** { *; }
-keep class com.google.mlkit.common.internal.** { *; }
-keep @com.google.android.gms.common.annotation.KeepName class * { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Kotlin Coroutines
-dontwarn kotlinx.coroutines.**

# App data models & Android components referenced by manifest/reflection
-keep class com.example.data.model.** { *; }
-keep class com.example.data.image.** { *; }
-keep class com.example.data.video.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn org.jsoup.**
-dontwarn androidx.media3.**
-keep class com.example.AtajosWidget { *; }
-keep class com.example.TrabajoService { *; }
-keep class com.example.PreguntarActivity { *; }
-keep class com.example.ChatLocalTileService { *; }
-keep class com.example.service.TeleDriveUploadService { *; }
-keep class com.example.data.teledrive.** { *; }
-keep class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**

# Strip verbose/debug/info logs in release builds to avoid String allocations & I/O
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
