# Keep Xposed module entry point, hooks, and self-hook status probe
-keep class com.notifix.app.hook.** { *; }
-keep class com.notifix.app.xposed.** { *; }
-keep class com.notifix.app.provider.** { *; }

# Keep ANIP SDK models, serializers, and public API
-keep class com.highcapable.anip.sdk.** { *; }
-dontwarn com.highcapable.anip.sdk.**

# Keep kotlinx.serialization serializers and config models
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keep class com.notifix.app.data.model.** { *; }
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.notifix.app.data.model.**$$serializer { *; }
-keepclassmembers class com.notifix.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.notifix.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ignore Xposed compileOnly API references in R8
-dontwarn de.robv.android.xposed.**
-dontwarn android.app.AndroidAppHelper
