// GX6 Remote — device detection + auto layout/quality profile (Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Pure Kotlin (no Android imports) so the logic is JVM unit-testable.
package com.geniusx6.gx6remote.device

import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class DeviceClass { COMPACT_PHONE, LARGE_PHONE, FOLDABLE_CLOSED, FOLDABLE_OPEN, TABLET }
enum class VideoScale { FIT, FILL_CROP }

/** Raw facts read from the phone in MainActivity. */
data class DeviceFacts(
    val model: String,
    val manufacturer: String,
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val refreshHz: Float,
    val smallestWidthDp: Int,
    val landscape: Boolean,
    val hingeAngleDeg: Float? = null,      // null = no hinge sensor / not foldable
    val hasHingeSensor: Boolean = false,
) {
    val widthDp: Int get() = (widthPx * 160f / densityDpi).roundToInt()
    val heightDp: Int get() = (heightPx * 160f / densityDpi).roundToInt()
    val diagonalInches: Float get() {
        val xdpi = densityDpi.toFloat()
        return sqrt((widthPx / xdpi) * (widthPx / xdpi) +
                    (heightPx / xdpi) * (heightPx / xdpi))
    }
    val aspect: Float get() =
        maxOf(widthPx, heightPx).toFloat() / minOf(widthPx, heightPx).toFloat()
}

/** Auto-chosen layout/quality. Everything the UI sizes from. */
data class LayoutProfile(
    val deviceClass: DeviceClass,
    val keyboardPanelMaxFraction: Float, // of screen height, panel never eats display
    val keyboardPanelMaxDp: Int,         // absolute cap (landscape = much smaller)
    val specialKeyHeightDp: Int,
    val specialKeyTextSp: Float,
    val touchTargetDp: Int,
    val bottomBarTextSp: Float,
    val bottomBarIconOnly: Boolean,
    val topBarHeightDp: Int,
    val typeFieldHeightDp: Int,
    val videoScale: VideoScale,
    val displayFpsCap: Int,
    val smoothScaling: Boolean,
    val preferLandscape: Boolean,
    val summary: String,
)

object DeviceProfiler {
    fun classify(f: DeviceFacts): DeviceClass {
        val sw = f.smallestWidthDp
        val foldable = f.hasHingeSensor || f.hingeAngleDeg != null
        return when {
            foldable && (sw >= 600 || (f.hingeAngleDeg ?: 180f) > 30f && sw >= 500) ->
                DeviceClass.FOLDABLE_OPEN
            foldable -> DeviceClass.FOLDABLE_CLOSED
            sw >= 600 -> DeviceClass.TABLET
            // Large phone: big diagonal or tall/high-res panel (S26 Ultra class)
            f.diagonalInches >= 6.5f || f.heightDp >= 780 || sw >= 400 ->
                DeviceClass.LARGE_PHONE
            else -> DeviceClass.COMPACT_PHONE
        }
    }

    fun profile(f: DeviceFacts): LayoutProfile {
        val cls = classify(f)
        val land = f.landscape
        // Keyboard panel budget: display must stay the biggest thing.
        // Landscape height is scarce -> much smaller fraction.
        val kbFraction = when {
            land && cls == DeviceClass.TABLET -> 0.34f
            land -> 0.30f
            cls == DeviceClass.TABLET || cls == DeviceClass.FOLDABLE_OPEN -> 0.30f
            cls == DeviceClass.LARGE_PHONE -> 0.26f
            else -> 0.24f
        }
        val keyH = when {
            land -> 32
            cls == DeviceClass.TABLET || cls == DeviceClass.FOLDABLE_OPEN -> 42
            cls == DeviceClass.LARGE_PHONE -> 38
            else -> 36
        }
        val fps = when {
            f.refreshHz >= 90f -> 30
            f.refreshHz >= 60f -> 24
            else -> 15
        }
        val summary = buildString {
            append("${f.manufacturer} ${f.model} · ")
            append("${f.widthPx}×${f.heightPx} @${f.densityDpi}dpi · ")
            append("%.1f\" · ".format(f.diagonalInches))
            append("${f.refreshHz.roundToInt()}Hz · ")
            append(cls.name.lowercase().replace('_', ' '))
            if (f.hingeAngleDeg != null) append(" · hinge ${f.hingeAngleDeg.roundToInt()}°")
            append(if (land) " · landscape" else " · portrait")
        }
        return LayoutProfile(
            deviceClass = cls,
            keyboardPanelMaxFraction = kbFraction,
            keyboardPanelMaxDp = (f.heightDp * kbFraction).roundToInt().coerceAtLeast(96),
            specialKeyHeightDp = keyH,
            specialKeyTextSp = if (cls == DeviceClass.COMPACT_PHONE) 11f else 12f,
            touchTargetDp = if (cls == DeviceClass.TABLET ||
                cls == DeviceClass.FOLDABLE_OPEN) 48 else 44,
            bottomBarTextSp = if (land) 11f else 12f,
            bottomBarIconOnly = land && cls == DeviceClass.COMPACT_PHONE,
            topBarHeightDp = if (land) 36 else 44,
            typeFieldHeightDp = if (land) 36 else 40,
            // Tall phones: FIT keeps whole PC screen visible (no crop of
            // taskbar/menus); tablets/fold-open aspect is closer to 16:9.
            videoScale = VideoScale.FIT,
            displayFpsCap = fps,
            smoothScaling = f.densityDpi >= 320,
            preferLandscape = cls != DeviceClass.TABLET &&
                cls != DeviceClass.FOLDABLE_OPEN,
            summary = summary,
        )
    }
}
