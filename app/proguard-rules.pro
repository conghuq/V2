# ---------------------------------------------------------------------------------------------
# Vosk (JNI + JNA)
# ---------------------------------------------------------------------------------------------
# org.vosk talks to libvosk through JNA reflection; without these keeps R8 strips the interfaces
# that map Java calls to native symbols and recognition fails at runtime with UnsatisfiedLinkError.
-keep class org.vosk.** { *; }
-keep interface org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**

# ---------------------------------------------------------------------------------------------
# Room
# ---------------------------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# ---------------------------------------------------------------------------------------------
# Firebase AI Logic / App Check
# ---------------------------------------------------------------------------------------------
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**

# ---------------------------------------------------------------------------------------------
# Keep line numbers so release crash reports stay actionable
# ---------------------------------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
