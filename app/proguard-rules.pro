# Keep kotlinx.serialization classes
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.cista.app.data.telegram.**$$serializer { *; }
-keepclassmembers class com.cista.app.data.telegram.** {
    *** Companion;
}
-keepclasseswithmembers class com.cista.app.data.telegram.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cista.app.data.media.**$$serializer { *; }
-keepclassmembers class com.cista.app.data.media.** {
    *** Companion;
}
