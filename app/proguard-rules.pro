# Project-specific release keep rules.
# Library consumer rules cover Compose, Room, Media3, Coil, and Yandex SDKs.

# youtubedl-android uses reflection and generated runtime classes that must stay intact
# in release builds; otherwise the runtime initializer fails before metadata resolution.
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class te.** { *; }
-keep class ve.** { *; }
-keep class vt.** { *; }
-keep class vf.** { *; }
-dontwarn com.yausername.youtubedl_android.**
-dontwarn com.yausername.ffmpeg.**
-dontwarn org.apache.commons.compress.**
-dontwarn te.**

# Keep JNI entry points and native bindings
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.gxbriel.soundo.backend.SoundCloudByeDpiJni { *; }
-keep class com.gxbriel.soundo.backend.SoundCloudTpwsJni { *; }

# Keep Room database & DAO entities
-keep class com.gxbriel.soundo.library.** { *; }

# Keep Models used in serialization and IPC
-keep class com.gxbriel.soundo.backend.ModelsKt** { *; }
-keep class com.gxbriel.soundo.backend.hitmo.** { *; }
-keep class com.gxbriel.soundo.backend.muzofond.** { *; }
-keep class com.gxbriel.soundo.backend.lmusic.** { *; }
-keep class com.gxbriel.soundo.backend.zvyki.** { *; }
-keep class com.gxbriel.soundo.playback.PlaybackModelsKt** { *; }
-keep class com.gxbriel.soundo.network.models.** { *; }

