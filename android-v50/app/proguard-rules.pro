-keep class io.dronefleet.mavlink.** { *; }
-dontwarn io.dronefleet.mavlink.**
-keepattributes Signature, InnerClasses, EnclosingMethod
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class androidx.room.** { *; }
-dontwarn androidx.room.**
-keep class * extends androidx.room.RoomDatabase
-keep class com.hoho.android.usbserial.** { *; }
-dontwarn com.hoho.android.usbserial.**

# Fleet audit: rules the release (minified) build needs for the libraries added after the donor
# v40: LiteRT-LM (the ELM dispatcher engine) — JNI-reached classes keep their names
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn com.google.auto.value.**
-dontwarn javax.annotation.**
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**
-dontwarn androidx.media3.**
-keep class androidx.security.crypto.** { *; }
-dontwarn com.google.errorprone.annotations.**
