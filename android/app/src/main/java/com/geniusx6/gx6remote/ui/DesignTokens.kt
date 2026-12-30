// Reach GX6 — design tokens (Android, native Views, no third-party libraries)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
//
// Single source of truth for the GX6 visual language (v1.7: light +
// dark). Brand colours are sampled from the GX avatar (red "G", green
// "X"); the primary red is deepened to #E31B23 so white text on it
// passes WCAG AA (4.7:1) in both themes. Every text/background pairing
// used in the app is ≥ 4.5:1 in BOTH palettes (light values noted in
// apply()). Call Gx.Color.apply(dark) before building any screen; the
// video letterbox stays near-black in both themes so the remote picture
// is never washed out. res/values/colors.xml + values-night/ mirror the
// handful of tokens the theme/splash need before Kotlin runs.
package com.geniusx6.gx6remote.ui

object Gx {

    /**
     * Colours (ARGB ints). Dynamic: [apply] swaps the whole palette
     * between the dark and light GX themes. Defaults are dark so any
     * view built before apply() still looks right on the splash.
     */
    object Color {
        var isDark = true
            private set

        // Surfaces.
        var bg = 0xFF0B0B0D.toInt()            // app background
        var bgDeep = 0xFF060607.toInt()        // video letterbox (both themes)
        var canvasTop = 0xFF141419.toInt()     // connect-screen gradient top
        var surface = 0xFF16181D.toInt()       // cards, inputs, panels
        var surfaceElevated = 0xFF1E2128.toInt() // raised cards, chips, keys
        var surfacePressed = 0xFF262B35.toInt()
        var glass = 0xE6121418.toInt()         // HUD bars (90% opaque)
        var glassPanel = 0xF216181D.toInt()    // slide-up panels (95%)
        var border = 0xFF2A2E37.toInt()        // hairlines / card stroke
        var borderStrong = 0xFF3A404D.toInt()  // input stroke, focus ring base
        var scrim = 0x99000000.toInt()

        // Brand — red G, green X. Fills are shared; "Bright" text/icon
        // variants deepen on light so they stay ≥ 4.5:1.
        var brandRed = 0xFFE31B23.toInt()      // primary actions (white 4.7:1)
        var brandRedDark = 0xFFB30F18.toInt()  // gradient end / pressed
        var brandRedBright = 0xFFF04A52.toInt() // red text/icons (dark 5.4:1)
        var brandGreen = 0xFF2FA97C.toInt()    // avatar X, deepened for fills
        var brandGreenBright = 0xFF3ECF97.toInt() // green text/icons (dark 9.9:1)
        var brandGreenDark = 0xFF1E7A55.toInt() // white text on it: 5.3:1

        // Text — all ≥ 4.5:1 on bg and surface in both themes.
        var textPrimary = 0xFFF5F7FA.toInt()
        var textSecondary = 0xFFB8BEC9.toInt()
        var textMuted = 0xFF9AA3B2.toInt()     // hints, captions
        var textOnBrand = 0xFFFFFFFF.toInt()

        // Semantic + state fills (banners, tips).
        val success: Int get() = brandGreenBright
        var danger = 0xFFFF6B6B.toInt()        // danger text/icons
        val dangerFill: Int get() = brandRed   // danger button fill
        var warning = 0xFFFFB224.toInt()
        var info = 0xFF6CB8FF.toInt()
        var disabled = 0xFF4A505C.toInt()
        var errorFill = 0xFF2A1215.toInt()
        var errorText = 0xFFFFD7D7.toInt()
        var successFill = 0xFF0F241B.toInt()
        var successText = 0xFFCFF5E2.toInt()
        var warningFill = 0xFF2A1E08.toInt()
        var tipFill = 0xFF12241C.toInt()
        var tipText = 0xFFD9F5E7.toInt()

