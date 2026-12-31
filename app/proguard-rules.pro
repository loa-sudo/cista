# ==============================================================================
# Cista. R8 / ProGuard Rules (AGP 8.6.1 R8 Full Mode)
# ==============================================================================

# Preserve annotations, inner classes, and generic signatures (kotlinx.serialization / Room)
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# ------------------------------------------------------------------------------
# kotlinx.serialization (Telegram Bot API DTOs, CloudIndexSnapshot, RichMediaMetadata)
# ------------------------------------------------------------------------------
-dontnote kotlinx.serialization.**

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
-keepclasseswithmembers class com.cista.app.data.media.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ------------------------------------------------------------------------------
# Persisted / serialized enums (Room TypeConverters, SharedPreferences, Cloud Index)
# ------------------------------------------------------------------------------
-keep enum com.cista.app.data.** { *; }

# ------------------------------------------------------------------------------
# Room Database (R8 full mode: Room.getGeneratedImplementation reflects <init>())
# ------------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class com.cista.app.data.local.CistaDatabase_Impl {
    <init>();
}

# ------------------------------------------------------------------------------
# WorkManager Workers (instantiated reflectively by default WorkerFactory)
# ------------------------------------------------------------------------------
-keep public class com.cista.app.domain.batch.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# ------------------------------------------------------------------------------
# ML Kit & Firebase Components / Datatransport (R8 full mode constructor keeps)
# ------------------------------------------------------------------------------
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    <init>();
}
-keep class * implements com.google.android.datatransport.runtime.backends.BackendFactory {
    <init>();
}
-keep class com.google.mlkit.common.sdkinternal.MlKitContext {
    public static *** initializeIfNeeded(...);
}

# ------------------------------------------------------------------------------
# Compile-only annotations referenced by transitive libraries (OkHttp/Okio/Tink/Guava)
# ------------------------------------------------------------------------------
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
