// Reach GX6 — small UI builders on top of the design tokens (Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Native Views only, no third-party libraries. All colours/sizes come from
// DesignTokens.kt (object Gx) — no magic values in screens.
package com.geniusx6.gx6remote.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.TextView

/** dp -> px using this view's display density. */
fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
fun View.dp(v: Int): Int = context.dp(v)

/** Rounded surface with optional hairline stroke — cards, inputs, chips. */
fun Context.surface(
    fill: Int = Gx.Color.surface,
    radiusDp: Int = Gx.Radius.lg,
    strokeColor: Int = Gx.Color.border,
    strokeDp: Int = Gx.Stroke.hairline,
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    setColor(fill)
    cornerRadius = dp(radiusDp).toFloat()
    if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
}

/** Pill / fully-rounded surface. */
fun Context.pill(fill: Int, strokeColor: Int = Gx.Color.border): GradientDrawable =
    surface(fill, Gx.Radius.pill, strokeColor)

/** Brand-red primary gradient (Connect, floating keyboard button). */
fun Context.primaryGradient(radiusDp: Int = Gx.Radius.lg): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Gx.Color.brandRed, Gx.Color.brandRedDark),
    ).apply { cornerRadius = dp(radiusDp).toFloat() }

/** Subtle vertical canvas gradient for the connect screen. */
fun Context.canvasGradient(): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    // Light theme fades white -> app bg; dark fades raised -> letterbox.
    if (Gx.Color.isDark) intArrayOf(Gx.Color.canvasTop, Gx.Color.bg, Gx.Color.bgDeep)
    else intArrayOf(Gx.Color.canvasTop, Gx.Color.bg, Gx.Color.bg),
)

/**
 * Glass HUD bar: translucent dark fill with a single hairline on one edge
 * ([hairlineAtBottom] for the top bar, false for the bottom bar/panel).
 */
fun Context.glassBar(hairlineAtBottom: Boolean): LayerDrawable {
    val fill = GradientDrawable().apply { setColor(Gx.Color.glass) }
    val line = GradientDrawable().apply { setColor(Gx.Color.border) }
    val layers = LayerDrawable(arrayOf(fill, line))
    layers.setLayerHeight(1, dp(Gx.Stroke.hairline))
    layers.setLayerGravity(
        1, if (hairlineAtBottom) android.view.Gravity.BOTTOM
        else android.view.Gravity.TOP)
    return layers
}

/** Tinted vector icon drawable at a token size, ready for compound use. */
fun Context.icon(resId: Int, tint: Int, sizeDp: Int = Gx.Size.icon): Drawable? {
    val d = getDrawable(resId)?.mutate() ?: return null
    d.setTint(tint)
    val px = dp(sizeDp)
    d.setBounds(0, 0, px, px)
    return d
}

/** Put a tinted icon before a button/label's text. */
fun TextView.setLeadingIcon(resId: Int, tint: Int, sizeDp: Int = Gx.Size.iconSmall) {
    setCompoundDrawables(context.icon(resId, tint, sizeDp), null, null, null)
    compoundDrawablePadding = context.dp(Gx.Space.sm)
}

/** Put a tinted icon above a button's text (session tab-bar style). */
fun Button.setTopIcon(resId: Int, tint: Int, sizeDp: Int = Gx.Size.icon) {
    setCompoundDrawables(null, context.icon(resId, tint, sizeDp), null, null)
    compoundDrawablePadding = context.dp(Gx.Space.xxs)
}

/**
 * Subtle press feedback: quick scale-down on touch, spring back on
 * release/cancel. Returns false from the touch listener so clicks,
 * long-presses and accessibility actions behave exactly as before.
 */
fun View.pressFeedback() {
    if (context.reducedMotion()) return
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate()
                .scaleX(Gx.Motion.pressScale).scaleY(Gx.Motion.pressScale)
                .setDuration(Gx.Motion.fast).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                .scaleX(1f).scaleY(1f).setDuration(Gx.Motion.fast).start()
        }
        false
    }
}

/** True when the user turned animations off system-wide (a11y). */
fun Context.reducedMotion(): Boolean = try {
    Settings.Global.getFloat(contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (_: Exception) { false }

/** Entrance: fade + gentle rise. [delayMs] staggers sibling sections.
 *  Instant (no motion) when the system animator scale is off. */
fun View.fadeSlideIn(delayMs: Long = 0) {
    if (context.reducedMotion()) { alpha = 1f; translationY = 0f; return }
    alpha = 0f
    translationY = context.dp(14).toFloat()
    animate().alpha(1f).translationY(0f)
        .setStartDelay(delayMs)
        .setDuration(Gx.Motion.enter)
        .setInterpolator(DecelerateInterpolator())
        .start()
}

/** Panel entrance: slide up from just below its resting place + fade. */
fun View.slideUpIn() {
    if (context.reducedMotion()) { alpha = 1f; translationY = 0f; return }
    alpha = 0f
    translationY = context.dp(24).toFloat()
    animate().alpha(1f).translationY(0f)
        .setDuration(Gx.Motion.normal)
        .setInterpolator(DecelerateInterpolator())
        .start()
}

/** Mark a TextView as an accessibility heading (API 28+; no-op below). */
fun TextView.asHeading() {
    if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
}

/** Two-state tint list (checked/unchecked) for switches and chips. */
fun stateTint(on: Int, off: Int): ColorStateList = ColorStateList(
    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
    intArrayOf(on, off),
)

/** Gentle dismissal: fade + slight drop, then GONE (tips, banners).
 *  Instant when reduced motion is on; [after] runs either way. */
fun View.fadeOutGone(after: () -> Unit = {}) {
    if (context.reducedMotion() || visibility != View.VISIBLE) {
        visibility = View.GONE; alpha = 1f; translationY = 0f; after(); return
    }
    animate().alpha(0f).translationY(context.dp(8).toFloat())
        .setDuration(Gx.Motion.normal)
        .withEndAction {
            visibility = View.GONE; alpha = 1f; translationY = 0f; after()
        }.start()
}
