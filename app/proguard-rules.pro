# Preserve generic signatures, annotations, and inner class metadata
-keepattributes Signature, *Annotation*, InnerClasses

# OkHttp 4.12 & Okio
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase
-keep class okio.** { *; }
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.*
-dontwarn javax.annotation.**

# AndroidX Lifecycle ViewModel / SuzyViewModel
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# AndroidX Biometric
-keepclassmembers class * extends androidx.biometric.BiometricPrompt$AuthenticationCallback {
    *;
}
-keep class androidx.biometric.BiometricPrompt$CryptoObject { *; }
-keepclassmembernames,allowobfuscation,allowshrinking class androidx.biometric.AuthenticationCallbackProvider$Api* {
    <methods>;
}

# App AndroidManifest services, receivers & data models
-keep class com.suzy.ai.service.** { *; }
-keep class com.suzy.ai.receiver.** { *; }
-keep class com.suzy.ai.data.** { *; }
