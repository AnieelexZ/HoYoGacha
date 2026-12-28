# Preserve readable stack traces and generic/annotation metadata for R8
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep Kotlinx Serialization models & generated serializers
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
-keepclassmembers enum com.hoyogacha.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep Room generated database implementation
-keep class com.hoyogacha.app.data.local.AppDatabase_Impl { *; }

# Keep Application & Coil ImageLoaderFactory entry point
-keep class com.hoyogacha.app.HoYoGachaApplication { *; }
