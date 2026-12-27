# SAMIRA - Professional Premium Android App
# ProGuard/R8 rules for release builds

-dontusemixedcaseclassnames
-dontskipnonpubliclibraryclassmembers
-verbose

-keep class androidx.room.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class com.google.gson.** { *; }
-keep class com.samira.assistant.** { *; }

-keepnames class * implements android.os.Parcelable
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

-keepclassmembers class ** {
    @androidx.room.* *;
}
