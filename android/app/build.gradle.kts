// GX6 Remote — Android controller (v1 skeleton)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.geniusx6.gx6remote"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.geniusx6.gx6remote"
        minSdk = 26          // Android 8.0+ (WebView + TLS 1.2 baseline)
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // Skeleton: no shrinking/obfuscation until the app is real
            // and tested. Turn minify on for store releases later.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Deliberately empty: the controller is the web UI in a WebView,
    // so the native shell needs no libraries. Add AndroidX only when
    // a native screen actually needs it.
}
