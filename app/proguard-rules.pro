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
