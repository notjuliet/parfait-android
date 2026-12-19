# kotlinx.serialization: kept by its own rules, shipped with the library.
-dontwarn org.slf4j.**

# A release says nothing of what it's doing in the log, only what went wrong: Log.d, .v and .i calls taken out.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
    public static int i(...);
}
