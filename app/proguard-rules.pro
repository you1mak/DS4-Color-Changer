# R8 Full-Mode rules for DS4 LED Studio

# Keep Android entry points referenced from AndroidManifest.xml
-keep public class com.youmak.ps4led.MainActivity
-keep public class com.youmak.ps4led.LedMonitorService
-keep public class com.youmak.ps4led.BootReceiver

# Keep custom View constructors inflated from XML
-keepclassmembers public class com.youmak.ps4led.*View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Remove verbose/debug logging calls in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Strip Kotlin null-check/debug metadata overhead where safe
-dontwarn kotlin.**
-dontwarn kotlinx.**
