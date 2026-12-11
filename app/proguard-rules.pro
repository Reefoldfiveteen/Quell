# Keep Shizuku API & reflection entry points used by ShizukuBridge
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep interface moe.shizuku.** { *; }

# Keep Room entities, DAOs, and Database implementations
-keep class com.reefx.quell.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Keep Android components & ViewModels instantiated by reflection
-keep class com.reefx.quell.MainActivity { *; }
-keep class com.reefx.quell.ui.MainViewModel { *; }
-keep class com.reefx.quell.data.system.BootGuardReceiver { *; }
-keep class com.reefx.quell.data.system.GuardMonitorService { *; }

# Keep enums parsed via valueOf (ThemePreference, TempUnit, SizeUnit, AppLanguage, etc.)
-keepclassmembers enum com.reefx.quell.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
