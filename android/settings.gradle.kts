// GX6 Remote — Android controller (v1 skeleton)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "GX6Remote"
include(":app")
