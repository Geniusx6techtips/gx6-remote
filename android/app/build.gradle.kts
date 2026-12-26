// GX6 Remote — Android controller (native Kotlin Views, zero dependencies)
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
        versionCode = 6
        versionName = "1.5"
    }

    buildTypes {
        release {
            // Debug/sideload builds unminified; enable for store releases.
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
    // Deliberately empty: native Kotlin Views only (design tokens in
    // ui/DesignTokens.kt), so the app needs no libraries at all.
}
