# Preserve kotlinx.serialization metadata & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.tomatofocus.hyper.**$$serializer { *; }
-keepclassmembers class com.tomatofocus.hyper.** { *** Companion; }
-keepclasseswithmembers class com.tomatofocus.hyper.** { kotlinx.serialization.KSerializer serializer(...); }

# Preserve Room entities & DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Preserve AppOpsManager reflection target used for HyperOS 10020/10021 checks
-keepclassmembers class android.app.AppOpsManager {
    public int checkOpNoThrow(int, int, java.lang.String);
}

# Compose Multiplatform / miuix / shapes / haze
-dontwarn org.jetbrains.compose.**
-dontwarn top.yukonga.miuix.**
-dontwarn dev.chrisbanes.haze.**
-dontwarn io.github.kyant0.**
-dontwarn com.materialkolor.**
-dontwarn androidx.compose.**

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class com.tomatofocus.hyper.**_HiltComponents* { *; }

# Keep source line numbers for debugging crashes
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
