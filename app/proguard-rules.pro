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

# Keep readable stack traces: CrashLogger ships them to the user for bug reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room entities and DAOs: keep them intact so schema validation and generated adapters
# can never disagree with the obfuscated names.
-keep class com.example.data.local.** { *; }
-keepclassmembers class com.example.data.local.** { *; }

# Settings enums (ThemeMode, AccentColor, ExpandedPlayerSkin, MiniPlayerBgMode, SortOrder,
# ...) are persisted in DataStore by name() and restored with valueOf(). R8 must neither
# rename/obfuscate them nor strip values()/valueOf(), otherwise a release update would
# silently reset the user's settings to defaults.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    *;
}
