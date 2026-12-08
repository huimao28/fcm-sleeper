# Keep Shizuku entry points reachable from the manifest / reflection.
-keep class rikka.shizuku.** { *; }
-keep class com.huimaotech.fcmsleeper.service.ShellUserService { *; }
-keep class com.huimaotech.fcmsleeper.service.SleepMonitorService { *; }
-keep class com.huimaotech.fcmsleeper.service.ServiceRestoreReceiver { *; }
-keep interface com.huimaotech.fcmsleeper.IShellService { *; }
-keep class * extends android.content.ContentProvider
-dontwarn rikka.shizuku.**
