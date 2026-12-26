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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int = 16): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun label(text: String, size: Float = 15f, color: Int = textCol, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun field(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).apply {
        this.hint = hint; setHintTextColor(dim); setTextColor(textCol); textSize = 16f
        background = rounded(card, 14); setPadding(dp(16), dp(14), dp(16), dp(14))
        this.inputType = inputType; setSingleLine(true)
    }
    private fun button(text: String, color: Int = card, fg: Int = textCol, onClick: () -> Unit = {}) =
        Button(this).apply {
            this.text = text; setTextColor(fg); textSize = 14f; isAllCaps = false
            background = rounded(color, 14); setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { onClick() }
        }
    private fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT,
                   top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val view = RemoteView(this).also { remoteView = it }
        view.onInput = { event -> session?.sendInput(event) }
        root.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(200, 10, 14, 24))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        top.addView(button("‹", card) { disconnect() })
        top.addView(label("  $connectedDevice", 15f, textCol, true))
        statsLabel = label("  connecting…", 12f, accent2).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        top.addView(statsLabel)
        root.addView(top, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP))

        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panelBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(235, 12, 17, 30))
            setPadding(dp(12), dp(10), dp(12), dp(10)); visibility = View.GONE
        }
        bottom.addView(panelBox)
        val barScroll = HorizontalScrollView(this).apply {
            setBackgroundColor(Color.argb(220, 10, 14, 24)); isHorizontalScrollBarEnabled = false }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        fun barBtn(text: String, color: Int = card, fn: () -> Unit) {
            bar.addView(button(text, color).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { rightMargin = dp(8) } })
            (bar.getChildAt(bar.childCount - 1) as Button).setOnClickListener { fn() }
        }
        barBtn("👆 Mode") { cycleMode() }
        barBtn("⌨ Keys") { showKeysPanel() }
        barBtn("🖱 Mouse") { showMousePanel() }
        barBtn("📋 Clipboard") { showClipboardPanel() }
        barBtn("📁 File") { pickFile() }
        barBtn("⚙ Quality") { showQualityPanel() }
        barBtn("🕶 Privacy") {
            privacyOn = !privacyOn; session?.setPrivacy(privacyOn)
            toast(if (privacyOn) "Host screen blanked" else "Host screen visible") }
        barBtn("⛔ Kill", danger) { confirmKill() }
        barBtn("Disconnect") { disconnect() }
        barScroll.addView(bar)
        bottom.addView(barScroll)
        root.addView(bottom, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM))
        setContentView(root)
        startStats()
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

    private fun showPanel(build: (LinearLayout) -> Unit) {
        val panel = panelBox ?: return
        if (panel.visibility == View.VISIBLE && panel.tag == build.hashCode()) {
            panel.visibility = View.GONE; return
        }
        panel.removeAllViews(); panel.tag = build.hashCode(); build(panel)
        panel.visibility = View.VISIBLE
    }

    private fun keyRow(parent: LinearLayout, keys: List<Pair<String, String>>) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((labelText, code) in keys) {
            row.addView(button(labelText).apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { rightMargin = dp(6); topMargin = dp(6) }
                setOnClickListener { sendKey(code) }
            })
        }
        parent.addView(row)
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

    private fun showKeysPanel(): Unit = showPanel { panel ->
        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val typeField = field("Type text to send…").apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        typeRow.addView(typeField)
        typeRow.addView(button("Send", accent, Color.WHITE) {
            val t = typeField.text.toString()
            if (t.isNotEmpty()) { session?.sendText(t); typeField.setText("") }
        }.apply { layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { leftMargin = dp(8) } })
        panel.addView(typeRow)
        // Sticky modifiers
        val modRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((labelText, code) in listOf("Ctrl" to "ControlLeft", "Alt" to "AltLeft",
                "Win" to "MetaLeft", "Shift" to "ShiftLeft")) {
            modRow.addView(button(labelText, if (code in modifiers) accent else card).apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { rightMargin = dp(6); topMargin = dp(8) }
                setOnClickListener {
                    if (code in modifiers) modifiers.remove(code) else modifiers.add(code)
                    showKeysPanelForce()
                }
            })
        }
        panel.addView(modRow)
        keyRow(panel, listOf("Esc" to "Escape", "Tab" to "Tab", "⌫" to "Backspace",
            "Enter" to "Enter", "Space" to "Space", "Del" to "Delete"))
        keyRow(panel, listOf("←" to "ArrowLeft", "↑" to "ArrowUp", "↓" to "ArrowDown",
            "→" to "ArrowRight", "Home" to "Home", "End" to "End"))
        keyRow(panel, listOf("PgUp" to "PageUp", "PgDn" to "PageDown", "F1" to "F1",
            "F5" to "F5", "F11" to "F11", "F12" to "F12"))
        panel.addView(button("Open phone keyboard", card) {
            typeField.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(typeField, InputMethodManager.SHOW_IMPLICIT)
        }.apply { layoutParams = lp(top = 10) })
    }
    private fun showKeysPanelForce() { panelBox?.visibility = View.GONE; showKeysPanel() }

    private fun showMousePanel(): Unit = showPanel { panel ->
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

    private fun showClipboardPanel(): Unit = showPanel { panel ->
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

    private fun showQualityPanel(): Unit = showPanel { panel ->
        panel.addView(label("Display quality (host fps/resolution set on PC)", 14f, textCol, true))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((labelText, fps) in listOf("Smooth 30" to 30, "Balanced 15" to 15, "Data saver 8" to 8)) {
            row.addView(button(labelText, if (displayFpsCap == fps) accent else card).apply {
                layoutParams = LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { rightMargin = dp(6); topMargin = dp(8) }
                setOnClickListener { displayFpsCap = fps; panelBox?.visibility = View.GONE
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
            session = null; showConnect()
            statusLabel.text = "Session closed: $reason"; statusLabel.setTextColor(danger)
        }
    }

    override fun onDestroy() { session?.close(); stopStats(); super.onDestroy() }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (session != null) disconnect() else super.onBackPressed()
    }
}
