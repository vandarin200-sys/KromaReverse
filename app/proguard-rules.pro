# ProGuard / R8 keep rules for KromaReverse release optimization

# Preserve native JNI bridge class names and native method signatures for Rust libraries
-keep class com.example.engine.shader.NativePixelEngine {
    native <methods>;
}
-keep class com.example.engine.core.NativeRustCore {
    native <methods>;
}
-keep class com.example.engine.retouch.NativeRustRemoveEngine {
    native <methods>;
}
-keep class com.example.update.NativeUpdateHelper {
    native <methods>;
}
-keep class com.example.update.NativeUpdateCore {
    native <methods>;
}

# Keep every native bridge class by name, in case new ones are added
-keep class com.example.**.Native* { native <methods>; }

# Preserve classes loaded or invoked by name through JNI
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Kotlin serialization / coroutine metadata clean for R8 shrinking
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager starts at app launch and creates WorkDatabase_Impl by reflection.
# Without its no-arg constructor the release APK crashes before the first screen.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
# WorkManager instantiates this worker by class name.
-keep class com.example.update.UpdateCheckWorker { <init>(...); }

# ONNX Runtime's native code looks up its Java classes and members by name.
-keep class ai.onnxruntime.** { *; }

# Methods called by name from Rust (kroma_core_rs jni_bridge/inpaint.rs).
-keep interface com.example.engine.retouch.InpaintRunner { *; }
-keepclassmembers class * implements com.example.engine.retouch.InpaintRunner { float[] run(float[], float[]); }
-keep interface kotlin.jvm.functions.Function0 { *; }
-keep interface kotlin.jvm.functions.Function2 { *; }
-keepclassmembers class * implements kotlin.jvm.functions.Function0 { java.lang.Object invoke(); }
-keepclassmembers class * implements kotlin.jvm.functions.Function2 { java.lang.Object invoke(java.lang.Object, java.lang.Object); }
