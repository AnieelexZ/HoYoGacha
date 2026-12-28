# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.hoyogacha.app.**$$serializer { *; }
-keepclassmembers class com.hoyogacha.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.hoyogacha.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
