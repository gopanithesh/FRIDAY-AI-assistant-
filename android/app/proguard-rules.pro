# Personal AI Assistant ProGuard Rules

# ------------------- Retrofit / OkHttp -------------------
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes Exceptions

-keep class retrofit2.** { *; }
-keepclassmembernames interface * {
    @retrofit2.http.* <methods>;
}

# ------------------- GSON -------------------
-keepattributes Signature
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# ------------------- App Data Classes (Retrofit DTOs) -------------------
-keep class com.personal.assistant.data.remote.dto.** { *; }
-keepclassmembers class com.personal.assistant.data.remote.dto.** { *; }

# ------------------- Room -------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# ------------------- Hilt -------------------
-dontwarn dagger.hilt.**
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }

# ------------------- Compose -------------------
-keep class androidx.compose.** { *; }

# ------------------- Glance Widgets -------------------
-keep class androidx.glance.** { *; }

# ------------------- Security Crypto -------------------
-keep class androidx.security.crypto.** { *; }

# ------------------- WorkManager -------------------
-keep class androidx.work.** { *; }
-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.ListenableWorker { *; }

# ------------------- Kotlin Serialization -------------------
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}

# ------------------- General -------------------
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
