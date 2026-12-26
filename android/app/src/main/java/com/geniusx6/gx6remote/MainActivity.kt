// GX6 Remote — Android controller (v1 skeleton)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey)
// SPDX-License-Identifier: MIT
//
// Free, unlimited, open-source remote desktop. No account, no session cap.
//
// STATUS: UNTESTED SKELETON. Written without an Android SDK available, so
// no APK has been built from this. See ../README.md for build steps.
//
// Design: the controller UI is the same web controller used in browsers,
// loaded in a WebView. That keeps ONE controller codebase (pairing,
// E2E crypto in JS, video decode, input mapping) instead of two.
// This activity only provides the native shell around it:
//   * WebView with JavaScript + DOM storage enabled
//   * file-chooser support (for sending files to the host)
//   * a tiny JS bridge for native bits the web layer cannot do
//   * back-button handling that stays inside the session
//
// Touch / keyboard mapping lives in the web controller; the contract is:
//   tap                -> left click at that point
//   long-press         -> right click
//   one-finger drag    -> mouse move with left button held (drag)
//   two-finger drag    -> scroll wheel
//   pinch              -> zoom the view (local only, not sent to host)
//   soft keyboard      -> {"type":"text"} / {"type":"key","vk":...}
//   hardware keyboard  -> key events forwarded with Windows VK codes
// Coordinates are always sent normalised 0..1 (see protocol in repo root).
//
// Android HOST mode (sharing this phone's screen via MediaProjection +
// AccessibilityService for input) is ROADMAP ONLY — not in this skeleton.

package com.geniusx6.gx6remote

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    companion object {
        private const val FILE_CHOOSER_REQUEST = 1001

        // Where the controller page comes from, in priority order:
        //  1. "controller_url" intent extra (deep link / testing)
        //  2. bundled asset assets/controller.html (copy the web controller
        //     build output there before packaging a release APK)
        //  3. the relay's own web page, if you self-host one
        private const val BUNDLED_CONTROLLER = "file:///android_asset/controller.html"
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep the screen awake during a remote session.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true          // controller + E2E crypto run in JS
            domStorageEnabled = true          // remember last device ID (not secrets)
            mediaPlaybackRequiresUserGesture = false
            builtInZoomControls = true        // pinch-zoom the remote screen
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
            // The controller talks wss:// to the relay; file:// page +
            // secure WebSocket is allowed. Cleartext ws:// to a LAN relay
            // needs usesCleartextTraffic in the manifest (dev only).
            allowFileAccess = true
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                // Keep everything inside the app; never bounce a session
                // out to the browser mid-connect.
                return false
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            // File picker so the web controller's <input type="file">
            // (send-a-file-to-host) works inside the WebView.
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val intent = params.createIntent()
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST)
                    true
                } catch (e: Exception) {
                    filePathCallback = null
                    false
                }
            }
        }

        webView.addJavascriptInterface(NativeBridge(), "GX6Native")

        val url = intent?.getStringExtra("controller_url") ?: BUNDLED_CONTROLLER
        webView.loadUrl(url)
    }

    /** Bridge the web controller can call as window.GX6Native.* */
    inner class NativeBridge {
        @JavascriptInterface
        fun platform(): String = "android"

        @JavascriptInterface
        fun toast(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
            }
        }

        // TODO: clipboard sync. Android 10+ only lets the foreground app
        // read the clipboard, which this is during a session, so:
        //   getClipboard() -> ClipboardManager.primaryClip text
        //   setClipboard(text)
        // Add with a user-visible toggle in the controller UI first —
        // silent clipboard access is exactly what GX6 must not do.
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FILE_CHOOSER_REQUEST) {
            val uris: Array<Uri>? = when {
                resultCode != RESULT_OK -> null
                data?.clipData != null -> Array(data.clipData!!.itemCount) { i ->
                    data.clipData!!.getItemAt(i).uri
                }
                data?.data != null -> arrayOf(data.data!!)
                else -> null
            }
            filePathCallback?.onReceiveValue(uris)
            filePathCallback = null
        }
    }

    // Hardware keyboard: let the WebView see keys first (the controller
    // forwards them as VK codes); only swallow Back for navigation.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && webView.canGoBack()) {
            webView.goBack()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()   // stop timers/rendering; session socket is JS-side
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
