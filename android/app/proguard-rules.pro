# Keep Capacitor core, plugin annotations, & JS bridges intact while letting R8 optimize SDKs cleanly
-keep class com.getcapacitor.** { *; }
-keep interface com.getcapacitor.** { *; }
-keep @com.getcapacitor.annotation.CapacitorPlugin public class * { *; }
-keep public class * extends com.getcapacitor.Plugin { *; }
-keep class com.capacitorjs.** { *; }
-keep class io.capawesome.** { *; }
-keep class com.revenuecat.purchases.capacitor.** { *; }
-keep class com.verse.feed.MainActivity { *; }
-keep class com.verse.feed.MainActivity$* { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
    @com.getcapacitor.annotation.PermissionCallback <methods>;
    @com.getcapacitor.annotation.ActivityCallback <methods>;
    @com.getcapacitor.PluginMethod public <methods>;
}
-keepattributes *Annotation*,RuntimeVisibleAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-dontwarn **

# Narrowed replacement for com.google.firebase:firebase-auth consumer rules
-keepclasseswithmembernames interface * {
    @retrofit.http.* <methods>;
}
-keepclassmembers class * extends com.google.android.gms.internal.firebase-auth-api.zzalf {
    <fields>;
}

# Keep Room *_Impl database & WorkManager worker constructors (required under AGP 9.0 R8)
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
