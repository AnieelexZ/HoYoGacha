# Preserve readable stack traces and generic/annotation metadata for R8
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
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
-keepclassmembers @kotlinx.serialization.Serializable class com.hoyogacha.app.** {
    *** Companion;
}
-keepclasseswithmembers @kotlinx.serialization.Serializable class com.hoyogacha.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers @kotlinx.serialization.Serializable enum com.hoyogacha.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep WebView @JavascriptInterface bridges (e.g., GeetestVerifyWebViewDialog)
-keepclassmembers class com.hoyogacha.app.** {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Room generated database implementation
-keep class com.hoyogacha.app.data.local.AppDatabase_Impl { *; }

# Keep Application & Coil ImageLoaderFactory entry point
-keep class com.hoyogacha.app.HoYoGachaApplication {
    public <init>();
    public coil.ImageLoader newImageLoader();
}
