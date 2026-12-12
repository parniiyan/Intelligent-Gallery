# Keep ONNX Runtime JNI classes, methods, and fields accessed from native code
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Keep kotlinx.serialization serializers across all app packages (data, domain, ml)
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.intelligentgallery.app.**$$serializer { *; }
-keepclassmembers class com.intelligentgallery.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.intelligentgallery.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
