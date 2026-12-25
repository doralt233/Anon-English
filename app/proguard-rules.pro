# Anon English R8 / ProGuard rules
# Keep source file and line numbers for readable stack traces.
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# Kotlinx Serialization: keep serializers, companions, and @Serializable models.
-keep,includedescriptorclasses class com.anonenglish.app.**$$serializer { *; }
-keepclassmembers class com.anonenglish.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.anonenglish.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.anonenglish.app.** { *; }

# Keep enum values()/valueOf() used by Room, JSON, SharedPreferences, and Archive validation.
-keepclassmembers enum com.anonenglish.app.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Room entities, DAOs, database implementation, and query projection data classes.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class com.anonenglish.app.data.local.** { *; }
-keep @androidx.room.Dao class com.anonenglish.app.data.local.** { *; }
-keep class com.anonenglish.app.data.local.WordStatus { *; }
-keep class com.anonenglish.app.data.local.WordChange { *; }
-keep class com.anonenglish.app.data.local.DayStats { *; }
-keep class com.anonenglish.app.data.local.ExistingWordKey { *; }
-keep class com.anonenglish.app.data.local.Archive { *; }

# Keep Media3 custom audio processor.
-keep class com.anonenglish.app.ui.ExamProcessor { *; }

# Suppress harmless optional platform warnings from OkHttp / Kotlin / AndroidX.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn java.lang.invoke.StringConcatFactory
