# libVLC calls back into its Java classes from native code (events, media, dialogs): keep them all.
-keep class org.videolan.libvlc.** { *; }
-keep class org.videolan.medialibrary.** { *; }
-dontwarn org.videolan.**
