// Reach GX6 — theme/tip logic tests (plain JVM, no Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Run: kotlinc UiLogic.kt UiLogicTest.kt -include-runtime -d /tmp/t.jar && java -jar /tmp/t.jar
package com.geniusx6.gx6remote

import com.geniusx6.gx6remote.ui.ThemeMode
import com.geniusx6.gx6remote.ui.UiLogic

private var passed = 0
private fun check(name: String, actual: Any?, expected: Any?) {
    check(actual == expected) { "FAIL: $name\n  actual=$actual\n  expect=$expected" }
    passed++; println("ok - $name")
}

fun main() {
    check("stored light", UiLogic.themeMode("light"), ThemeMode.LIGHT)
    check("stored dark", UiLogic.themeMode("dark"), ThemeMode.DARK)
    check("stored system", UiLogic.themeMode("system"), ThemeMode.SYSTEM)
    check("stored null = system", UiLogic.themeMode(null), ThemeMode.SYSTEM)
    check("stored junk = system", UiLogic.themeMode("banana"), ThemeMode.SYSTEM)
    check("key round-trip", UiLogic.themeMode(UiLogic.themeModeKey(ThemeMode.LIGHT)),
        ThemeMode.LIGHT)
    check("dark mode always dark", UiLogic.isDark(ThemeMode.DARK, false), true)
    check("light mode never dark", UiLogic.isDark(ThemeMode.LIGHT, true), false)
    check("system follows night", UiLogic.isDark(ThemeMode.SYSTEM, true), true)
    check("system follows day", UiLogic.isDark(ThemeMode.SYSTEM, false), false)
    check("tip fresh shows", UiLogic.tipVisible(false, false), true)
    check("tip got-it hides forever", UiLogic.tipVisible(true, false), false)
    check("tip show-next-time hides this launch",
        UiLogic.tipVisible(false, true), false)
    check("tip both hidden", UiLogic.tipVisible(true, true), false)
    check("tip pref key", UiLogic.tipPrefKey("connect"), "tip_connect_done")
    println("UiLogicTest: $passed checks passed")
}
