# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Keep Capacitor core, annotations, & plugins intact while R8 obfuscates the remaining >75% of DEX code
-keep class com.getcapacitor.** { *; }
-keep interface com.getcapacitor.** { *; }
-keep @com.getcapacitor.annotation.CapacitorPlugin public class * { *; }
-keep public class * extends com.getcapacitor.Plugin { *; }
-keep class com.capacitorjs.** { *; }
-keep class io.capawesome.** { *; }
-keep class com.revenuecat.purchases.capacitor.** { *; }
-keep class com.verse.feed.** { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
    @com.getcapacitor.annotation.PermissionCallback <methods>;
    @com.getcapacitor.annotation.ActivityCallback <methods>;
    @com.getcapacitor.PluginMethod public <methods>;
}
-keepattributes *Annotation*,RuntimeVisibleAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-dontwarn **

# Narrowed replacement for com.google.firebase:firebase-auth consumer rules (avoids keeping 8,200+ gms.internal.ads/etc. classes)
-keepclasseswithmembernames interface * {
    @retrofit.http.* <methods>;
}
-keep class com.google.android.gms.internal.firebase-auth-api.** { *; }
-keepclassmembers class * extends com.google.android.gms.internal.firebase-auth-api.zzalf {
    <fields>;
}
-keep class com.android.billingclient.** { *; }
-keep class com.google.android.gms.internal.play_billing.** { *; }
-keep class com.facebook.** { *; }
-keep class com.android.installreferrer.** { *; }
-keep class com.google.firebase.analytics.** { *; }
-keep class com.google.android.ump.** { *; }
-keep class com.google.android.play.core.** { *; }
