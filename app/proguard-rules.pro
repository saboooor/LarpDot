# Android framework reflection target used for status bar shortcuts
-dontwarn android.app.StatusBarManager

# Keep enum values serialized by name in SharedPreferences and JSON backups
-keepclassmembers enum ca.saboor.larpdot.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve Compose & Kotlin metadata needed by runtime inspection
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
