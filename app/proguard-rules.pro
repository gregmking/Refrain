# App-specific R8 rules go here. Libraries ship their own consumer rules.

# Release builds drop verbose, debug and info logging (scan timings, loudness measurements).
# Warnings and errors stay, and never include song names, ids or file locations.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
