# SIA - Professional Premium Android App
# ProGuard/R8 rules for release builds

-dontusemixedcaseclassnames
-dontskipnonpubliclibraryclassmembers
-verbose

-keep class androidx.room.** { *; }
-keep class androidx.lifecycle.** { *; }
-keep class com.google.gson.** { *; }
-keep class com.sia.assistant.** { *; }

# DeepSeek native PoW solver — JNI symbol must not be renamed
-keep class com.deepseek.crypto.PowCalculator { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

-keepnames class * implements android.os.Parcelable
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

-keepclassmembers class ** {
    @androidx.room.* *;
}