        /** Swap the palette. Light text: primary 15.9:1, secondary
         *  9.2:1, muted 6.0:1 on white; green text #146C43 6.2:1,
         *  red text #C8102E 5.9:1, danger #B42318 6.6:1. */
        fun apply(dark: Boolean) {
            isDark = dark
            if (dark) {
                bg = 0xFF0B0B0D.toInt(); canvasTop = 0xFF141419.toInt()
                surface = 0xFF16181D.toInt(); surfaceElevated = 0xFF1E2128.toInt()
                surfacePressed = 0xFF262B35.toInt()
                glass = 0xE6121418.toInt(); glassPanel = 0xF216181D.toInt()
                border = 0xFF2A2E37.toInt(); borderStrong = 0xFF3A404D.toInt()
                brandRedBright = 0xFFF04A52.toInt()
                brandGreen = 0xFF2FA97C.toInt(); brandGreenBright = 0xFF3ECF97.toInt()
                brandGreenDark = 0xFF1E7A55.toInt()
                textPrimary = 0xFFF5F7FA.toInt(); textSecondary = 0xFFB8BEC9.toInt()
                textMuted = 0xFF9AA3B2.toInt()
                danger = 0xFFFF6B6B.toInt(); warning = 0xFFFFB224.toInt()
                info = 0xFF6CB8FF.toInt(); disabled = 0xFF4A505C.toInt()
                errorFill = 0xFF2A1215.toInt(); errorText = 0xFFFFD7D7.toInt()
                successFill = 0xFF0F241B.toInt(); successText = 0xFFCFF5E2.toInt()
                warningFill = 0xFF2A1E08.toInt()
                tipFill = 0xFF12241C.toInt(); tipText = 0xFFD9F5E7.toInt()
            } else {
                bg = 0xFFF4F5F7.toInt(); canvasTop = 0xFFFFFFFF.toInt()
                surface = 0xFFFFFFFF.toInt(); surfaceElevated = 0xFFEEF0F3.toInt()
                surfacePressed = 0xFFE2E5EA.toInt()
                glass = 0xEBFFFFFF.toInt(); glassPanel = 0xF5FFFFFF.toInt()
                border = 0xFFD8DCE3.toInt(); borderStrong = 0xFF7A8494.toInt()
                brandRedBright = 0xFFC8102E.toInt()
                brandGreen = 0xFF1E7A55.toInt(); brandGreenBright = 0xFF146C43.toInt()
                brandGreenDark = 0xFF146C43.toInt()
                textPrimary = 0xFF14161A.toInt(); textSecondary = 0xFF3E4654.toInt()
                textMuted = 0xFF5A6373.toInt()
                danger = 0xFFB42318.toInt(); warning = 0xFF8A5A00.toInt()
                info = 0xFF175CD3.toInt(); disabled = 0xFF98A2B3.toInt()
                errorFill = 0xFFFDECEA.toInt(); errorText = 0xFF7A1F1A.toInt()
                successFill = 0xFFE6F4EA.toInt(); successText = 0xFF0F5132.toInt()
                warningFill = 0xFFFFF4E0.toInt()
                tipFill = 0xFFE6F4EA.toInt(); tipText = 0xFF0F3D2E.toInt()
            }
            bgDeep = 0xFF060607.toInt() // letterbox never lightens
            brandRed = 0xFFE31B23.toInt(); brandRedDark = 0xFFB30F18.toInt()
            textOnBrand = 0xFFFFFFFF.toInt(); scrim = 0x99000000.toInt()
        }
    }

    /** 4dp spacing scale. */
    object Space {
        const val xxs = 2
        const val xs = 4
        const val sm = 8
        const val md = 12
        const val lg = 16
        const val xl = 20
        const val xxl = 24
        const val xxxl = 32
        const val screen = 20          // horizontal screen padding (phones)
        const val cardPadding = 20
        const val sectionGap = 24
    }

    /** Corner radii (dp). */
    object Radius {
        const val sm = 8
        const val md = 12              // inputs, keys, chips
        const val lg = 16              // buttons, rows
        const val xl = 20              // cards
        const val xxl = 28             // hero / dialog
        const val pill = 999
    }

    /** Type scale (sp). Minimum 12sp anywhere; body 15sp. */
    object Type {
        const val display = 34f        // app name on connect hero
        const val title = 20f          // dialog / panel titles
        const val headline = 17f       // section headings
        const val body = 15f
        const val bodySmall = 14f
        const val label = 13f          // field labels, buttons
        const val caption = 12f        // hints, stats, footer
        const val button = 15f
        const val buttonPrimary = 17f
    }

    /** Elevation (dp) for View.elevation shadows. */
    object Elevation {
        const val card = 2f
        const val raised = 4f
        const val hud = 8f
        const val fab = 10f
        const val dialog = 16f
    }

    /** Sizes (dp). Touch targets never go below [touchTarget]. */
    object Size {
        const val touchTarget = 48     // WCAG / Material minimum
        const val inputHeight = 56
        const val buttonHeight = 52
        const val primaryButtonHeight = 58
        const val hudBarHeight = 60    // session top/bottom bars (portrait)
        const val hudBarHeightLandscape = 52
        const val fab = 58
        const val icon = 22
        const val iconSmall = 18
        const val logoHero = 104
        const val contentMaxWidth = 560 // connect column cap on tablets
    }

    /** Motion (ms). Subtle: fade/slide/press only, nothing looping. */
    object Motion {
        const val fast = 120L          // button press
        const val normal = 220L        // panels, state changes
        const val enter = 360L         // screen / section entrance
        const val stagger = 45L        // per-section entrance delay
        const val pressScale = 0.97f
    }

    /** Stroke widths (dp). */
    object Stroke {
        const val hairline = 1
        const val input = 1
        const val focus = 2
        const val ring = 2
    }
}
