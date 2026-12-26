# GX6 Remote — Android controller (v1 skeleton)
# Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
# Keep the JS bridge callable from the web controller.
-keep class com.geniusx6.gx6remote.MainActivity$NativeBridge { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
