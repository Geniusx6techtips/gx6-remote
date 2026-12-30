// Reach GX6 — pure UI decisions (theme + one-time tips), v1.7
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// No Android imports: unit-tested on a plain JVM (UiLogicTest).
package com.geniusx6.gx6remote.ui

/** Appearance choice stored in prefs ("theme_mode"). */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

object UiLogic {

    /** Parse the stored preference; anything unknown means SYSTEM. */
    fun themeMode(stored: String?): ThemeMode = when (stored?.lowercase()) {
        "light" -> ThemeMode.LIGHT
        "dark" -> ThemeMode.DARK
        else -> ThemeMode.SYSTEM
    }

    fun themeModeKey(mode: ThemeMode): String = mode.name.lowercase()

    /** Resolve to dark-or-not given the system's night state. */
    fun isDark(mode: ThemeMode, systemNight: Boolean): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemNight
    }

    /**
     * One-time tip visibility. A tip shows only when the user has not
     * tapped "Got it" (persisted [dismissedForever]) and has not tapped
     * "Show next time" during this launch ([hiddenThisLaunch]).
     */
    fun tipVisible(dismissedForever: Boolean, hiddenThisLaunch: Boolean): Boolean =
        !dismissedForever && !hiddenThisLaunch

    /** Pref key for a tip's permanent dismissal. */
    fun tipPrefKey(tipId: String): String = "tip_${tipId}_done"
}
