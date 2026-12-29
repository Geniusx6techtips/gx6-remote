// GX6 Remote — Android controller (native Kotlin Views, no third-party libraries)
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
        versionCode = 7
        versionName = "1.6"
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
    // ui/DesignTokens.kt), so the app needs no third-party libraries beyond the Kotlin standard library (Apache-2.0, see THIRD-PARTY-LICENSES.md).
}
