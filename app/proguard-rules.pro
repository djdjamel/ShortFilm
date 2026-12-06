# Keep Kotlinx Serialization, Room, Hilt, Media3, CameraX, and ML Kit models when R8 minify is enabled
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization
-keep,includedescriptorclasses class com.shortfilm.**$$serializer { *; }
-keepclassmembers class com.shortfilm.** {
    *** Companion;
}
-keepclasseswithmembers class com.shortfilm.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# Room entities, DAOs & generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep class * extends androidx.room.RoomDatabase$Migration
-keep class com.shortfilm.core.database.entity.** { *; }
-keep class com.shortfilm.core.database.dao.** { *; }
-dontwarn androidx.room.paging.**

# Domain models used by Navigation / Serialization / Compose state
-keep class com.shortfilm.domain.model.** { *; }

# Media3 / ExoPlayer / Transformer
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-dontwarn androidx.media3.**

# CameraX & Camera2 interop
-keep class androidx.camera.camera2.** { *; }
-keep class androidx.camera.video.** { *; }
-dontwarn androidx.camera.**

# ML Kit face/object detection (on-device bundled)
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
