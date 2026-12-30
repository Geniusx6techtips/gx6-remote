// Reach GX6 — Android controller (polished native app, v1.7: light+dark GX polish)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Completely free and unlimited. No account, no tiers, no session cap.
//
// All visuals come from ui/DesignTokens.kt (object Gx) + ui/GxUi.kt
// builders: brand red/green, light + dark themes (Settings →
// Appearance, follows system by default), glass HUD bars, 48dp touch
// targets, AA contrast in both themes, content descriptions, subtle
// fade/slide/press motion that honours the system animator scale.
// One-time tips (Got it / Show next time) live on the connect and
// session screens. Protocol, crypto, live-keyboard, device-detect and
// updater logic are unchanged from v1.6.
package com.geniusx6.gx6remote

import android.app.Activity
import android.content.ClipData
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.geniusx6.gx6remote.net.GxSession
import com.geniusx6.gx6remote.ui.Gx
import com.geniusx6.gx6remote.ui.RemoteView
import com.geniusx6.gx6remote.ui.TouchMode
import com.geniusx6.gx6remote.ui.LiveKeyboardView
import com.geniusx6.gx6remote.ui.ThemeMode
import com.geniusx6.gx6remote.ui.UiLogic
import com.geniusx6.gx6remote.ui.asHeading
import com.geniusx6.gx6remote.ui.canvasGradient
import com.geniusx6.gx6remote.ui.dp
import com.geniusx6.gx6remote.ui.fadeOutGone
import com.geniusx6.gx6remote.ui.fadeSlideIn
import com.geniusx6.gx6remote.ui.glassBar
import com.geniusx6.gx6remote.ui.icon
import com.geniusx6.gx6remote.ui.pill
import com.geniusx6.gx6remote.ui.pressFeedback
import com.geniusx6.gx6remote.ui.primaryGradient
import com.geniusx6.gx6remote.ui.setLeadingIcon
import com.geniusx6.gx6remote.ui.setTopIcon
import com.geniusx6.gx6remote.ui.slideUpIn
import com.geniusx6.gx6remote.ui.stateTint
import com.geniusx6.gx6remote.ui.surface
import com.geniusx6.gx6remote.input.AndroidKeyMap
import com.geniusx6.gx6remote.input.TextOp
import com.geniusx6.gx6remote.device.DeviceFacts
import com.geniusx6.gx6remote.device.DeviceProfiler
import com.geniusx6.gx6remote.device.LayoutProfile
import com.geniusx6.gx6remote.update.ApkProvider
import com.geniusx6.gx6remote.update.ReleaseInfo
import com.geniusx6.gx6remote.update.UpdateCheck
import com.geniusx6.gx6remote.update.UpdateLogic
import com.geniusx6.gx6remote.update.Updater
import java.io.File
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity(), GxSession.Listener {

    private enum class BannerKind { LOADING, INFO, ERROR, SUCCESS }
    private enum class BtnStyle { PRIMARY, SECONDARY, GHOST, DANGER, ACTIVE }

    // Connect screen refs
    private lateinit var relayField: EditText
    private lateinit var deviceField: EditText
    private lateinit var codeField: EditText
    private lateinit var recentBox: LinearLayout
    private var connectBtn: Button? = null
    private var bannerBox: LinearLayout? = null
    private var bannerText: TextView? = null
    private var bannerIcon: ImageView? = null
    private var bannerSpinner: ProgressBar? = null
    private var bannerDismiss: ImageButton? = null
    // Tips the user put off with "Show next time" during this launch.
    private val tipsHiddenThisLaunch = mutableSetOf<String>()
    private var pendingBanner: Pair<String, BannerKind>? = null
    private var connecting = false

    // Session refs
    private var session: GxSession? = null
    private var remoteView: RemoteView? = null
    private var fpsChip: TextView? = null
    private var kbpsChip: TextView? = null
    private var ageChip: TextView? = null
    private var panelBox: LinearLayout? = null
    private var waitingOverlay: View? = null
    private var privacyOn = false
    private var connectedDevice = ""
    private val handler = Handler(Looper.getMainLooper())
    private var statsRunnable: Runnable? = null
    private var lastFrames = 0L; private var lastBytes = 0L; private var lastStatsAt = 0L
    private var displayFpsCap = 30
    private var lastShownFrame = 0L
    private val modifiers = mutableSetOf<String>()
    private var profile: LayoutProfile? = null
    private var facts: DeviceFacts? = null
    private var hingeAngle: Float? = null
    private var hasHinge = false
    private var panelKind: String? = null
    private var inSession = false
    private var keyboardOpen = false
    private var liveKeyboard: LiveKeyboardView? = null
    private var keyboardBtn: Button? = null
    private var floatKeyboardBtn: ImageButton? = null
    private var modeBtn: Button? = null

    // v1.6 in-app updater state. Checks/downloads run on their own
    // thread and NEVER interrupt a remote session: a prompt found
    // while connected/connecting is held until back on the connect
    // screen (pendingUpdatePrompt).
    private val updateIo = Executors.newSingleThreadExecutor()
    private var updateBusy = false
    private var updateDialogShowing = false
    private var pendingUpdatePrompt: ReleaseInfo? = null
    private var pendingInstallFile: File? = null
    private var awaitingInstallPermission = false
    @Volatile private var downloadCancelled = false
    private var privacyBtn: Button? = null

    /** Scan this phone: model, screen px/dpi/aspect, refresh, foldable hinge. */
    private fun detectDevice(): LayoutProfile {
        val dm = resources.displayMetrics
        val cfg = resources.configuration
        val refresh = try {
            @Suppress("DEPRECATION") windowManager.defaultDisplay.refreshRate
        } catch (_: Exception) { 60f }
        val f = DeviceFacts(
            model = Build.MODEL ?: "Android", manufacturer = Build.MANUFACTURER ?: "",
            widthPx = dm.widthPixels, heightPx = dm.heightPixels,
            densityDpi = dm.densityDpi, refreshHz = if (refresh > 0) refresh else 60f,
            smallestWidthDp = cfg.smallestScreenWidthDp,
            landscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE,
            hingeAngleDeg = hingeAngle, hasHingeSensor = hasHinge)
        facts = f
        val prof = DeviceProfiler.profile(f)
        profile = prof
        if (displayFpsCap == 30 && prof.displayFpsCap != 30) displayFpsCap = prof.displayFpsCap
        return prof
    }

    // ------------------------------------------------------------ builders
    private fun label(text: String, size: Float = Gx.Type.body,
                      color: Int = Gx.Color.textPrimary, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }

    private fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT,
                   h: Int = LinearLayout.LayoutParams.WRAP_CONTENT,
                   top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = surface(Gx.Color.surface, Gx.Radius.xl)
        setPadding(dp(Gx.Space.cardPadding), dp(Gx.Space.cardPadding),
            dp(Gx.Space.cardPadding), dp(Gx.Space.cardPadding))
        elevation = Gx.Elevation.card
    }

    /** Small pill with optional leading icon — trust row, stats, status. */
    private fun chip(text: String, iconRes: Int? = null,
                     fg: Int = Gx.Color.textSecondary,
                     fill: Int = Gx.Color.surfaceElevated): TextView =
        label(text, Gx.Type.caption, fg, bold = true).apply {
            background = pill(fill)
            setPadding(dp(Gx.Space.md), dp(Gx.Space.sm), dp(Gx.Space.md), dp(Gx.Space.sm))
            gravity = Gravity.CENTER_VERTICAL
            if (iconRes != null) setLeadingIcon(iconRes, fg, Gx.Size.iconSmall)
        }

    private fun gxButton(text: String, style: BtnStyle = BtnStyle.SECONDARY,
                         iconRes: Int? = null, desc: String? = null,
                         onClick: () -> Unit = {}): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = Gx.Type.button
        typeface = Typeface.DEFAULT_BOLD
        minHeight = dp(Gx.Size.touchTarget); minimumHeight = dp(Gx.Size.touchTarget)
        minWidth = dp(Gx.Size.touchTarget); minimumWidth = dp(Gx.Size.touchTarget)
        stateListAnimator = null
        setPadding(dp(Gx.Space.lg), dp(Gx.Space.sm), dp(Gx.Space.lg), dp(Gx.Space.sm))
        contentDescription = desc ?: text
        applyBtnStyle(style, iconRes)
        pressFeedback()
        setOnClickListener { onClick() }
    }

    private fun Button.applyBtnStyle(style: BtnStyle, iconRes: Int? = null) {
        val fg: Int
        when (style) {
            BtnStyle.PRIMARY -> { background = primaryGradient(); fg = Gx.Color.textOnBrand
                elevation = Gx.Elevation.raised }
            BtnStyle.ACTIVE -> { background = surface(Gx.Color.brandGreenDark, Gx.Radius.lg,
                Gx.Color.brandGreen); fg = Gx.Color.textOnBrand }
            BtnStyle.DANGER -> { background = surface(Gx.Color.surfaceElevated, Gx.Radius.lg,
                Gx.Color.brandRed); fg = Gx.Color.danger }
            BtnStyle.GHOST -> { background = surface(Color.TRANSPARENT, Gx.Radius.lg,
                Color.TRANSPARENT, 0); fg = Gx.Color.textSecondary }
            BtnStyle.SECONDARY -> { background = surface(Gx.Color.surfaceElevated, Gx.Radius.lg)
                fg = Gx.Color.textPrimary }
        }
        setTextColor(fg)
        if (iconRes != null) setLeadingIcon(iconRes, fg)
    }

    /** 48dp icon-only button with a spoken description. */
    private fun iconButton(iconRes: Int, desc: String, tint: Int = Gx.Color.textPrimary,
                           fill: Int = Gx.Color.surfaceElevated,
                           onClick: () -> Unit): ImageButton = ImageButton(this).apply {
        setImageDrawable(icon(iconRes, tint))
        background = surface(fill, Gx.Radius.md)
        contentDescription = desc
        scaleType = ImageView.ScaleType.CENTER
        minimumWidth = dp(Gx.Size.touchTarget); minimumHeight = dp(Gx.Size.touchTarget)
        pressFeedback()
        setOnClickListener { onClick() }
    }

    /** Labelled input with leading icon, focus ring and error state. */
    private fun field(labelText: String, hint: String, iconRes: Int,
                      inputType: Int = InputType.TYPE_CLASS_TEXT,
                      mono: Boolean = false, imeAction: Int = EditorInfo.IME_ACTION_NEXT):
            Pair<LinearLayout, EditText> {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val lab = label(labelText, Gx.Type.label, Gx.Color.textSecondary, bold = true)
        wrap.addView(lab)
        val input = EditText(this).apply {
            this.hint = hint
            setHintTextColor(Gx.Color.textMuted)
            setTextColor(Gx.Color.textPrimary)
            textSize = Gx.Type.body
            if (mono) typeface = Typeface.MONOSPACE
            background = surface(Gx.Color.surfaceElevated, Gx.Radius.md,
                Gx.Color.borderStrong)
            setPadding(dp(Gx.Space.lg), 0, dp(Gx.Space.lg), 0)
            this.inputType = inputType
            setSingleLine(true)
            imeOptions = imeAction
            contentDescription = labelText
            setLeadingIcon(iconRes, Gx.Color.textMuted)
            compoundDrawablePadding = dp(Gx.Space.md)
            layoutParams = lp(h = dp(Gx.Size.inputHeight), top = Gx.Space.sm)
            setOnFocusChangeListener { _, hasFocus ->
                if (tag != "error") background = surface(
                    Gx.Color.surfaceElevated, Gx.Radius.md,
                    if (hasFocus) Gx.Color.brandGreen else Gx.Color.borderStrong,
                    if (hasFocus) Gx.Stroke.focus else Gx.Stroke.input)
            }
        }
        lab.labelFor = input.id.takeIf { it != View.NO_ID } ?: View.generateViewId()
            .also { input.id = it }
        wrap.addView(input)
        return wrap to input
    }

    private fun markFieldError(input: EditText, error: Boolean) {
        input.tag = if (error) "error" else null
        input.background = surface(Gx.Color.surfaceElevated, Gx.Radius.md,
            if (error) Gx.Color.danger else Gx.Color.borderStrong,
            if (error) Gx.Stroke.focus else Gx.Stroke.input)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        try {
            val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val hinge = sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
            hasHinge = hinge != null
            if (hinge != null) sm.registerListener(object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    hingeAngle = e.values.firstOrNull(); detectDevice()
                }
                override fun onAccuracyChanged(sensor: Sensor?, acc: Int) {}
            }, hinge, SensorManager.SENSOR_DELAY_NORMAL)
        } catch (_: Exception) {}
        detectDevice()
        applyTheme()
        showConnect()
        intent?.data?.let { uri ->
            uri.getQueryParameter("device")?.let { deviceField.setText(it) }
            uri.getQueryParameter("relay")?.let { relayField.setText(it) }
        }
        // v1.6 updater: throttled background check shortly after
        // launch. Silent unless a newer version exists, and the
        // prompt never appears over a session (see showUpdatePrompt).
        handler.postDelayed({ backgroundUpdateCheck() }, 2_500)
    }

    override fun onResume() {
        super.onResume()
        // Back from Android Settings after allowing installs: resume
        // straight to the installer with the already-downloaded APK.
        val file = pendingInstallFile
        if (awaitingInstallPermission && file != null) {
            awaitingInstallPermission = false
            if (canInstallPackages()) {
                pendingInstallFile = null
                toast("Opening Android's installer — tap Install to finish updating.")
                launchInstaller(file)
            } else {
                toast("Install not allowed yet, so the update was not installed. " +
                    "Tap Check for updates in Help to try again.")
            }
        } else if (pendingUpdatePrompt != null) {
            maybeShowPendingUpdate()
        }
    }

    // ------------------------------------------------- theme, tips, settings
    /** Resolve Appearance (system/light/dark) into the GX palette and
     *  the system bars. Called before any screen is built, and again
     *  when the system night mode flips (manifest configChanges). */
    private fun applyTheme() {
        val mode = UiLogic.themeMode(
            getSharedPreferences("gx6", MODE_PRIVATE).getString("theme_mode", null))
        val systemNight = (resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = UiLogic.isDark(mode, systemNight)
        Gx.Color.apply(dark)
        window.statusBarColor = Gx.Color.bg
        window.navigationBarColor = if (inSession) Gx.Color.bgDeep else Gx.Color.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    /** True when the phone has any usable network (offline state). */
    private fun isOnline(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE)
            as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
    } catch (_: Exception) { true } // never block on a broken check

    /**
     * One-time dismissible tip card: "Got it" hides it forever,
     * "Show next time" hides it for this launch only. Returns null
     * when the tip should not show. 48dp buttons, spoken label.
     */
    private fun tipCard(tipId: String, title: String, bodyText: String): View? {
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        if (!UiLogic.tipVisible(
                prefs.getBoolean(UiLogic.tipPrefKey(tipId), false),
                tipId in tipsHiddenThisLaunch)) return null
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(Gx.Color.tipFill, Gx.Radius.xl, Gx.Color.brandGreen)
            setPadding(dp(Gx.Space.lg), dp(Gx.Space.lg), dp(Gx.Space.lg), dp(Gx.Space.md))
            layoutParams = lp(top = Gx.Space.lg)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_info, Gx.Color.brandGreenBright))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)) })
        head.addView(label(title, Gx.Type.body, Gx.Color.tipText, bold = true).apply {
            asHeading()
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(Gx.Space.sm) } })
        card.addView(head)
        card.addView(label(bodyText, Gx.Type.bodySmall, Gx.Color.tipText).apply {
            setLineSpacing(0f, 1.35f); layoutParams = lp(top = Gx.Space.sm) })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
            layoutParams = lp(top = Gx.Space.sm) }
        row.addView(gxButton("Show next time", BtnStyle.GHOST) {
            tipsHiddenThisLaunch.add(tipId); card.fadeOutGone()
        })
        row.addView(gxButton("Got it", BtnStyle.ACTIVE,
            desc = "Got it, do not show this tip again") {
            prefs.edit().putBoolean(UiLogic.tipPrefKey(tipId), true).apply()
            card.fadeOutGone()
        }.apply { layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(Gx.Size.touchTarget))
            .apply { leftMargin = dp(Gx.Space.sm) } })
        card.addView(row)
        return card
    }

    /** Settings: Appearance, tips reset, updates, about, licences. */
    private fun showSettings() {
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label("Appearance", Gx.Type.headline,
            Gx.Color.textPrimary, bold = true).apply { asHeading() })
        body.addView(label(
            "System follows your phone's light/dark setting. The remote " +
            "picture itself always stays on a dark background.",
            Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.35f); layoutParams = lp(top = Gx.Space.xs) })
        val current = UiLogic.themeMode(prefs.getString("theme_mode", null))
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; layoutParams = lp(top = Gx.Space.md) }
        listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light",
               ThemeMode.DARK to "Dark").forEachIndexed { i, (mode, text) ->
            seg.addView(gxButton(text,
                if (mode == current) BtnStyle.ACTIVE else BtnStyle.SECONDARY,
                desc = "Appearance: $text" +
                    if (mode == current) " (selected)" else "") {
                prefs.edit().putString("theme_mode",
                    UiLogic.themeModeKey(mode)).apply()
                applyTheme()
                if (!inSession) showConnect()
                toast("Appearance: $text")
            }.apply { layoutParams = LinearLayout.LayoutParams(0,
                dp(Gx.Size.touchTarget), 1f)
                .apply { if (i > 0) leftMargin = dp(Gx.Space.sm) } })
        }
        body.addView(seg)
        body.addView(label("Tips & help", Gx.Type.headline,
            Gx.Color.textPrimary, bold = true).apply {
            asHeading(); layoutParams = lp(top = Gx.Space.xl) })
        body.addView(helpRow(R.drawable.ic_info, "Show tips again",
            "Bring back the one-time tips on the connect and session screens") {
            prefs.edit()
                .remove(UiLogic.tipPrefKey("connect"))
                .remove(UiLogic.tipPrefKey("session")).apply()
            tipsHiddenThisLaunch.clear()
            if (!inSession) showConnect()
            toast("Tips will show again")
        })
        body.addView(helpRow(R.drawable.ic_bolt, "Check for updates",
            "You have Reach GX6 v${currentVersion()} — check GitHub Releases") {
            manualUpdateCheck() })
        body.addView(helpRow(R.drawable.ic_clock, "What's new",
            "Changelog for this and recent versions") { showWhatsNew() })
        body.addView(helpRow(R.drawable.ic_info, "About Reach GX6",
            "Version, credit and the free-forever promise") { showAbout() })
        body.addView(helpRow(R.drawable.ic_shield, "Open-source licences",
            "Kotlin standard library (Apache-2.0) and independence notice") {
            showLicences() })
        gxDialog("Settings", R.drawable.ic_sliders, dialogScroll(body),
            positive = "Close")
    }

    // ---------------------------------------------------------- connect UI
    private fun showConnect() {
        stopStats()
        inSession = false
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val prof = detectDevice()
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE

        val scroll = ScrollView(this).apply {
            background = canvasGradient()
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(Gx.Space.screen), dp(Gx.Space.xxl),
                dp(Gx.Space.screen), dp(Gx.Space.xxl))
        }
        // Cap the column on tablets / foldables; full width on phones.
        val widthDp = resources.displayMetrics.widthPixels /
            resources.displayMetrics.density
        val colWidth = if (widthDp > Gx.Size.contentMaxWidth + 40)
            dp(Gx.Size.contentMaxWidth) else LinearLayout.LayoutParams.MATCH_PARENT
        scroll.addView(root, FrameLayout.LayoutParams(colWidth,
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))

        val sections = mutableListOf<View>()

        // --- Hero: logo ring, brand title, promise, trust chips, help ---
        val hero = FrameLayout(this)
        val heroCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        }
        // Hero mark: the unique GX6 display+cursor icon.
        val ring = FrameLayout(this).apply {
            elevation = Gx.Elevation.raised
            layoutParams = LinearLayout.LayoutParams(
                dp(Gx.Size.logoHero + 12), dp(Gx.Size.logoHero + 12))
        }
        ring.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_512)
            contentDescription = "Reach GX6 logo"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, FrameLayout.LayoutParams(dp(Gx.Size.logoHero + 12),
            dp(Gx.Size.logoHero + 12), Gravity.CENTER))
        // Green "online" badge on the ring — the X half of the brand.
        ring.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Gx.Color.brandGreenBright)
                setStroke(dp(3), Gx.Color.bg)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dp(22), dp(22),
            Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dp(6); bottomMargin = dp(6) })
        heroCol.addView(ring)

        val title = label("", Gx.Type.display, Gx.Color.textPrimary, bold = true).apply {
            gravity = Gravity.CENTER
            layoutParams = lp(top = Gx.Space.lg)
            asHeading()
            text = SpannableString("Reach GX6").apply {
                setSpan(ForegroundColorSpan(Gx.Color.brandRedBright), 6, 7,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(Gx.Color.brandGreenBright), 7, 8,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            contentDescription = "Reach GX6"
        }
        heroCol.addView(title)
        heroCol.addView(chip("COMPLETELY FREE · UNLIMITED · OPEN SOURCE",
            R.drawable.ic_bolt, Gx.Color.brandGreenBright,
            Gx.Color.surface).apply {
            layoutParams = lp(top = Gx.Space.md).apply {
                width = LinearLayout.LayoutParams.WRAP_CONTENT
                gravity = Gravity.CENTER_HORIZONTAL }
        })
        heroCol.addView(label(
            "No account. No tiers. No session limits.\n" +
            "Your PC, from anywhere — end-to-end encrypted.",
            Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
            gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f)
            layoutParams = lp(top = Gx.Space.md) })
        hero.addView(heroCol, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT))
        hero.addView(iconButton(R.drawable.ic_help, "Help and about",
            Gx.Color.textSecondary, Color.TRANSPARENT) { showHelpMenu() }
            .apply { background = pill(Gx.Color.surface) },
            FrameLayout.LayoutParams(dp(Gx.Size.touchTarget),
                dp(Gx.Size.touchTarget), Gravity.TOP or Gravity.END))
        hero.addView(iconButton(R.drawable.ic_sliders, "Settings",
            Gx.Color.textSecondary, Color.TRANSPARENT) { showSettings() }
            .apply { background = pill(Gx.Color.surface) },
            FrameLayout.LayoutParams(dp(Gx.Size.touchTarget),
                dp(Gx.Size.touchTarget), Gravity.TOP or Gravity.END)
                .apply { rightMargin = dp(Gx.Size.touchTarget + Gx.Space.sm) })
        root.addView(hero); sections.add(hero)

        // --- Trust row ---
        val trust = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            layoutParams = lp(top = Gx.Space.xl)
        }
        listOf(R.drawable.ic_lock to "E2E encrypted",
               R.drawable.ic_shield to "No account",
               R.drawable.ic_check to "Free forever").forEachIndexed { i, (ic, t) ->
            trust.addView(chip(t, ic).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { if (i > 0) leftMargin = dp(Gx.Space.sm) }
            })
        }
        root.addView(trust); sections.add(trust)

        // --- Connect card ---
        val connectCard = card().apply { layoutParams = lp(top = Gx.Space.xl) }
        connectCard.addView(label("Connect to your PC", Gx.Type.headline,
            Gx.Color.textPrimary, bold = true).apply { asHeading() })
        connectCard.addView(label(
            "Enter the relay, device ID and pairing code shown on the PC host.",
            Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.25f); layoutParams = lp(top = Gx.Space.xs) })

        val (relayWrap, relay) = field("Relay address", "ws://<relay-host>:8765",
            R.drawable.ic_globe)
        relayField = relay.apply {
            setText(prefs.getString("relay", "ws://<relay-host>:8765"))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        relayWrap.layoutParams = lp(top = Gx.Space.lg)
        connectCard.addView(relayWrap)

        val (deviceWrap, device) = field("Device ID", "GX6-XXXX-XXXX",
            R.drawable.ic_monitor, mono = true)
        deviceField = device.apply {
            setText(prefs.getString("device", ""))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        deviceWrap.layoutParams = lp(top = Gx.Space.lg)
        connectCard.addView(deviceWrap)

        val (codeWrap, code) = field("6-digit pairing code", "123456",
            R.drawable.ic_key, InputType.TYPE_CLASS_NUMBER, mono = true,
            imeAction = EditorInfo.IME_ACTION_DONE)
        codeField = code.apply {
            textSize = 20f; letterSpacing = 0.35f
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) { connect(); true }
                else false
            }
        }
        codeWrap.layoutParams = lp(top = Gx.Space.lg)
        connectCard.addView(codeWrap)

        // Status banner (loading / info / error / success) — hidden when idle.
        bannerBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(Gx.Space.lg), dp(Gx.Space.md), dp(Gx.Space.lg), dp(Gx.Space.md))
            layoutParams = lp(top = Gx.Space.lg)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        bannerSpinner = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(Gx.Color.brandGreenBright)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        bannerIcon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        bannerText = label("", Gx.Type.bodySmall, Gx.Color.textPrimary).apply {
            setLineSpacing(0f, 1.25f)
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(Gx.Space.md) }
        }
        bannerDismiss = iconButton(R.drawable.ic_close, "Dismiss message",
            Gx.Color.textSecondary, Color.TRANSPARENT) { hideBanner() }
            .apply { background = surface(Color.TRANSPARENT, Gx.Radius.md,
                Color.TRANSPARENT, 0) }
        bannerBox!!.addView(bannerSpinner); bannerBox!!.addView(bannerIcon)
        bannerBox!!.addView(bannerText); bannerBox!!.addView(bannerDismiss)
        connectCard.addView(bannerBox)

        connectBtn = gxButton("Connect", BtnStyle.PRIMARY, R.drawable.ic_bolt,
            desc = "Connect to PC") { connect() }.apply {
            textSize = Gx.Type.buttonPrimary
            minHeight = dp(Gx.Size.primaryButtonHeight)
            minimumHeight = dp(Gx.Size.primaryButtonHeight)
            layoutParams = lp(h = dp(Gx.Size.primaryButtonHeight), top = Gx.Space.xl)
        }
        connectCard.addView(connectBtn)
        connectCard.addView(gxButton("Connect from outside home — how?",
            BtnStyle.GHOST, R.drawable.ic_globe) { showOutsideHelp() }.apply {
            layoutParams = lp(top = Gx.Space.sm)
        })
        root.addView(connectCard); sections.add(connectCard)
        tipCard("connect", "Tip: one-tap reconnect",
            "After your first connection, your PC is saved under Recent " +
            "devices below — next time just tap Use and enter the fresh " +
            "6-digit code from the PC. Appearance (light/dark) is in " +
            "Settings, top right.")?.let { root.addView(it); sections.add(it) }

        // --- This phone (device auto-detect) ---
        val deviceCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = surface(Gx.Color.surface, Gx.Radius.xl)
            setPadding(dp(Gx.Space.lg), dp(Gx.Space.md), dp(Gx.Space.lg), dp(Gx.Space.md))
            layoutParams = lp(top = Gx.Space.lg)
        }
        deviceCard.addView(ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_phone, Gx.Color.brandGreenBright))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        })
        val deviceTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(Gx.Space.md) }
        }
        deviceTexts.addView(label(prof.summary, Gx.Type.caption,
            Gx.Color.textPrimary, bold = true).apply { setLineSpacing(0f, 1.3f) })
        deviceTexts.addView(label(
            "Layout, keyboard size and quality auto-adjusted for this phone.",
            Gx.Type.caption, Gx.Color.textMuted).apply {
            layoutParams = lp(top = Gx.Space.xxs) })
        deviceCard.addView(deviceTexts)
        root.addView(deviceCard); sections.add(deviceCard)

        // --- Recent devices ---
        val recentHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = lp(top = Gx.Space.sectionGap)
        }
        recentHead.addView(ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_clock, Gx.Color.textMuted,
                Gx.Size.iconSmall))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
        })
        recentHead.addView(label("Recent devices", Gx.Type.headline,
            Gx.Color.textPrimary, bold = true).apply {
            asHeading()
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(Gx.Space.sm) }
        })
        root.addView(recentHead); sections.add(recentHead)
        recentBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(recentBox); sections.add(recentBox)
        refreshRecents()

        // --- Footer ---
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = lp(top = Gx.Space.xxxl)
        }
        footer.addView(label("Created by GeniusX6 (Adhip Pandey)",
            Gx.Type.caption, Gx.Color.textSecondary, bold = true)
            .apply { gravity = Gravity.CENTER })
        footer.addView(label("Reach GX6 v${currentVersion()} · youtube.com/@geniusx6 · MIT licence",
            Gx.Type.caption, Gx.Color.textMuted).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = Gx.Space.xs) })
        root.addView(footer); sections.add(footer)

        setContentView(scroll)
        if (!landscape) sections.forEachIndexed { i, v ->
            v.fadeSlideIn(i * Gx.Motion.stagger) }
        pendingBanner?.let { (msg, kind) -> showBanner(msg, kind) }
        pendingBanner = null
        if (!connecting && bannerBox?.visibility != View.VISIBLE && !isOnline())
            showBanner("You're offline. Connect to Wi-Fi or mobile data, " +
                "then tap Connect — your saved PCs stay right here.",
                BannerKind.ERROR)
        // An update found during a session prompts only now, back on
        // the connect screen — never over the remote desktop.
        maybeShowPendingUpdate()
        if (connecting) setConnectingUi(true)
    }

    /** Show/update the connect-screen status banner. */
    private fun showBanner(msg: String, kind: BannerKind) {
        val box = bannerBox ?: run { pendingBanner = msg to kind; return }
        val (fill, stroke, fg, iconRes) = when (kind) {
            BannerKind.LOADING -> listOf(Gx.Color.surfaceElevated, Gx.Color.border,
                Gx.Color.textPrimary, 0)
            BannerKind.INFO -> listOf(Gx.Color.surfaceElevated, Gx.Color.border,
                Gx.Color.textPrimary, R.drawable.ic_info)
            BannerKind.ERROR -> listOf(Gx.Color.errorFill, Gx.Color.brandRed,
                Gx.Color.errorText, R.drawable.ic_alert)
            BannerKind.SUCCESS -> listOf(Gx.Color.successFill, Gx.Color.brandGreen,
                Gx.Color.successText, R.drawable.ic_check)
        }
        box.background = surface(fill as Int, Gx.Radius.md, stroke as Int)
        bannerText?.apply { text = msg; setTextColor(fg as Int) }
        bannerSpinner?.visibility =
            if (kind == BannerKind.LOADING) View.VISIBLE else View.GONE
        bannerIcon?.apply {
            visibility = if (kind == BannerKind.LOADING) View.GONE else View.VISIBLE
            if (kind != BannerKind.LOADING)
                setImageDrawable(icon(iconRes as Int,
                    if (kind == BannerKind.ERROR) Gx.Color.danger
                    else Gx.Color.brandGreenBright))
        }
        bannerDismiss?.visibility =
            if (kind == BannerKind.LOADING) View.GONE else View.VISIBLE
        if (box.visibility != View.VISIBLE) { box.visibility = View.VISIBLE
            box.fadeSlideIn() }
    }

    private fun hideBanner() { bannerBox?.visibility = View.GONE }

    private fun setConnectingUi(on: Boolean) {
        listOf(relayField, deviceField, codeField).forEach {
            it.isEnabled = !on; it.alpha = if (on) 0.65f else 1f }
        connectBtn?.apply {
            isEnabled = !on
            alpha = if (on) 0.65f else 1f
            text = if (on) "Connecting…" else "Connect"
            contentDescription = if (on) "Connecting" else "Connect to PC"
        }
    }

    private fun refreshRecents() {
        recentBox.removeAllViews()
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("recents", "[]")) }
            catch (_: Exception) { JSONArray() }
        if (arr.length() == 0) {
            // Empty state: dashed card, icon, plain-English next step.
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT); cornerRadius = dp(Gx.Radius.xl).toFloat()
                    setStroke(dp(Gx.Stroke.hairline), Gx.Color.borderStrong,
                        dp(6).toFloat(), dp(4).toFloat())
                }
                setPadding(dp(Gx.Space.xl), dp(Gx.Space.xxl),
                    dp(Gx.Space.xl), dp(Gx.Space.xxl))
                layoutParams = lp(top = Gx.Space.md)
            }
            empty.addView(ImageView(this).apply {
                setImageDrawable(icon(R.drawable.ic_monitor, Gx.Color.textMuted, 32))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            })
            empty.addView(label("No PCs yet", Gx.Type.body,
                Gx.Color.textPrimary, bold = true).apply {
                gravity = Gravity.CENTER; layoutParams = lp(top = Gx.Space.md) })
            empty.addView(label(
                "Connect once and your PC will appear here for one-tap reconnect.",
                Gx.Type.bodySmall, Gx.Color.textMuted).apply {
                gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f)
                layoutParams = lp(top = Gx.Space.xs) })
            recentBox.addView(empty)
            return
        }
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val dev = item.optString("device"); val relay = item.optString("relay")
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = surface(Gx.Color.surface, Gx.Radius.lg)
                setPadding(dp(Gx.Space.lg), dp(Gx.Space.sm),
                    dp(Gx.Space.sm), dp(Gx.Space.sm))
                layoutParams = lp(top = Gx.Space.sm)
                isClickable = true; isFocusable = true
                contentDescription = "Use recent device $dev"
                pressFeedback()
                setOnClickListener { useRecent(relay, dev) }
            }
            row.addView(FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Gx.Color.surfaceElevated)
                    setStroke(dp(Gx.Stroke.hairline), Gx.Color.border)
                }
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
                addView(ImageView(this@MainActivity).apply {
                    setImageDrawable(icon(R.drawable.ic_monitor,
                        Gx.Color.brandGreenBright))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            })
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = dp(Gx.Space.md) }
            }
            texts.addView(label(dev, Gx.Type.body, Gx.Color.textPrimary, bold = true)
                .apply { typeface = Typeface.MONOSPACE; maxLines = 1 })
            texts.addView(label(relay, Gx.Type.caption, Gx.Color.textMuted)
                .apply { maxLines = 1; layoutParams = lp(top = Gx.Space.xxs) })
            row.addView(texts)
            row.addView(gxButton("Use", BtnStyle.ACTIVE) { useRecent(relay, dev) }
                .apply { layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(Gx.Size.touchTarget)) })
            row.addView(iconButton(R.drawable.ic_close, "Remove $dev from recents",
                Gx.Color.textMuted, Color.TRANSPARENT) { removeRecent(dev) }
                .apply { background = surface(Color.TRANSPARENT, Gx.Radius.md,
                    Color.TRANSPARENT, 0) })
            recentBox.addView(row)
        }
    }

    private fun useRecent(relay: String, device: String) {
        relayField.setText(relay); deviceField.setText(device)
        markFieldError(relayField, false); markFieldError(deviceField, false)
        hideBanner(); codeField.requestFocus()
    }

    private fun removeRecent(device: String) {
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString("recents", "[]")) }
            catch (_: Exception) { JSONArray() }
        val out = JSONArray()
        for (i in 0 until old.length()) {
            val it = old.getJSONObject(i)
            if (it.optString("device") != device) out.put(it)
        }
        prefs.edit().putString("recents", out.toString()).apply()
        refreshRecents()
    }

    private fun saveRecent(relay: String, device: String) {
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString("recents", "[]")) }
            catch (_: Exception) { JSONArray() }
        val out = JSONArray()
        out.put(JSONObject().put("relay", relay).put("device", device)
            .put("at", System.currentTimeMillis()))
        for (i in 0 until old.length()) {
            val it = old.getJSONObject(i)
            if (it.optString("device") != device && out.length() < 6) out.put(it)
        }
        prefs.edit().putString("relay", relay).putString("device", device)
            .putString("recents", out.toString()).apply()
    }

    private fun connect() {
        if (!isOnline()) {
            showBanner("You're offline. Connect to Wi-Fi or mobile data, " +
                "then tap Connect again.", BannerKind.ERROR)
            return
        }
        val relay = relayField.text.toString().trim()
        val device = deviceField.text.toString().trim().uppercase()
        val code = codeField.text.toString().trim()
        val relayBad = relay.isEmpty()
        val deviceBad = device.isEmpty()
        val codeBad = code.length != 6 || !code.all { it.isDigit() }
        markFieldError(relayField, relayBad)
        markFieldError(deviceField, deviceBad)
        markFieldError(codeField, codeBad)
        if (relayBad || deviceBad || codeBad) {
            showBanner(when {
                relayBad -> "Enter the relay address shown on the PC host."
                deviceBad -> "Enter the device ID shown on the PC host."
                else -> "Enter the 6-digit pairing code from the PC host."
            }, BannerKind.ERROR)
            when { relayBad -> relayField.requestFocus()
                   deviceBad -> deviceField.requestFocus()
                   else -> codeField.requestFocus() }
            return
        }
        saveRecent(relay, device)
        connectedDevice = device
        connecting = true
        setConnectingUi(true)
        showBanner("Connecting to $device…", BannerKind.LOADING)
        session?.close()
        session = GxSession(relay, device, code, listener = this).also { it.start() }
    }

    // ---------------------------------------------------------- session UI
    private fun showSession() {
        inSession = true
        val prof = detectDevice()
        displayFpsCap = prof.displayFpsCap
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        // Column layout: glass top bar / VIDEO (weight 1) / panel / glass
        // bottom bar. The video RESIZES above the keyboard panel + soft
        // keyboard (adjustResize) instead of being covered by them.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Gx.Color.bgDeep) }

        // --- Glass top bar: back, device + E2E, live stats chips ---
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = glassBar(hairlineAtBottom = true)
            elevation = Gx.Elevation.hud
            setPadding(dp(Gx.Space.sm), dp(Gx.Space.xs), dp(Gx.Space.md), dp(Gx.Space.xs))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(if (landscape) Gx.Size.hudBarHeightLandscape
                   else Gx.Size.hudBarHeight))
        }
        top.addView(iconButton(R.drawable.ic_back, "Disconnect and go back",
            Gx.Color.textPrimary, Color.TRANSPARENT) { disconnect() }
            .apply { background = surface(Color.TRANSPARENT, Gx.Radius.md,
                Color.TRANSPARENT, 0) })
        // Green status dot = connected + encrypted.
        top.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Gx.Color.brandGreenBright) }
            contentDescription = "Connected, end-to-end encrypted"
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
                .apply { leftMargin = dp(Gx.Space.xs); rightMargin = dp(Gx.Space.sm) }
        })
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        titleCol.addView(label(connectedDevice, Gx.Type.bodySmall,
            Gx.Color.textPrimary, bold = true).apply {
            typeface = Typeface.MONOSPACE; maxLines = 1 })
        if (!landscape) titleCol.addView(label("E2E encrypted", Gx.Type.caption,
            Gx.Color.brandGreenBright, bold = true)
            .apply { layoutParams = lp(top = Gx.Space.xxs) })
        top.addView(titleCol)

        val statsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(Gx.Space.md) }
        }
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fpsChip = chip("— fps", R.drawable.ic_activity, Gx.Color.brandGreenBright)
        kbpsChip = chip("— kbps", R.drawable.ic_bolt)
        ageChip = chip("frame —", R.drawable.ic_clock)
        listOf(fpsChip, kbpsChip, ageChip).forEachIndexed { i, c ->
            c?.let { statsRow.addView(it.apply {
                contentDescription = "Session statistic"
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { if (i > 0) leftMargin = dp(Gx.Space.sm) } }) }
        }
        statsScroll.addView(statsRow)
        top.addView(statsScroll)
        root.addView(top)

        // --- Video + waiting overlay + floating keyboard button ---
        val oldBitmap = remoteView?.currentBitmap()
        val view = RemoteView(this).also { remoteView = it }
        if (oldBitmap != null) view.restoreBitmap(oldBitmap)
        view.onInput = { event -> session?.sendInput(event) }
        view.smooth = prof.smoothScaling
        view.videoScale = prof.videoScale
        view.contentDescription = "Remote PC screen. Touch to control the PC."
        val videoBox = FrameLayout(this).apply {
            setBackgroundColor(Gx.Color.bgDeep) }
        videoBox.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))

        waitingOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = surface(Gx.Color.glassPanel, Gx.Radius.xl)
            setPadding(dp(Gx.Space.xxl), dp(Gx.Space.xxl),
                dp(Gx.Space.xxl), dp(Gx.Space.xxl))
            elevation = Gx.Elevation.raised
            visibility = if (oldBitmap != null) View.GONE else View.VISIBLE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }.also { overlay ->
            overlay.addView(ProgressBar(this).apply {
                indeterminateTintList =
                    ColorStateList.valueOf(Gx.Color.brandGreenBright)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                contentDescription = "Loading"
            })
            overlay.addView(label("Waiting for screen…", Gx.Type.headline,
                Gx.Color.textPrimary, bold = true).apply {
                gravity = Gravity.CENTER; layoutParams = lp(top = Gx.Space.lg) })
            overlay.addView(label(
                "Connected to $connectedDevice. The PC picture will appear here.",
                Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
                gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f)
                layoutParams = lp(top = Gx.Space.sm) })
        }
        videoBox.addView(waitingOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = dp(Gx.Space.xxl); rightMargin = dp(Gx.Space.xxl) })

        floatKeyboardBtn = ImageButton(this).apply {
            setImageDrawable(icon(R.drawable.ic_keyboard, Gx.Color.textOnBrand, 26))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Gx.Color.brandRed, Gx.Color.brandRedDark)).apply {
                shape = GradientDrawable.OVAL }
            elevation = Gx.Elevation.fab
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Open phone keyboard to type on PC"
            pressFeedback()
            setOnClickListener { toggleKeyboard() }
            layoutParams = FrameLayout.LayoutParams(dp(Gx.Size.fab), dp(Gx.Size.fab),
                Gravity.BOTTOM or Gravity.END).apply {
                rightMargin = dp(Gx.Space.lg); bottomMargin = dp(Gx.Space.lg) }
        }
        videoBox.addView(floatKeyboardBtn)
        root.addView(videoBox, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Invisible 1dp capture field: exists only to summon the native
        // IME. No box to look at, nothing to press Send on.
        liveKeyboard = LiveKeyboardView(this).apply {
            onOps = { ops -> handleTextOps(ops) }
            onSpecialKey = { code -> sendKey(code); clearModifiersAfterUse() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }
        root.addView(liveKeyboard)

        tipCard("session", "Tip: touch modes",
            "Direct taps where you touch. Trackpad moves the cursor like " +
            "a laptop pad, Scroll swipes the page — switch any time with " +
            "the first button below. The red keyboard button types live " +
            "from your phone keyboard.")?.let { tip ->
            tip.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(Gx.Space.md); rightMargin = dp(Gx.Space.md)
                topMargin = dp(Gx.Space.sm); bottomMargin = dp(Gx.Space.sm) }
            root.addView(tip)
        }

        // --- Slide-up panel (keys / mouse / clipboard / quality) ---
        panelBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassBar(hairlineAtBottom = false)
            elevation = Gx.Elevation.hud
            setPadding(dp(Gx.Space.md), dp(Gx.Space.md),
                dp(Gx.Space.md), dp(Gx.Space.md))
            visibility = View.GONE
        }
        root.addView(panelBox)

        // --- Glass bottom tab bar: 48dp+ targets, icon + label ---
        val barScroll = HorizontalScrollView(this).apply {
            background = glassBar(hairlineAtBottom = false)
            elevation = Gx.Elevation.hud
            isHorizontalScrollBarEnabled = false }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Gx.Space.sm), dp(Gx.Space.xs), dp(Gx.Space.sm), dp(Gx.Space.xs)) }
        val iconOnly = prof.bottomBarIconOnly
        fun tabBtn(text: String, iconRes: Int, desc: String,
                   danger: Boolean = false, fn: () -> Unit): Button =
            Button(this).apply {
                this.text = if (iconOnly) "" else text
                isAllCaps = false
                textSize = Gx.Type.caption
                typeface = Typeface.DEFAULT_BOLD
                stateListAnimator = null
                background = surface(Color.TRANSPARENT, Gx.Radius.md,
                    Color.TRANSPARENT, 0)
                setTextColor(if (danger) Gx.Color.danger
                             else Gx.Color.textSecondary)
                setTopIcon(iconRes,
                    if (danger) Gx.Color.danger else Gx.Color.textSecondary)
                contentDescription = desc
                minWidth = dp(if (iconOnly) Gx.Size.touchTarget else 64)
                minimumWidth = minWidth
                minHeight = dp(Gx.Size.touchTarget)
                minimumHeight = dp(Gx.Size.touchTarget)
                setPadding(dp(Gx.Space.sm), dp(Gx.Space.xs),
                    dp(Gx.Space.sm), dp(Gx.Space.xs))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(if (landscape) Gx.Size.touchTarget else 56))
                    .apply { rightMargin = dp(Gx.Space.xxs) }
                pressFeedback()
                setOnClickListener { fn() }
            }
        modeBtn = tabBtn(modeLabel(), R.drawable.ic_cursor,
            "Touch mode: ${modeLabel()}. Tap to change.") { cycleMode() }
        bar.addView(modeBtn)
        keyboardBtn = tabBtn("Keys", R.drawable.ic_keyboard,
            "Phone keyboard, typing live to PC") { toggleKeyboard() }
        bar.addView(keyboardBtn)
        bar.addView(tabBtn("Mouse", R.drawable.ic_mouse, "Mouse buttons panel")
            { showMousePanel() })
        bar.addView(tabBtn("Rotate", R.drawable.ic_rotate, "Rotate screen")
            { toggleRotate() })
        bar.addView(tabBtn("Clip", R.drawable.ic_clipboard, "Clipboard panel")
            { showClipboardPanel() })
        bar.addView(tabBtn("File", R.drawable.ic_folder, "Send a file to PC")
            { pickFile() })
        bar.addView(tabBtn("Quality", R.drawable.ic_sliders,
            "Display quality settings") { showQualityPanel() })
        privacyBtn = tabBtn("Privacy", R.drawable.ic_eye_off,
            "Blank the PC screen (privacy)") {
            privacyOn = !privacyOn; session?.setPrivacy(privacyOn)
            refreshPrivacyButton()
            toast(if (privacyOn) "Host screen blanked" else "Host screen visible") }
        bar.addView(privacyBtn)
        bar.addView(tabBtn("Kill", R.drawable.ic_power, "Kill session on PC",
            danger = true) { confirmKill() })
        bar.addView(tabBtn("Exit", R.drawable.ic_close, "Disconnect") { disconnect() })
        barScroll.addView(bar)
        root.addView(barScroll)

        setContentView(root)
        root.alpha = 0f
        root.animate().alpha(1f).setDuration(Gx.Motion.normal).start()
        refreshKeyboardButtons(); refreshPrivacyButton(); refreshModeButton()
        startStats()
        if (keyboardOpen) root.post { openKeyboard() }
    }

    private fun modeLabel(): String = when (remoteView?.mode ?: TouchMode.DIRECT) {
        TouchMode.DIRECT -> "Direct"
        TouchMode.TRACKPAD -> "Trackpad"
        TouchMode.SCROLL -> "Scroll"
    }

    private fun refreshModeButton() {
        val iconOnly = profile?.bottomBarIconOnly == true
        modeBtn?.apply {
            text = if (iconOnly) "" else modeLabel()
            contentDescription = "Touch mode: ${modeLabel()}. Tap to change."
        }
    }

    private fun refreshPrivacyButton() {
        val iconOnly = profile?.bottomBarIconOnly == true
        privacyBtn?.apply {
            text = if (iconOnly) "" else "Privacy"
            background = if (privacyOn) surface(Gx.Color.warningFill, Gx.Radius.md,
                Gx.Color.warning)
                else surface(Color.TRANSPARENT, Gx.Radius.md, Color.TRANSPARENT, 0)
            val fg = if (privacyOn) Gx.Color.warning else Gx.Color.textSecondary
            setTextColor(fg); setTopIcon(R.drawable.ic_eye_off, fg)
            contentDescription = if (privacyOn)
                "Privacy on: PC screen blanked. Tap to show it."
                else "Blank the PC screen (privacy)"
        }
    }

    private fun toggleRotate() {
        val land = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (land)
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        toast(if (land) "Portrait" else "Landscape — bigger PC display")
    }

    private fun cycleMode() {
        val view = remoteView ?: return
        view.mode = when (view.mode) {
            TouchMode.DIRECT -> TouchMode.TRACKPAD
            TouchMode.TRACKPAD -> TouchMode.SCROLL
            TouchMode.SCROLL -> TouchMode.DIRECT
        }
        refreshModeButton()
        toast(when (view.mode) {
            TouchMode.DIRECT -> "Direct touch: tap = click, drag = drag, long-press = right-click"
            TouchMode.TRACKPAD -> "Trackpad: move cursor, tap = click, long-press = right-click"
            TouchMode.SCROLL -> "Scroll: swipe to scroll, pinch to zoom" })
    }

    // ------------------------------------------------------------- panels
    private fun showPanel(kind: String, animate: Boolean = true,
                          build: (LinearLayout) -> Unit) {
        val panel = panelBox ?: return
        if (panel.visibility == View.VISIBLE && panelKind == kind && animate) {
            panel.visibility = View.GONE; panelKind = null; hideSoftKeyboard()
            if (kind == "keys") { keyboardOpen = false; refreshKeyboardButtons() }
            return
        }
        val wasVisible = panel.visibility == View.VISIBLE
        panel.removeAllViews(); panelKind = kind; build(panel)
        panel.visibility = View.VISIBLE
        if (animate && !wasVisible) panel.slideUpIn()
    }

    private fun panelTitle(panel: LinearLayout, title: String, sub: String? = null) {
        panel.addView(label(title, Gx.Type.headline, Gx.Color.textPrimary,
            bold = true).apply { asHeading() })
        if (sub != null) panel.addView(label(sub, Gx.Type.bodySmall,
            Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.3f); layoutParams = lp(top = Gx.Space.xs) })
    }

    private fun hideSoftKeyboard() {
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(window.decorView.windowToken, 0)
        } catch (_: Exception) {}
    }

    private fun keyRow(parent: LinearLayout, keys: List<Pair<String, String>>) {
        val prof = profile ?: detectDevice()
        val landscape = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        // Device profile sizes the keys; accessibility floor keeps them
        // tappable (48dp wide minimum, 40–44dp tall in the slim bar).
        val keyHeight = maxOf(prof.specialKeyHeightDp, if (landscape) 40 else 44)
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val spoken = mapOf("⌫" to "Backspace", "←" to "Left arrow",
            "↑" to "Up arrow", "↓" to "Down arrow", "→" to "Right arrow",
            "Win" to "Windows key", "Ctrl" to "Control (sticky)",
            "Alt" to "Alt (sticky)", "Shift" to "Shift (sticky)")
        for ((labelText, code) in keys) {
            val isMod = code in listOf("ControlLeft", "AltLeft", "MetaLeft", "ShiftLeft")
            val active = isMod && code in modifiers
            row.addView(gxButton(labelText,
                if (active) BtnStyle.ACTIVE else BtnStyle.SECONDARY,
                desc = spoken[labelText] ?: labelText) {}.apply {
                textSize = prof.specialKeyTextSp + 1f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(keyHeight))
                    .apply { rightMargin = dp(Gx.Space.sm); topMargin = dp(Gx.Space.sm) }
                minWidth = dp(Gx.Size.touchTarget)
                minimumWidth = dp(Gx.Size.touchTarget)
                setPadding(dp(Gx.Space.md), 0, dp(Gx.Space.md), 0)
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    if (isMod) {
                        if (code in modifiers) modifiers.remove(code)
                        else modifiers.add(code)
                        showKeysPanelForce()
                    } else sendKey(code)
                }
            })
        }
        scroll.addView(row); parent.addView(scroll)
    }

    private fun sendKey(code: String) {
        val mods = modifiers.toList()
        for (m in mods) session?.sendInput(JSONObject().put("kind", "key")
            .put("code", m).put("down", true))
        session?.sendInput(JSONObject().put("kind", "key").put("code", code).put("down", true))
        session?.sendInput(JSONObject().put("kind", "key").put("code", code).put("down", false))
        for (m in mods.reversed()) session?.sendInput(JSONObject().put("kind", "key")
            .put("code", m).put("down", false))
    }

    /** Keys button: open/close the phone's native keyboard, typing live. */
    private fun toggleKeyboard() {
        if (keyboardOpen) closeKeyboard() else openKeyboard()
    }

    private fun openKeyboard() {
        keyboardOpen = true
        showKeysPanelForce()
        refreshKeyboardButtons()
        val kb = liveKeyboard ?: return
        kb.requestFocus()
        kb.post {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(kb, InputMethodManager.SHOW_IMPLICIT)
        }
        kb.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun closeKeyboard() {
        keyboardOpen = false
        liveKeyboard?.resetDiffer()
        panelBox?.visibility = View.GONE; panelKind = null
        hideSoftKeyboard()
        refreshKeyboardButtons()
    }

    private fun refreshKeyboardButtons() {
        val iconOnly = profile?.bottomBarIconOnly == true
        keyboardBtn?.apply {
            text = if (iconOnly) "" else "Keys"
            background = if (keyboardOpen) surface(Gx.Color.brandGreenDark,
                Gx.Radius.md, Gx.Color.brandGreen)
                else surface(Color.TRANSPARENT, Gx.Radius.md, Color.TRANSPARENT, 0)
            val fg = if (keyboardOpen) Gx.Color.textOnBrand
                     else Gx.Color.textSecondary
            setTextColor(fg); setTopIcon(R.drawable.ic_keyboard, fg)
            contentDescription = if (keyboardOpen)
                "Keyboard open, typing to PC. Tap to close."
                else "Phone keyboard, typing live to PC"
        }
        floatKeyboardBtn?.apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (keyboardOpen)
                    intArrayOf(Gx.Color.brandGreen, Gx.Color.brandGreenDark)
                else intArrayOf(Gx.Color.brandRed, Gx.Color.brandRedDark)).apply {
                shape = GradientDrawable.OVAL }
            contentDescription = if (keyboardOpen)
                "Close phone keyboard" else "Open phone keyboard to type on PC"
        }
    }

    /** Live ops from the native phone keyboard -> PC, immediately. */
    private fun handleTextOps(ops: List<TextOp>) {
        for (op in ops) {
            when (op) {
                is TextOp.Insert -> {
                    val shortcut = if (modifiers.isNotEmpty())
                        AndroidKeyMap.shortcutCodeFor(op.text) else null
                    if (shortcut != null) {
                        sendKey(shortcut); clearModifiersAfterUse()
                    } else session?.sendText(op.text)
                }
                is TextOp.Backspace -> repeat(op.count) { sendKey("Backspace") }
                is TextOp.DeleteForward -> repeat(op.count) { sendKey("Delete") }
                is TextOp.Key -> { sendKey(op.code); clearModifiersAfterUse() }
            }
        }
    }

    private fun clearModifiersAfterUse() {
        if (modifiers.isNotEmpty()) {
            modifiers.clear()
            if (keyboardOpen) showKeysPanelForce()
        }
    }

    /**
     * Slim special-keys bar that sits directly above the native IME.
     * No text box, no Send: the phone keyboard below it types live.
     */
    private fun showKeysPanel(animate: Boolean = true): Unit =
        showPanel("keys", animate) { panel ->
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        statusRow.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Gx.Color.brandGreenBright) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9))
                .apply { rightMargin = dp(Gx.Space.sm) }
        })
        statusRow.addView(label("Typing to PC — phone keyboard is live",
            Gx.Type.label, Gx.Color.brandGreenBright, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
        statusRow.addView(gxButton("Hide", BtnStyle.GHOST,
            R.drawable.ic_chevron_down, desc = "Hide keyboard") {
            closeKeyboard() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(Gx.Size.touchTarget)) })
        panel.addView(statusRow)
        keyRow(panel, listOf("Ctrl" to "ControlLeft", "Alt" to "AltLeft",
            "Win" to "MetaLeft", "Shift" to "ShiftLeft", "Esc" to "Escape",
            "Tab" to "Tab", "⌫" to "Backspace", "Enter" to "Enter",
            "←" to "ArrowLeft", "↑" to "ArrowUp",
            "↓" to "ArrowDown", "→" to "ArrowRight", "Del" to "Delete",
            "Home" to "Home", "End" to "End", "PgUp" to "PageUp",
            "PgDn" to "PageDown", "F1" to "F1", "F5" to "F5",
            "F11" to "F11", "F12" to "F12"))
    }
    private fun showKeysPanelForce() {
        val alreadyKeys = panelKind == "keys" &&
            panelBox?.visibility == View.VISIBLE
        if (!alreadyKeys) { panelBox?.visibility = View.GONE; panelKind = null }
        showKeysPanel(animate = !alreadyKeys)
    }

    private fun showMousePanel(): Unit = showPanel("mouse") { panel ->
        panelTitle(panel, "Mouse",
            "Pinch to zoom · two-finger swipe to scroll · long-press = right-click")
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; layoutParams = lp(top = Gx.Space.md) }
        for ((labelText, btn) in listOf("Left click" to "left", "Middle" to "middle",
                "Right click" to "right")) {
            row.addView(gxButton(labelText) { remoteView?.click(btn) }.apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    dp(Gx.Size.buttonHeight), 1f).apply { rightMargin = dp(Gx.Space.sm) }
            })
        }
        panel.addView(row)
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; layoutParams = lp(top = Gx.Space.sm) }
        row2.addView(gxButton("Scroll up", BtnStyle.SECONDARY,
            R.drawable.ic_arrow_up) { remoteView?.wheel(-3) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(Gx.Size.buttonHeight), 1f)
                .apply { rightMargin = dp(Gx.Space.sm) } })
        row2.addView(gxButton("Scroll down", BtnStyle.SECONDARY,
            R.drawable.ic_arrow_down) { remoteView?.wheel(3) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(Gx.Size.buttonHeight), 1f)
                .apply { rightMargin = dp(Gx.Space.sm) } })
        row2.addView(gxButton("Reset zoom", BtnStyle.SECONDARY,
            R.drawable.ic_zoom_reset) { remoteView?.resetZoom() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(Gx.Size.buttonHeight), 1f) })
        panel.addView(row2)
    }

    private fun showClipboardPanel(): Unit = showPanel("clip") { panel ->
        panelTitle(panel, "Clipboard", "Send text to the PC clipboard.")
        val clipField = EditText(this).apply {
            hint = "Clipboard text…"
            setHintTextColor(Gx.Color.textMuted)
            setTextColor(Gx.Color.textPrimary)
            textSize = Gx.Type.body
            background = surface(Gx.Color.surfaceElevated, Gx.Radius.md,
                Gx.Color.borderStrong)
            setPadding(dp(Gx.Space.lg), dp(Gx.Space.md),
                dp(Gx.Space.lg), dp(Gx.Space.md))
            setSingleLine(false); minLines = 2; gravity = Gravity.TOP
            contentDescription = "Clipboard text to send to PC"
            layoutParams = lp(top = Gx.Space.md)
        }
        panel.addView(clipField)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; layoutParams = lp(top = Gx.Space.md) }
        row.addView(gxButton("Send to PC", BtnStyle.PRIMARY, R.drawable.ic_send) {
            if (clipField.text.isEmpty()) toast("Nothing to send — type or paste first")
            else { session?.sendClipboard(clipField.text.toString())
                toast("Clipboard sent to PC") }
        }.apply { layoutParams = LinearLayout.LayoutParams(0,
            dp(Gx.Size.buttonHeight), 1f).apply { rightMargin = dp(Gx.Space.sm) } })
        row.addView(gxButton("Paste from phone", BtnStyle.SECONDARY,
            R.drawable.ic_copy) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val pasted = cm.primaryClip?.getItemAt(0)
                ?.coerceToText(this@MainActivity)?.toString() ?: ""
            if (pasted.isEmpty()) toast("Phone clipboard is empty")
            else clipField.setText(pasted)
        }.apply { layoutParams = LinearLayout.LayoutParams(0,
            dp(Gx.Size.buttonHeight), 1f) })
        panel.addView(row)
    }

    private fun showQualityPanel(): Unit = showPanel("quality") { buildQuality(it) }

    private fun buildQuality(panel: LinearLayout) {
        val prof = detectDevice()
        panelTitle(panel, "Display quality",
            "Auto for this phone: ${prof.displayFpsCap} fps cap · " +
            "${prof.deviceClass.name.lowercase().replace('_', ' ')} layout. " +
            "Host fps/resolution are set on the PC.")
        panel.addView(chip(prof.summary, R.drawable.ic_phone,
            Gx.Color.brandGreenBright).apply {
            layoutParams = lp(top = Gx.Space.md).apply {
                width = LinearLayout.LayoutParams.WRAP_CONTENT } })
        panel.addView(label("Frame rate cap", Gx.Type.label,
            Gx.Color.textSecondary, bold = true).apply {
            layoutParams = lp(top = Gx.Space.lg) })
        // Segmented control: one pill track, selected segment filled.
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = pill(Gx.Color.surfaceElevated)
            setPadding(dp(Gx.Space.xs), dp(Gx.Space.xs), dp(Gx.Space.xs), dp(Gx.Space.xs))
            layoutParams = lp(top = Gx.Space.sm)
        }
        for ((labelText, fps) in listOf("Smooth 30" to 30, "Balanced 15" to 15,
                "Data saver 8" to 8)) {
            val selected = displayFpsCap == fps
            seg.addView(Button(this).apply {
                text = labelText; isAllCaps = false
                textSize = Gx.Type.label; typeface = Typeface.DEFAULT_BOLD
                stateListAnimator = null
                background = if (selected) pill(Gx.Color.brandGreenDark,
                    Gx.Color.brandGreen)
                    else surface(Color.TRANSPARENT, Gx.Radius.pill,
                        Color.TRANSPARENT, 0)
                setTextColor(if (selected) Gx.Color.textOnBrand
                             else Gx.Color.textSecondary)
                if (selected) setLeadingIcon(R.drawable.ic_check,
                    Gx.Color.textOnBrand, Gx.Size.iconSmall)
                contentDescription = "$labelText frames per second" +
                    if (selected) ", selected" else ""
                minHeight = dp(Gx.Size.touchTarget)
                minimumHeight = dp(Gx.Size.touchTarget)
                layoutParams = LinearLayout.LayoutParams(0,
                    dp(Gx.Size.touchTarget), 1f)
                pressFeedback()
                setOnClickListener {
                    displayFpsCap = fps
                    // Rebuild in place so the selected segment updates.
                    panel.removeAllViews(); buildQuality(panel)
                    toast("Display cap $fps fps")
                }
            })
        }
        panel.addView(seg)
        val smoothRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = lp(top = Gx.Space.lg)
            setPadding(0, dp(Gx.Space.xs), 0, dp(Gx.Space.xs))
        }
        val smoothTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        smoothTexts.addView(label("Image smoothing", Gx.Type.body,
            Gx.Color.textPrimary, bold = true))
        smoothTexts.addView(label("Softer picture when scaled. Off = sharper pixels.",
            Gx.Type.caption, Gx.Color.textMuted).apply {
            layoutParams = lp(top = Gx.Space.xxs) })
        smoothRow.addView(smoothTexts)
        smoothRow.addView(Switch(this).apply {
            isChecked = remoteView?.smooth == true
            contentDescription = "Image smoothing"
            thumbTintList = stateTint(Gx.Color.textOnBrand, Gx.Color.textMuted)
            trackTintList = stateTint(Gx.Color.brandGreenDark, Gx.Color.borderStrong)
            minHeight = dp(Gx.Size.touchTarget)
            setOnCheckedChangeListener { _, on ->
                remoteView?.smooth = on
                toast("Smoothing ${if (on) "on" else "off"}") }
        })
        panel.addView(smoothRow)
    }


    // ------------------------------------------------------------- dialogs
    /** Brand-styled dialog: icon title, rounded surface, 48dp buttons. */
    private fun gxDialog(title: String, iconRes: Int, content: View,
                         positive: String = "Got it",
                         positiveColor: Int = Gx.Color.brandGreenBright,
                         negative: String? = null,
                         onPositive: (() -> Unit)? = null,
                         onNegative: (() -> Unit)? = null,
                         onDismiss: (() -> Unit)? = null) {
        val titleView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(Gx.Space.xl), dp(Gx.Space.xl), dp(Gx.Space.xl), 0)
        }
        titleView.addView(FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Gx.Color.surfaceElevated)
                setStroke(dp(Gx.Stroke.hairline), Gx.Color.border) }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            addView(ImageView(this@MainActivity).apply {
                setImageDrawable(icon(iconRes, Gx.Color.brandGreenBright))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        })
        titleView.addView(label(title, Gx.Type.title, Gx.Color.textPrimary,
            bold = true).apply {
            asHeading()
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(Gx.Space.md) } })
        val dialog = AlertDialog.Builder(this, R.style.Theme_GX6_Dialog)
            .setCustomTitle(titleView)
            .setView(content)
            .setPositiveButton(positive) { _, _ -> onPositive?.invoke() }
            .apply { if (negative != null) setNegativeButton(negative) { _, _ ->
                onNegative?.invoke() } }
            .apply { if (onDismiss != null) setOnDismissListener { onDismiss() } }
            .create()
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(surface(Gx.Color.surface, Gx.Radius.xxl))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            setTextColor(positiveColor); isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD; textSize = Gx.Type.button
            minHeight = dp(Gx.Size.touchTarget); minWidth = dp(Gx.Size.touchTarget)
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            setTextColor(Gx.Color.textSecondary); isAllCaps = false
            textSize = Gx.Type.button; minHeight = dp(Gx.Size.touchTarget)
            minWidth = dp(Gx.Size.touchTarget)
        }
    }

    private fun dialogScroll(body: LinearLayout): ScrollView = ScrollView(this).apply {
        body.setPadding(dp(Gx.Space.xl), dp(Gx.Space.lg),
            dp(Gx.Space.xl), dp(Gx.Space.sm))
        addView(body)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            minOf(dp(520), (resources.displayMetrics.heightPixels * 0.62).toInt()))
    }

    private fun helpRow(iconRes: Int, title: String, sub: String,
                        onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = surface(Gx.Color.surfaceElevated, Gx.Radius.lg)
            setPadding(dp(Gx.Space.lg), dp(Gx.Space.md),
                dp(Gx.Space.lg), dp(Gx.Space.md))
            layoutParams = lp(top = Gx.Space.sm)
            isClickable = true; isFocusable = true
            minimumHeight = dp(56)
            contentDescription = "$title. $sub"
            pressFeedback()
            setOnClickListener { onClick() }
            addView(ImageView(this@MainActivity).apply {
                setImageDrawable(icon(iconRes, Gx.Color.brandGreenBright))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)) })
            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = dp(Gx.Space.md) } }
            texts.addView(label(title, Gx.Type.body, Gx.Color.textPrimary, bold = true))
            texts.addView(label(sub, Gx.Type.caption, Gx.Color.textMuted).apply {
                setLineSpacing(0f, 1.3f); layoutParams = lp(top = Gx.Space.xxs) })
            addView(texts)
        }

    private fun showHelpMenu() {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(helpRow(R.drawable.ic_sliders, "Settings",
            "Appearance (light/dark), tips, updates, about") { showSettings() })
        body.addView(helpRow(R.drawable.ic_globe, "Connect from outside home",
            "Cloudflare Tunnel (free), Tailscale, your own relay") {
            showOutsideHelp() })
        body.addView(helpRow(R.drawable.ic_key, "How pairing works",
            "Device ID, 6-digit code and host approval") { showPairingHelp() })
        body.addView(helpRow(R.drawable.ic_bolt, "Check for updates",
            "You have Reach GX6 v${currentVersion()} — check GitHub Releases") {
            manualUpdateCheck() })
        body.addView(helpRow(R.drawable.ic_clock, "What's new",
            "Changelog for this and recent versions") { showWhatsNew() })
        body.addView(helpRow(R.drawable.ic_info, "About Reach GX6",
            "Version, credit and the free-forever promise") { showAbout() })
        body.addView(helpRow(R.drawable.ic_shield, "Open-source licences",
            "Kotlin standard library (Apache-2.0) and independence notice") {
            showLicences() })
        gxDialog("Help", R.drawable.ic_help, dialogScroll(body), positive = "Close")
    }

    private fun stepCard(number: String, title: String, bodyText: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = surface(Gx.Color.surfaceElevated, Gx.Radius.lg)
            setPadding(dp(Gx.Space.lg), dp(Gx.Space.lg),
                dp(Gx.Space.lg), dp(Gx.Space.lg))
            layoutParams = lp(top = Gx.Space.sm)
            addView(label(number, Gx.Type.body, Gx.Color.textOnBrand, bold = true)
                .apply {
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Gx.Color.brandGreenDark) }
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = dp(Gx.Space.md) } }
            texts.addView(label(title, Gx.Type.body, Gx.Color.textPrimary, bold = true)
                .apply { setLineSpacing(0f, 1.3f) })
            texts.addView(label(bodyText, Gx.Type.bodySmall, Gx.Color.textSecondary)
                .apply { setLineSpacing(0f, 1.35f)
                    layoutParams = lp(top = Gx.Space.xs) })
            addView(texts)
        }

    private fun showPairingHelp() {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(stepCard("1", "Start the host on your PC",
            "It shows a device ID (GX6-XXXX-XXXX) and a 6-digit pairing code."))
        body.addView(stepCard("2", "Enter them here and tap Connect",
            "Use the relay address for your network — same WiFi, Tailscale, " +
            "or a tunnel address from outside home."))
        body.addView(stepCard("3", "Approve on the PC",
            "The host asks before anyone connects. No account, no password " +
            "to read out to strangers — if someone asks for your code, hang up."))
        body.addView(stepCard("4", "You are in, end-to-end encrypted",
            "The relay only forwards ciphertext. Kill ends the session " +
            "instantly from either side."))
        gxDialog("How pairing works", R.drawable.ic_key, dialogScroll(body))
    }

    private fun showAbout() {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        body.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_512)
            contentDescription = "Reach GX6 logo"
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)) })
        body.addView(label("Reach GX6 v${currentVersion()}", Gx.Type.title,
            Gx.Color.textPrimary, bold = true).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = Gx.Space.md) })
        body.addView(label("Created by GeniusX6 (Adhip Pandey)",
            Gx.Type.bodySmall, Gx.Color.brandGreenBright, bold = true).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = Gx.Space.xs) })
        body.addView(label(
            "Completely free. Completely unlimited. Forever.\n" +
            "No tiers, no device limits, no session limits, no account, " +
            "no commercial-use detection. Open source under the MIT licence — " +
            "read it, fork it, ship it.\n\n" +
            "Reach GX6 by GeniusX6 (Adhip Pandey) is an independent, " +
            "unofficial app. It is not affiliated with, endorsed by, or " +
            "sponsored by Apple, Google, Samsung, Microsoft, or the Home " +
            "Assistant project. All product and company names are " +
            "trademarks of their respective owners and are used only to " +
            "describe compatibility.\n\nyoutube.com/@geniusx6",
            Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
            gravity = Gravity.CENTER; setLineSpacing(0f, 1.4f)
            layoutParams = lp(top = Gx.Space.lg) })
        body.addView(gxButton("Check for updates", BtnStyle.PRIMARY,
            R.drawable.ic_bolt) { manualUpdateCheck() }
            .apply { layoutParams = lp(top = Gx.Space.lg) })
        body.addView(gxButton("What's new / changelog", BtnStyle.SECONDARY,
            R.drawable.ic_clock) { showWhatsNew() }
            .apply { layoutParams = lp(top = Gx.Space.sm) })
        body.addView(gxButton("Open-source licences", BtnStyle.SECONDARY,
            R.drawable.ic_shield) { showLicences() }
            .apply { layoutParams = lp(top = Gx.Space.sm) })
        body.addView(gxButton("Settings", BtnStyle.SECONDARY,
            R.drawable.ic_sliders) { showSettings() }
            .apply { layoutParams = lp(top = Gx.Space.sm) })
        gxDialog("About", R.drawable.ic_info, dialogScroll(body), positive = "Close")
    }


    private fun showLicences() {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(
            "Reach GX6 by GeniusX6 (Adhip Pandey) is an independent, " +
            "unofficial app. It is not affiliated with, endorsed by, or " +
            "sponsored by Apple, Google, Samsung, Microsoft, or the Home " +
            "Assistant project. All product and company names are " +
            "trademarks of their respective owners and are used only to " +
            "describe compatibility.\n\n" +
            "Reach GX6's own code and artwork: MIT licence, " +
            "Copyright (c) 2026 GeniusX6 (Adhip Pandey).\n\n" +
            "Bundled in this app: Kotlin standard library, " +
            "Copyright 2010-2024 JetBrains s.r.o. and Kotlin " +
            "contributors, Apache License 2.0 " +
            "(apache.org/licenses/LICENSE-2.0). You may use, reproduce " +
            "and distribute it provided you give recipients a copy of " +
            "the Apache License 2.0 and retain its copyright and " +
            "attribution notices; it is provided \"AS IS\", without " +
            "warranties of any kind.\n\n" +
            "No other third-party libraries are bundled; the rest is " +
            "the Android framework provided by your device. Full list: " +
            "THIRD-PARTY-LICENSES.md in the Reach GX6 repository.",
            Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.4f) })
        gxDialog("Open-source licences", R.drawable.ic_shield,
            dialogScroll(body), positive = "Close")
    }


    // ------------------------------------------------- in-app updater (v1.6)
    // Same pattern as GX6 Find: background check on launch (throttled,
    // silent), manual check in Help/About, prompt shows the new
    // version + changelog summary from the GitHub release notes,
    // Download & install / Later. Only the gx6-remote*.apk asset is
    // ever offered (releases also carry .deb/.exe/.ps1 assets).
    // CRITICAL: never blocks or interrupts a remote session — prompts
    // found while connecting/connected are held until disconnect.

    private fun currentVersion(): String = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(packageName, 0).versionName
            ?.takeIf { it.isNotBlank() } ?: FALLBACK_VERSION
    } catch (_: Exception) { FALLBACK_VERSION }

    private fun updatePrefs() = getSharedPreferences("gx6", MODE_PRIVATE)

    private fun backgroundUpdateCheck() {
        if (updateBusy || updateDialogShowing) return
        val now = System.currentTimeMillis()
        if (now - updatePrefs().getLong("last_update_check_ms", 0L) <
            UPDATE_CHECK_INTERVAL_MS) return
        updateBusy = true
        updateIo.execute {
            val result = Updater.checkLatest(currentVersion())
            handler.post {
                updateBusy = false
                if (isFinishing || isDestroyed) return@post
                when (result) {
                    is UpdateCheck.Ok -> {
                        updatePrefs().edit()
                            .putLong("last_update_check_ms", System.currentTimeMillis())
                            .apply()
                        val release = result.release
                        if (UpdateLogic.isNewer(release.version, currentVersion()) &&
                            release.apk != null &&
                            release.version != updatePrefs()
                                .getString("dismissed_update_version", "")
                        ) showUpdatePrompt(release) // held if in a session
                    }
                    is UpdateCheck.Err -> {
                        // Silent in the background; rate-limiting still
                        // stamps the throttle so we back off properly.
                        if (result.rateLimited) updatePrefs().edit()
                            .putLong("last_update_check_ms", System.currentTimeMillis())
                            .apply()
                    }
                }
            }
        }
    }

    /** Manual check from Help/About: bypasses throttle + Later dismissal. */
    private fun manualUpdateCheck() {
        if (updateBusy) { toast("Already checking for updates…"); return }
        updateBusy = true
        toast("Checking for updates…")
        updateIo.execute {
            val result = Updater.checkLatest(currentVersion())
            handler.post {
                updateBusy = false
                if (isFinishing || isDestroyed) return@post
                when (result) {
                    is UpdateCheck.Ok -> {
                        updatePrefs().edit()
                            .putLong("last_update_check_ms", System.currentTimeMillis())
                            .apply()
                        val release = result.release
                        when {
                            !UpdateLogic.isNewer(release.version, currentVersion()) ->
                                infoDialog("You're up to date",
                                    "Reach GX6 v${currentVersion()} is the " +
                                    "latest version.")
                            release.apk == null -> infoDialog(
                                "Update found, APK not attached yet",
                                "Reach GX6 ${release.version} is out, but no " +
                                "Android APK (gx6-remote-v${release.version}" +
                                "-release.apk) was attached to the release yet. " +
                                "Try again later, or open GitHub Releases.",
                                openReleases = true)
                            else -> showUpdatePrompt(release)
                        }
                    }
                    is UpdateCheck.Err -> {
                        if (result.rateLimited) updatePrefs().edit()
                            .putLong("last_update_check_ms", System.currentTimeMillis())
                            .apply()
                        infoDialog("Couldn't check for updates", result.message)
                    }
                }
            }
        }
    }

    private fun infoDialog(title: String, message: String,
                           openReleases: Boolean = false) {
        if (isFinishing || isDestroyed) return
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(message, Gx.Type.body, Gx.Color.textSecondary)
            .apply { setLineSpacing(0f, 1.4f) })
        if (openReleases) body.addView(
            gxButton("Open GitHub Releases", BtnStyle.SECONDARY,
                R.drawable.ic_globe) { openUrl(Updater.RELEASES_PAGE) }
                .apply { layoutParams = lp(top = Gx.Space.lg) })
        gxDialog(title, R.drawable.ic_info, dialogScroll(body), positive = "Close")
    }

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { toast("Couldn't open $url") }
    }

    private fun maybeShowPendingUpdate() {
        val release = pendingUpdatePrompt ?: return
        if (inSession || session != null || connecting) return
        pendingUpdatePrompt = null
        handler.postDelayed({ showUpdatePrompt(release) }, 600)
    }

    private fun showUpdatePrompt(release: ReleaseInfo) {
        if (isFinishing || isDestroyed || updateDialogShowing || updateBusy) return
        // Never interrupt a remote session (or a connection attempt).
        if (inSession || session != null || connecting) {
            pendingUpdatePrompt = release
            return
        }
        val notes = UpdateLogic.notesSummary(release.notes)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(
            "You have Reach GX6 v${currentVersion()}. " +
            "Version ${release.version} is available.",
            Gx.Type.body, Gx.Color.textPrimary, bold = true)
            .apply { setLineSpacing(0f, 1.4f) })
        if (notes.isNotBlank()) body.addView(
            label(notes, Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
                setLineSpacing(0f, 1.4f); layoutParams = lp(top = Gx.Space.md) })
        body.addView(label(
            "The update downloads inside the app, then Android asks you " +
            "to tap Install once — sideloaded apps can't install silently. " +
            "Your pairing and settings stay as they are.",
            Gx.Type.bodySmall, Gx.Color.textMuted).apply {
            setLineSpacing(0f, 1.4f); layoutParams = lp(top = Gx.Space.md) })
        updateDialogShowing = true
        gxDialog("Update available — Reach GX6 ${release.version}",
            R.drawable.ic_bolt, dialogScroll(body),
            positive = "Download & install", negative = "Later",
            onPositive = { downloadAndInstall(release) },
            onNegative = {
                updatePrefs().edit()
                    .putString("dismissed_update_version", release.version).apply()
                toast("Reach GX6 ${release.version} is available whenever " +
                    "you're ready — Help → Check for updates.")
            },
            onDismiss = { updateDialogShowing = false })
    }

    private fun downloadAndInstall(release: ReleaseInfo) {
        val asset = release.apk ?: return
        if (updateBusy) return
        updateBusy = true
        downloadCancelled = false
        val bar = ProgressBar(this, null,
            android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8))
        }
        val pctLabel = label("Starting download…", Gx.Type.bodySmall,
            Gx.Color.textSecondary).apply { layoutParams = lp(top = Gx.Space.md) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(Gx.Space.xl), dp(Gx.Space.lg),
                dp(Gx.Space.xl), dp(Gx.Space.sm))
            addView(bar); addView(pctLabel)
        }
        val dialog = AlertDialog.Builder(this, R.style.Theme_GX6_Dialog)
            .setTitle("Downloading Reach GX6 ${release.version}")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> downloadCancelled = true }
            .create()
        dialog.show()
        // Basename only, whatever the release asset is called.
        val safeName = asset.name.substringAfterLast('/').substringAfterLast('\\')
            .ifBlank { "gx6-remote-v${release.version}-release.apk" }
        val dest = File(File(cacheDir, "updates"), safeName)
        updateIo.execute {
            val file = Updater.downloadApk(
                asset, dest,
                isCancelled = { downloadCancelled },
                onProgress = { pct -> handler.post {
                    if (pct < 0) {
                        bar.isIndeterminate = true
                        pctLabel.text = "Downloading…"
                    } else {
                        bar.isIndeterminate = false
                        bar.progress = pct
                        pctLabel.text = "Downloading… $pct%"
                    }
                } })
            handler.post {
                try { dialog.dismiss() } catch (_: Exception) { }
                updateBusy = false
                if (isFinishing || isDestroyed) return@post
                when {
                    downloadCancelled -> toast(
                        "Download cancelled. You're still on Reach GX6 " +
                        "v${currentVersion()} — Help → Check for updates any time.")
                    file == null -> infoDialog("Update download didn't finish",
                        "Check your internet connection and tap Check for " +
                        "updates to try again. Nothing was installed.")
                    canInstallPackages() -> {
                        toast("Downloaded Reach GX6 ${release.version}. " +
                            "Android's installer is open — tap Install.")
                        launchInstaller(file)
                    }
                    else -> {
                        pendingInstallFile = file
                        showInstallPermissionDialog(release)
                    }
                }
            }
        }
    }

    private fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= 26) packageManager.canRequestPackageInstalls()
        else true

    private fun showInstallPermissionDialog(release: ReleaseInfo) {
        if (isFinishing || isDestroyed) return
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(
            "Reach GX6 ${release.version} is downloaded and ready. Android " +
            "doesn't let apps installed outside Google Play update " +
            "themselves until you allow it once:\n\n" +
            "On the next screen, turn on “Allow from this source” for " +
            "Reach GX6, then come back — the install continues where it " +
            "left off. You can turn it off again any time in Android Settings.",
            Gx.Type.body, Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.4f) })
        gxDialog("One Android OK needed", R.drawable.ic_shield,
            dialogScroll(body), positive = "Open Settings", negative = "Not now",
            onPositive = {
                awaitingInstallPermission = true
                try {
                    startActivity(Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    awaitingInstallPermission = false
                    infoDialog("Couldn't open Android Settings",
                        "Open Settings → Apps → Reach GX6 → Install " +
                        "unknown apps, allow it, then tap Check for " +
                        "updates again.")
                }
            },
            onNegative = {
                toast("Update downloaded but not installed. " +
                    "Help → Check for updates when you're ready.")
            })
    }

    private fun launchInstaller(file: File) {
        try {
            val uri = ApkProvider.uriFor(file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("Reach GX6 update", uri)
            }
            startActivity(intent)
        } catch (_: Exception) {
            infoDialog("Couldn't open Android's installer",
                "You can download the update yourself from GitHub " +
                "Releases instead.", openReleases = true)
        }
    }

    /** Bundled changelog (What's new) + link to full GitHub releases. */
    private fun showWhatsNew() {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(BUNDLED_CHANGELOG, Gx.Type.bodySmall,
            Gx.Color.textSecondary).apply { setLineSpacing(0f, 1.45f) })
        body.addView(gxButton("Full changelog on GitHub", BtnStyle.SECONDARY,
            R.drawable.ic_globe) {
            openUrl("https://github.com/Geniusx6techtips/gx6-remote/releases") }
            .apply { layoutParams = lp(top = Gx.Space.lg) })
        gxDialog("What's new", R.drawable.ic_clock, dialogScroll(body),
            positive = "Close")
    }

    private fun showOutsideHelp() {
        val prof = detectDevice()
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(chip(prof.summary, R.drawable.ic_phone,
            Gx.Color.brandGreenBright).apply {
            layoutParams = lp().apply {
                width = LinearLayout.LayoutParams.WRAP_CONTENT } })
        body.addView(label(
            "Outside home, the PC host + relay stay at home and your phone " +
            "connects in. The session is end-to-end encrypted every way " +
            "below — any relay or tunnel only forwards ciphertext.",
            Gx.Type.bodySmall, Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.35f); layoutParams = lp(top = Gx.Space.md) })
        body.addView(stepCard("1", "★ Cheapest free pick — Cloudflare Tunnel",
            "No port-forward, no account for a quick tunnel. On the PC:\n" +
            "cloudflared tunnel --url http://localhost:8876\n" +
            "It prints https://xxxx.trycloudflare.com — in this app use " +
            "relay wss://xxxx.trycloudflare.com. Device ID + code stay the " +
            "same. Quick-tunnel address changes each restart; a free " +
            "Cloudflare account + your own domain gives a permanent " +
            "address (see deploy/ in the repo)."))
        body.addView(stepCard("2", "Tailscale (free personal)",
            "Install Tailscale on PC + phone, same account. Relay: " +
            "ws://100.x.x.x:8876 (the PC's Tailscale IP). Private, " +
            "nothing public."))
        body.addView(stepCard("3", "Self-host relay on a free VPS",
            "Run the relay on the VPS behind Caddy/nginx TLS; the host " +
            "connects out to wss://relay.yourdomain and the phone uses " +
            "the same wss:// address. Configs in deploy/."))
        body.addView(stepCard("4", "Port-forward — last resort, not recommended",
            "Forwarding the relay port exposes it to internet scans. If " +
            "you must: rotate the pairing code, approve every session, " +
            "never --approve-all. Prefer 1–3."))
        body.addView(label(
            "Tip: rotate the 6-digit code, keep host approval on for new " +
            "controllers, and use Kill if anything looks wrong.",
            Gx.Type.bodySmall, Gx.Color.warning).apply {
            setLineSpacing(0f, 1.35f); layoutParams = lp(top = Gx.Space.lg) })
        gxDialog("Connect from outside home", R.drawable.ic_globe, dialogScroll(body))
    }

    private fun confirmKill() {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(label(
            "Immediately end the session on the host PC? " +
            "The PC will stop sharing its screen straight away.",
            Gx.Type.body, Gx.Color.textSecondary).apply {
            setLineSpacing(0f, 1.4f) })
        gxDialog("Kill session?", R.drawable.ic_power, dialogScroll(body),
            positive = "Kill session", positiveColor = Gx.Color.danger,
            negative = "Cancel") {
            session?.kill(); disconnect() }
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
        @Suppress("DEPRECATION") startActivityForResult(intent, 2001)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2001 || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        Thread {
            try {
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                val bytes = contentResolver.openInputStream(uri)?.readBytes()
                    ?: throw IllegalStateException("cannot read file")
                if (bytes.size > 512 * 1024 * 1024) throw IllegalStateException("file over 512MB")
                runOnUiThread { toast("Sending $name (${bytes.size / 1024}KB)…") }
                session?.sendFile(name, bytes) { pct ->
                    if (pct == 100) runOnUiThread { toast("File sent — host verifies SHA-256") } }
            } catch (e: Exception) {
                runOnUiThread { toast("File failed: ${e.message}") }
            }
        }.start()
    }

    private fun disconnect() {
        session?.close(); session = null; privacyOn = false; modifiers.clear()
        inSession = false; panelKind = null; keyboardOpen = false
        connecting = false; pendingBanner = null
        hideSoftKeyboard()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        showConnect()
    }

    private fun startStats() {
        stopStats(); lastFrames = 0; lastBytes = 0; lastStatsAt = System.currentTimeMillis()
        val r = object : Runnable {
            override fun run() {
                val s = session ?: return
                val now = System.currentTimeMillis()
                val dt = maxOf(1, now - lastStatsAt) / 1000.0
                val fps = (s.framesIn.get() - lastFrames) / dt
                val kbps = (s.bytesIn.get() - lastBytes) * 8 / dt / 1000
                val age = if (s.lastFrameAt == 0L) -1 else now - s.lastFrameAt
                fpsChip?.text = "%.0f fps".format(fps)
                kbpsChip?.text = "%.0f kbps".format(kbps)
                ageChip?.text = if (age < 0) "frame —" else "frame ${age}ms"
                fpsChip?.contentDescription = "%.0f frames per second".format(fps)
                kbpsChip?.contentDescription = "%.0f kilobits per second".format(kbps)
                ageChip?.contentDescription =
                    if (age < 0) "No frame yet" else "Last frame ${age} milliseconds ago"
                lastFrames = s.framesIn.get(); lastBytes = s.bytesIn.get(); lastStatsAt = now
                handler.postDelayed(this, 1000)
            }
        }
        statsRunnable = r; handler.postDelayed(r, 1000)
    }
    private fun stopStats() { statsRunnable?.let { handler.removeCallbacks(it) } }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------ session events
    override fun onStatus(text: String) = runOnUiThread {
        if (connecting && !inSession) showBanner(text, BannerKind.LOADING)
    }
    override fun onConnected(sessionId: String, hostFingerprint: String) = runOnUiThread {
        connecting = false
        showSession()
        toast("Connected · E2E encrypted · host $hostFingerprint")
    }
    override fun onFrame(jpeg: ByteArray, width: Int, height: Int, privacy: Boolean) {
        val now = System.currentTimeMillis()
        if (now - lastShownFrame < 1000 / maxOf(1, displayFpsCap)) return
        lastShownFrame = now
        remoteView?.showFrame(jpeg)
        waitingOverlay?.let { overlay ->
            if (overlay.visibility == View.VISIBLE) overlay.post {
                overlay.animate().alpha(0f).setDuration(Gx.Motion.normal)
                    .withEndAction { overlay.visibility = View.GONE }.start()
            }
        }
    }
    override fun onMessage(type: String, header: JSONObject) = runOnUiThread {
        when (type) {
            "file_done" -> toast("Host saved file: ${header.optString("name")}")
            "state" -> toast("Host ready · input: ${header.optString("input_backend")}")
        }
    }
    override fun onClosed(reason: String) = runOnUiThread {
        if (session != null) {
            session = null; inSession = false; keyboardOpen = false
            connecting = false
            pendingBanner = "Session closed: $reason" to BannerKind.ERROR
            showConnect()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme() // system light/dark may have flipped
        detectDevice()
        // Re-layout for new orientation/size; session + frames keep flowing.
        if (inSession && session != null) showSession()
        else if (!inSession) {
            val r = if (::relayField.isInitialized) relayField.text.toString() else ""
            val d = if (::deviceField.isInitialized) deviceField.text.toString() else ""
            val c = if (::codeField.isInitialized) codeField.text.toString() else ""
            val banner = bannerText?.text?.toString()
            val bannerVisible = bannerBox?.visibility == View.VISIBLE
            showConnect()
            if (r.isNotEmpty()) relayField.setText(r)
            if (d.isNotEmpty()) deviceField.setText(d)
            if (c.isNotEmpty()) codeField.setText(c)
            if (bannerVisible && !banner.isNullOrEmpty() && !connecting)
                showBanner(banner, BannerKind.ERROR)
        }
    }

    override fun onDestroy() { session?.close(); stopStats(); updateIo.shutdownNow(); super.onDestroy() }
    private companion object {
        // Keep in step with versionName in android/build-apk.sh and
        // android/app/build.gradle.kts (only used if PackageManager fails).
        const val FALLBACK_VERSION = "1.7"
        const val UPDATE_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000 // 6 hours
        const val BUNDLED_CHANGELOG =
            "Reach GX6 1.7\n" +
            "• Same app, new name: Reach GX6 (was GX6 Remote). Same " +
            "icon, settings, pairing and updater — updates in place.\n" +
            "• Light + dark themes: follows your phone by default, or " +
            "pick System / Light / Dark in Settings (top right). Same " +
            "GX look, AA contrast in both; the remote picture stays " +
            "on a dark background.\n" +
            "• Settings screen tidied up: appearance, tips, updates, " +
            "What's new, About and licences in one place.\n" +
            "• One-time tips with Got it / Show next time — bring them " +
            "back any time from Settings.\n" +
            "• Clearer loading, empty, error and offline states, " +
            "dismissible banners, and motion that respects your " +
            "phone's animation settings.\n" +
            "• PC host web controller got the same GX polish: " +
            "light/dark, bigger touch targets, clearer status.\n" +
            "• Nothing else changed: same pairing, encryption, " +
            "updater and free-forever promise.\n\n" +
            "GX6 Remote 1.6\n" +
            "• In-app updater: the app checks GitHub Releases in the " +
            "background (at most every 6 hours, never during a remote " +
            "session) and offers Download & install / Later with the " +
            "changelog. Manual check: Help → Check for updates.\n" +
            "• What's new / changelog in Help and About.\n" +
            "• New GX6 family icon. Same app, same settings — updates " +
            "keep working. Independent, unofficial app by GeniusX6 " +
            "(Adhip Pandey); open-source licences in Help/About.\n" +
            "• PC host/CLI: throttled update notice + gx6-remote " +
            "check-update (notify + link only, never silent install).\n\n" +
            "GX6 Remote 1.5\n" +
            "• Professional GX design-token UI: polished connect screen, " +
            "glass session HUD, stats chips, slide-up panels, 48dp " +
            "touch targets, AA contrast.\n\n" +
            "GX6 Remote 1.4\n" +
            "• Typing accuracy fixed (passwords/code exact), release-" +
            "signed APK.\n\n" +
            "GX6 Remote 1.3\n" +
            "• Native phone keyboard, live typing on the PC — no text " +
            "box, no Send button.\n\n" +
            "Completely free and unlimited at every version. " +
            "Created by GeniusX6 (Adhip Pandey)."
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            keyboardOpen -> closeKeyboard()
            session != null -> disconnect()
            else -> super.onBackPressed()
        }
    }
}
