// GX6 Remote — Android controller (polished native app)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Completely free and unlimited. No account, no tiers, no session cap.
package com.geniusx6.gx6remote

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.geniusx6.gx6remote.net.GxSession
import com.geniusx6.gx6remote.ui.RemoteView
import com.geniusx6.gx6remote.ui.TouchMode
import com.geniusx6.gx6remote.ui.LiveKeyboardView
import com.geniusx6.gx6remote.input.AndroidKeyMap
import com.geniusx6.gx6remote.input.TextOp
import android.view.HapticFeedbackConstants
import android.widget.FrameLayout
import com.geniusx6.gx6remote.device.DeviceFacts
import com.geniusx6.gx6remote.device.DeviceProfiler
import com.geniusx6.gx6remote.device.LayoutProfile
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity(), GxSession.Listener {
    private val bg = Color.rgb(7, 10, 18)
    private val card = Color.rgb(16, 22, 38)
    private val accent = Color.rgb(255, 122, 26)
    private val accent2 = Color.rgb(46, 204, 113)
    private val textCol = Color.rgb(235, 240, 250)
    private val dim = Color.rgb(150, 162, 185)
    private val danger = Color.rgb(231, 76, 60)

    private lateinit var relayField: EditText
    private lateinit var deviceField: EditText
    private lateinit var codeField: EditText
    private lateinit var statusLabel: TextView
    private lateinit var recentBox: LinearLayout
    private var session: GxSession? = null
    private var remoteView: RemoteView? = null
    private var statsLabel: TextView? = null
    private var panelBox: LinearLayout? = null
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
    private var floatKeyboardBtn: Button? = null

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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 16): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun label(text: String, size: Float = 15f, color: Int = textCol, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun field(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).apply {
        this.hint = hint; setHintTextColor(dim); setTextColor(textCol); textSize = 15f
        background = rounded(card, 12); setPadding(dp(12), dp(9), dp(12), dp(9))
        this.inputType = inputType; setSingleLine(true)
    }
    private fun button(text: String, color: Int = card, fg: Int = textCol, onClick: () -> Unit = {}) =
        Button(this).apply {
            this.text = text; setTextColor(fg); textSize = 13f; isAllCaps = false; minHeight = dp(36); minimumHeight = dp(36)
            background = rounded(color, 12); setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { onClick() }
        }
    private fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT,
                   top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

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
        showConnect()
        intent?.data?.let { uri ->
            uri.getQueryParameter("device")?.let { deviceField.setText(it) }
            uri.getQueryParameter("relay")?.let { relayField.setText(it) }
        }
    }

    // ---------------------------------------------------------- connect UI
    private fun showConnect() {
        stopStats()
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(36), dp(24), dp(24))
        }
        scroll.addView(root)

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.gx_logo)
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96)).apply {
                gravity = Gravity.CENTER_HORIZONTAL }
        }
        root.addView(logo)
        root.addView(label("GX6 Remote", 32f, textCol, true).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = 12) })
        root.addView(label("Completely free · unlimited · open source", 15f, accent2, true).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = 4) })
        root.addView(label("No account. No tiers. No session limits.\nYour PC, from anywhere — end-to-end encrypted.",
            14f, dim).apply { gravity = Gravity.CENTER; layoutParams = lp(top = 8) })

        root.addView(label("Relay", 13f, dim, true).apply { layoutParams = lp(top = 28) })
        relayField = field("ws://192.168.1.10:8765").apply {
            setText(prefs.getString("relay", "ws://192.168.1.10:8765"))
            layoutParams = lp(top = 6) }
        root.addView(relayField)
        root.addView(label("Device ID", 13f, dim, true).apply { layoutParams = lp(top = 16) })
        deviceField = field("GX6-XXXX-XXXX").apply {
            setText(prefs.getString("device", "")); layoutParams = lp(top = 6) }
        root.addView(deviceField)
        root.addView(label("6-digit pairing code", 13f, dim, true).apply { layoutParams = lp(top = 16) })
        codeField = field("123456", InputType.TYPE_CLASS_NUMBER).apply { layoutParams = lp(top = 6) }
        root.addView(codeField)

        val connectBtn = Button(this).apply {
            text = "Connect"; textSize = 18f; isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(230, 90, 20), accent)).apply { cornerRadius = dp(16).toFloat() }
            setPadding(dp(16), dp(16), dp(16), dp(16)); layoutParams = lp(top = 24)
            setOnClickListener { connect() }
        }
        root.addView(connectBtn)
        statusLabel = label("", 14f, dim).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = 14) }
        root.addView(statusLabel)

        val prof = detectDevice()
        root.addView(label("📱 ${prof.summary}", 12f, accent2).apply {
            gravity = Gravity.CENTER; layoutParams = lp(top = 16) })
        root.addView(label("Layout, keyboard size and quality auto-adjusted for this phone.",
            12f, dim).apply { gravity = Gravity.CENTER; layoutParams = lp(top = 4) })
        root.addView(button("🌍 Connect from outside home — how?", card) {
            showOutsideHelp()
        }.apply { layoutParams = lp(top = 16) })
        root.addView(label("Recent devices", 16f, textCol, true).apply { layoutParams = lp(top = 28) })
        recentBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(recentBox)
        refreshRecents()

        root.addView(label("Created by GeniusX6 (Adhip Pandey) · youtube.com/@geniusx6",
            12f, dim).apply { gravity = Gravity.CENTER; layoutParams = lp(top = 32) })
        setContentView(scroll)
    }

    private fun refreshRecents() {
        recentBox.removeAllViews()
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("recents", "[]")) } catch (_: Exception) { JSONArray() }
        if (arr.length() == 0) {
            recentBox.addView(label("Nothing yet — your PCs will appear here.", 13f, dim)
                .apply { layoutParams = lp(top = 8) })
            return
        }
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; background = rounded(card, 14)
                setPadding(dp(16), dp(12), dp(16), dp(12)); layoutParams = lp(top = 8)
                gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(label(item.optString("device"), 15f, textCol, true))
            texts.addView(label(item.optString("relay"), 12f, dim))
            row.addView(texts)
            row.addView(button("Use", accent, Color.WHITE) {
                relayField.setText(item.optString("relay"))
                deviceField.setText(item.optString("device"))
                codeField.requestFocus()
            })
            recentBox.addView(row)
        }
    }

    private fun saveRecent(relay: String, device: String) {
        val prefs = getSharedPreferences("gx6", MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString("recents", "[]")) } catch (_: Exception) { JSONArray() }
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
        val relay = relayField.text.toString().trim()
        val device = deviceField.text.toString().trim().uppercase()
        val code = codeField.text.toString().trim()
        if (relay.isEmpty() || device.isEmpty() || code.length != 6) {
            statusLabel.text = "Enter relay, device ID and the 6-digit code."
            statusLabel.setTextColor(danger); return
        }
        saveRecent(relay, device)
        connectedDevice = device
        statusLabel.setTextColor(dim)
        session?.close()
        session = GxSession(relay, device, code, listener = this).also { it.start() }
    }

    // ---------------------------------------------------------- session UI
    private fun showSession() {
        inSession = true
        val prof = detectDevice()
        displayFpsCap = prof.displayFpsCap
        // Column layout: top bar / VIDEO (weight 1) / panel / bottom bar.
        // The video RESIZES above the keyboard panel + soft keyboard
        // (adjustResize) instead of being covered by them.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.rgb(10, 14, 24))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(prof.topBarHeightDp))
        }
        top.addView(button("‹", card) { disconnect() })
        top.addView(label("  $connectedDevice", 14f, textCol, true))
        statsLabel = label("  connecting…", 11f, accent2).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        top.addView(statsLabel)
        root.addView(top)

        val oldBitmap = remoteView?.currentBitmap()
        val view = RemoteView(this).also { remoteView = it }
        if (oldBitmap != null) view.restoreBitmap(oldBitmap)
        view.onInput = { event -> session?.sendInput(event) }
        view.smooth = prof.smoothScaling
        view.videoScale = prof.videoScale
        // Video + floating ⌨ button: tap it (or ⌨ Keys below) and the
        // phone's own keyboard opens; typing goes to the PC live.
        val videoBox = FrameLayout(this)
        videoBox.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT))
        floatKeyboardBtn = button(if (keyboardOpen) "⌨ ●" else "⌨",
            if (keyboardOpen) accent else card,
            if (keyboardOpen) Color.WHITE else textCol) { toggleKeyboard() }.apply {
            textSize = 18f
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(48),
                Gravity.BOTTOM or Gravity.END).apply {
                rightMargin = dp(10); bottomMargin = dp(10) }
            alpha = 0.92f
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

        panelBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 17, 30))
            setPadding(dp(8), dp(6), dp(8), dp(6)); visibility = View.GONE
        }
        root.addView(panelBox)
        val barScroll = HorizontalScrollView(this).apply {
            setBackgroundColor(Color.rgb(10, 14, 24)); isHorizontalScrollBarEnabled = false }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), dp(5), dp(6), dp(5)) }
        fun barBtn(text: String, color: Int = card, fn: () -> Unit) {
            val b = button(text, color).apply {
                textSize = prof.bottomBarTextSp
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
                    .apply { rightMargin = dp(6) }
                setOnClickListener { fn() }
            }
            bar.addView(b)
        }
        val iconOnly = prof.bottomBarIconOnly
        barBtn(if (iconOnly) "👆" else "👆 Mode") { cycleMode() }
        keyboardBtn = button(if (iconOnly) "⌨" else "⌨ Keys",
            if (keyboardOpen) accent else card,
            if (keyboardOpen) Color.WHITE else textCol) { toggleKeyboard() }.apply {
            textSize = prof.bottomBarTextSp
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
                .apply { rightMargin = dp(6) }
        }
        bar.addView(keyboardBtn)
        barBtn(if (iconOnly) "🖱" else "🖱 Mouse") { showMousePanel() }
        barBtn("⟳ Rotate") { toggleRotate() }
        barBtn(if (iconOnly) "📋" else "📋 Clip") { showClipboardPanel() }
        barBtn(if (iconOnly) "📁" else "📁 File") { pickFile() }
        barBtn(if (iconOnly) "⚙" else "⚙ Quality") { showQualityPanel() }
        barBtn(if (iconOnly) "🕶" else "🕶 Privacy") {
            privacyOn = !privacyOn; session?.setPrivacy(privacyOn)
            toast(if (privacyOn) "Host screen blanked" else "Host screen visible") }
        barBtn("⛔ Kill", danger) { confirmKill() }
        barBtn("Exit") { disconnect() }
        barScroll.addView(bar)
        root.addView(barScroll)
        setContentView(root)
        startStats()
        if (keyboardOpen) root.post { openKeyboard() }
    }

    private fun toggleRotate() {
        val land = resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (land)
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        toast(if (land) "Portrait" else "Landscape — bigger PC display")
    }

    private fun showOutsideHelp() {
        val prof = detectDevice()
        val msg = """
Your phone: ${prof.summary}

Outside home, the PC host + relay stay at home and your phone connects in. Session is end-to-end encrypted every way below — any relay/tunnel only forwards ciphertext.

1) ★ CHEAPEST FREE PICK — Cloudflare Tunnel (no port-forward, no account for quick tunnel)
On the PC: install cloudflared, then:
  cloudflared tunnel --url http://localhost:8876
It prints https://xxxx.trycloudflare.com
In this app use relay:  wss://xxxx.trycloudflare.com
Device ID + code stay the same. Quick-tunnel address changes each restart; a free Cloudflare account + your own domain gives a permanent address (see deploy/ in the repo).

2) Tailscale (free personal)
Install Tailscale on PC + phone, same account. Relay: ws://100.x.x.x:8876 (PC's Tailscale IP). Private, no public exposure.

3) Self-host relay on a free VPS (Oracle Always Free etc.)
Run relay on the VPS behind Caddy/nginx TLS, host connects out to wss://relay.yourdomain, phone uses same wss:// address. Configs in deploy/.

4) Port-forward — LAST RESORT, not recommended
Forwarding the relay port on your router exposes it to internet scans. If you must: strong pairing code rotation, approve every session, never --approve-all. Prefer 1–3.

Tip: rotate the 6-digit code, keep host approval on for new controllers, and use the kill switch if anything looks wrong.
""".trimIndent()
        val scroll = ScrollView(this)
        scroll.addView(label(msg, 14f, textCol).apply {
            setPadding(dp(20), dp(16), dp(20), dp(16)) })
        AlertDialog.Builder(this)
            .setTitle("🌍 Connect from outside home")
            .setView(scroll)
            .setPositiveButton("Got it", null).show()
    }

    private fun cycleMode() {
        val view = remoteView ?: return
        view.mode = when (view.mode) {
            TouchMode.DIRECT -> TouchMode.TRACKPAD
            TouchMode.TRACKPAD -> TouchMode.SCROLL
            TouchMode.SCROLL -> TouchMode.DIRECT
        }
        toast(when (view.mode) {
            TouchMode.DIRECT -> "Direct touch: tap = click, drag = drag, long-press = right-click"
            TouchMode.TRACKPAD -> "Trackpad: move cursor, tap = click, long-press = right-click"
            TouchMode.SCROLL -> "Scroll: swipe to scroll, pinch to zoom" })
    }

    private fun showPanel(kind: String, build: (LinearLayout) -> Unit) {
        val panel = panelBox ?: return
        if (panel.visibility == View.VISIBLE && panelKind == kind) {
            panel.visibility = View.GONE; panelKind = null; hideSoftKeyboard()
            if (kind == "keys") { keyboardOpen = false; refreshKeyboardButtons() }
            return
        }
        panel.removeAllViews(); panelKind = kind; build(panel)
        // Cap panel height from the device profile so display stays biggest.
        val prof = profile ?: detectDevice()
        panel.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            // content is compact by design; cap is a safety ceiling
            // Compact content (~126-134dp) sits under the profile cap
            // (e.g. S26 Ultra landscape cap ~138dp); wrap = no dead space.
            height = LinearLayout.LayoutParams.WRAP_CONTENT
        }
        panel.visibility = View.VISIBLE
    }

    private fun hideSoftKeyboard() {
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(window.decorView.windowToken, 0)
        } catch (_: Exception) {}
    }

    private fun keyRow(parent: LinearLayout, keys: List<Pair<String, String>>) {
        val prof = profile ?: detectDevice()
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((labelText, code) in keys) {
            val isMod = code in listOf("ControlLeft", "AltLeft", "MetaLeft", "ShiftLeft")
            row.addView(button(labelText,
                if (isMod && code in modifiers) accent else card).apply {
                textSize = prof.specialKeyTextSp
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(prof.specialKeyHeightDp))
                    .apply { rightMargin = dp(5); topMargin = dp(5) }
                setPadding(dp(9), 0, dp(9), 0)
                setOnClickListener {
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

    /** ⌨ button: open/close the phone's native keyboard, typing live. */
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
        val prof = profile
        keyboardBtn?.apply {
            text = if (prof?.bottomBarIconOnly == true) "⌨" else "⌨ Keys"
            background = rounded(if (keyboardOpen) accent else card, 12)
            setTextColor(if (keyboardOpen) Color.WHITE else textCol)
        }
        floatKeyboardBtn?.apply {
            text = if (keyboardOpen) "⌨ ●" else "⌨"
            background = rounded(if (keyboardOpen) accent else card, 12)
            setTextColor(if (keyboardOpen) Color.WHITE else textCol)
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
    private fun showKeysPanel(): Unit = showPanel("keys") { panel ->
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        statusRow.addView(label("● Typing to PC — phone keyboard is live",
            12f, accent2, true).apply {
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        statusRow.addView(button("⌄ Hide keyboard") { closeKeyboard() }.apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(32)) })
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
    private fun showKeysPanelForce() { panelBox?.visibility = View.GONE; panelKind = null; showKeysPanel() }

    private fun showMousePanel(): Unit = showPanel("mouse") { panel ->
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((labelText, btn) in listOf("Left click" to "left", "Middle" to "middle",
                "Right click" to "right")) {
            row.addView(button(labelText).apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
                setOnClickListener { remoteView?.click(btn) }
            })
        }
        panel.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(button("Scroll ↑").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(6); topMargin = dp(8) }
            setOnClickListener { remoteView?.wheel(-3) } })
        row2.addView(button("Scroll ↓").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(6); topMargin = dp(8) }
            setOnClickListener { remoteView?.wheel(3) } })
        row2.addView(button("Reset zoom").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { topMargin = dp(8) }
            setOnClickListener { remoteView?.resetZoom() } })
        panel.addView(row2)
        panel.addView(label("Pinch to zoom · two-finger swipe to scroll · long-press = right-click",
            12f, dim).apply { layoutParams = lp(top = 10) })
    }

    private fun showClipboardPanel(): Unit = showPanel("clip") { panel ->
        val clipField = field("Clipboard text…").apply { setSingleLine(false); minLines = 2 }
        panel.addView(clipField)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Send to PC", accent, Color.WHITE) {
            session?.sendClipboard(clipField.text.toString()); toast("Clipboard sent to PC")
        }.apply { layoutParams = LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { rightMargin = dp(6); topMargin = dp(8) } })
        row.addView(button("Paste from phone").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { topMargin = dp(8) }
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipField.setText(cm.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity) ?: "")
            } })
        panel.addView(row)
    }

    private fun showQualityPanel(): Unit = showPanel("quality") { panel ->
        val prof = detectDevice()
        panel.addView(label("📱 ${prof.summary}", 12f, accent2))
        panel.addView(label("Auto: ${prof.displayFpsCap}fps cap · keyboard ≤${prof.keyboardPanelMaxDp}dp · " +
            "${prof.deviceClass.name.lowercase().replace('_', ' ')} layout. Host fps/resolution set on PC.",
            12f, dim).apply { layoutParams = lp(top = 4) })
        panel.addView(label("Display quality", 14f, textCol, true).apply { layoutParams = lp(top = 8) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((labelText, fps) in listOf("Smooth 30" to 30, "Balanced 15" to 15, "Data saver 8" to 8)) {
            row.addView(button(labelText, if (displayFpsCap == fps) accent else card).apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { rightMargin = dp(6); topMargin = dp(8) }
                setOnClickListener { displayFpsCap = fps; panelBox?.visibility = View.GONE; panelKind = null
                    showQualityPanel(); toast("Display cap $fps fps") }
            })
        }
        panel.addView(row)
        panel.addView(button("Toggle image smoothing").apply {
            layoutParams = lp(top = 10)
            setOnClickListener { remoteView?.let { it.smooth = !it.smooth }
                toast("Smoothing ${if (remoteView?.smooth == true) "on" else "off"}") } })
    }

    private fun confirmKill() {
        AlertDialog.Builder(this)
            .setTitle("Kill session?")
            .setMessage("Immediately end the session on the host PC.")
            .setPositiveButton("Kill") { _, _ -> session?.kill(); disconnect() }
            .setNegativeButton("Cancel", null).show()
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
                statsLabel?.text = "  %.0f fps · %.0f kbps · frame %s".format(
                    fps, kbps, if (age < 0) "—" else "${age}ms ago")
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
        if (::statusLabel.isInitialized) statusLabel.text = text
    }
    override fun onConnected(sessionId: String, hostFingerprint: String) = runOnUiThread {
        showSession()
        toast("Connected · E2E encrypted · host $hostFingerprint")
    }
    override fun onFrame(jpeg: ByteArray, width: Int, height: Int, privacy: Boolean) {
        val now = System.currentTimeMillis()
        if (now - lastShownFrame < 1000 / maxOf(1, displayFpsCap)) return
        lastShownFrame = now
        remoteView?.showFrame(jpeg)
    }
    override fun onMessage(type: String, header: JSONObject) = runOnUiThread {
        when (type) {
            "file_done" -> toast("Host saved file: ${header.optString("name")}")
            "state" -> toast("Host ready · input: ${header.optString("input_backend")}")
        }
    }
    override fun onClosed(reason: String) = runOnUiThread {
        if (session != null) {
            toast("Session closed: $reason")
            session = null; inSession = false; keyboardOpen = false; showConnect()
            statusLabel.text = "Session closed: $reason"; statusLabel.setTextColor(danger)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        detectDevice()
        // Re-layout for new orientation/size; session + frames keep flowing.
        if (inSession && session != null) showSession()
        else if (!inSession) {
            val r = if (::relayField.isInitialized) relayField.text.toString() else ""
            val d = if (::deviceField.isInitialized) deviceField.text.toString() else ""
            val c = if (::codeField.isInitialized) codeField.text.toString() else ""
            showConnect()
            if (r.isNotEmpty()) relayField.setText(r)
            if (d.isNotEmpty()) deviceField.setText(d)
            if (c.isNotEmpty()) codeField.setText(c)
        }
    }

    override fun onDestroy() { session?.close(); stopStats(); super.onDestroy() }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            keyboardOpen -> closeKeyboard()
            session != null -> disconnect()
            else -> super.onBackPressed()
        }
    }
}
