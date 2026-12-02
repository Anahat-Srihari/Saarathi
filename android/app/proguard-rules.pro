# Keep the JNI bridge so native code can find the Kotlin callbacks.
-keep class com.saarathi.app.llm.LlamaNative { *; }
-keepclassmembers class com.saarathi.app.llm.LlamaNative { *; }
# llama_jni.cpp looks up onToken / onPromptProgress by name on whatever callback object it is given.
-keep interface com.saarathi.app.llm.TokenCallback { *; }
-keepclassmembers class * implements com.saarathi.app.llm.TokenCallback {
    public boolean onToken(java.lang.String);
    public void onPromptProgress(int, int);
}

-dontwarn javax.**

# ML Kit
-keep class com.google.mlkit.** { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.saarathi.app.**$$serializer { *; }
-keepclassmembers class com.saarathi.app.** { *** Companion; }
-keepclasseswithmembers class com.saarathi.app.** { kotlinx.serialization.KSerializer serializer(...); }

# ONNX Runtime (embeddings): its native code looks up Java classes and methods by name.
-keep class ai.onnxruntime.** { *; }
