// GX6 Remote — design tokens (Android, native Views, no third-party libraries)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
//
// Single source of truth for the GX6 visual language. Brand colours are
// sampled from the GX avatar (red "G" ≈ #E03840, green "X" ≈ #309870 on
// near-black); the primary red is deepened to #E31B23 so white text on it
// passes WCAG AA (4.7:1). Every text/background pairing used in the app
// is ≥ 4.5:1 — verified values are noted beside the colours.
// res/values/colors.xml mirrors the handful of tokens the theme/splash
// need before Kotlin runs; keep the two in sync.
package com.geniusx6.gx6remote.ui

object Gx {

    /** Colours (ARGB ints). Dark theme only, by design. */
    object Color {
        // Surfaces — near-black brand canvas, layered cards.
        val bg = 0xFF0B0B0D.toInt()            // app background
        val bgDeep = 0xFF060607.toInt()        // session / video letterbox
        val surface = 0xFF16181D.toInt()       // cards, inputs, panels
        val surfaceElevated = 0xFF1E2128.toInt() // raised cards, chips, keys
        val surfacePressed = 0xFF262B35.toInt()
        val glass = 0xE6121418.toInt()         // HUD bars (90% opaque)
        val glassPanel = 0xF216181D.toInt()    // slide-up panels (95%)
        val border = 0xFF2A2E37.toInt()        // hairlines / card stroke
        val borderStrong = 0xFF3A404D.toInt()  // input stroke, focus ring base
        val scrim = 0x99000000.toInt()

        // Brand — red G, green X, black.
        val brandRed = 0xFFE31B23.toInt()      // primary actions (white text 4.7:1)
        val brandRedDark = 0xFFB30F18.toInt()  // gradient end / pressed
        val brandRedBright = 0xFFF04A52.toInt() // red text/icons on dark (5.4:1)
        val brandGreen = 0xFF2FA97C.toInt()    // avatar X, deepened for fills
        val brandGreenBright = 0xFF3ECF97.toInt() // green text/icons on dark (9.9:1)
        val brandGreenDark = 0xFF1E7A55.toInt() // white text on it: 5.3:1

        // Text — all ≥ 4.5:1 on bg and surface.
        val textPrimary = 0xFFF5F7FA.toInt()   // 16.6:1 on surface
        val textSecondary = 0xFFB8BEC9.toInt() // 9.5:1 on surface
        val textMuted = 0xFF9AA3B2.toInt()     // 7.0:1 on surface (hints, captions)
        val textOnBrand = 0xFFFFFFFF.toInt()

        // Semantic.
        val success = brandGreenBright
        val danger = 0xFFFF6B6B.toInt()        // danger text/icons on dark (6.4:1)
        val dangerFill = brandRed              // danger button fill (white 4.7:1)
        val warning = 0xFFFFB224.toInt()       // 9.9:1 on surface
        val info = 0xFF6CB8FF.toInt()
        val disabled = 0xFF4A505C.toInt()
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
