// GX6 Remote — DeviceProfile unit tests (plain JVM, no Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Run: kotlinc DeviceProfile.kt DeviceProfileTest.kt -include-runtime -d /tmp/t.jar && java -jar /tmp/t.jar
package com.geniusx6.gx6remote

import com.geniusx6.gx6remote.device.*

private var passed = 0
private fun check(name: String, cond: Boolean) {
    check(cond) { "FAIL: $name" }; passed++; println("ok - $name")
}

fun main() {
    // Galaxy S26 Ultra class: 6.9" 1440x3120, ~500dpi bucket, 120Hz
    val s26 = DeviceFacts("SM-S948B", "samsung", 1440, 3120, 500, 120f, 411, false)
    val p26 = DeviceProfiler.profile(s26)
    check("S26 Ultra = large phone", p26.deviceClass == DeviceClass.LARGE_PHONE)
    check("S26 keyboard <=26% portrait", p26.keyboardPanelMaxFraction <= 0.26f)
    check("S26 120Hz -> 30fps cap", p26.displayFpsCap == 30)
    check("S26 smooth scaling", p26.smoothScaling)
    check("S26 prefer landscape for PC", p26.preferLandscape)
    val s26land = DeviceProfiler.profile(s26.copy(landscape = true,
        widthPx = 3120, heightPx = 1440))
    check("S26 landscape keyboard smaller (dp)", s26land.keyboardPanelMaxDp < p26.keyboardPanelMaxDp)
    check("S26 landscape keys shorter", s26land.specialKeyHeightDp < p26.specialKeyHeightDp)

    // Small phone: 720x1600, 320dpi, 60Hz
    val small = DeviceFacts("Pixel 6a", "Google", 1080, 2400, 420, 60f, 360, false)
    val ps = DeviceProfiler.profile(small)
    check("small phone compact/large sane", ps.deviceClass == DeviceClass.COMPACT_PHONE ||
        ps.deviceClass == DeviceClass.LARGE_PHONE)
    check("small 60Hz -> 24fps", ps.displayFpsCap == 24)
    val tiny = DeviceFacts("OldPhone", "X", 720, 1280, 320, 60f, 320, true)
    val pt = DeviceProfiler.profile(tiny)
    check("tiny = compact", pt.deviceClass == DeviceClass.COMPACT_PHONE)
    check("tiny landscape icon-only bar", pt.bottomBarIconOnly)

    // Tablet: 1600x2560 sw 800
    val tab = DeviceFacts("SM-X710", "samsung", 1600, 2560, 340, 90f, 800, false)
    val ptab = DeviceProfiler.profile(tab)
    check("tablet class", ptab.deviceClass == DeviceClass.TABLET)
    check("tablet bigger touch targets", ptab.touchTargetDp >= 48)
    check("tablet no forced landscape", !ptab.preferLandscape)

    // Foldable open: hinge sensor, sw 673, angle 180; closed: sw 360 angle 5
    val foldOpen = DeviceFacts("SM-F956B", "samsung", 1856, 2160, 420, 120f, 673,
        false, hingeAngleDeg = 178f, hasHingeSensor = true)
    check("fold open", DeviceProfiler.profile(foldOpen).deviceClass ==
        DeviceClass.FOLDABLE_OPEN)
    val foldClosed = DeviceFacts("SM-F956B", "samsung", 968, 2376, 420, 120f, 360,
        false, hingeAngleDeg = 4f, hasHingeSensor = true)
    check("fold closed", DeviceProfiler.profile(foldClosed).deviceClass ==
        DeviceClass.FOLDABLE_CLOSED)
    check("summary mentions model+Hz", p26.summary.contains("120Hz") &&
        p26.summary.contains("SM-S948B"))
    println("DeviceProfileTest: $passed passed")
}
