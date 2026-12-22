# Keep Xposed module entry point and libxposed framework hooks
-keep class com.kooritea.fcmfix.XposedMain { *; }
-keep class com.kooritea.fcmfix.xposed.** { *; }
-keep class com.kooritea.fcmfix.libxposed.** { *; }
-keep class io.github.libxposed.** { *; }
-dontwarn io.github.libxposed.**
