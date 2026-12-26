# GX6 Remote — Android controller

Completely free, unlimited, open-source remote desktop.
Copyright (c) 2026 GeniusX6 (Adhip Pandey). MIT licence.

## Status: native app v1.3 built ✅ (debug APK, sideload)

Polished native Kotlin app — no WebView. Dark GX theme, GX logo icon +
splash, built and signed (debug key) as
`app/build/outputs/apk/debug/app-debug.apk` v1.3 (~1.1MB, min Android 8.0).

**Features**

- Connect screen: relay + device ID + 6-digit pairing code, recent devices
- Full-screen session canvas, pinch zoom, cursor marker
- Touch modes: **Direct** (tap/drag/long-press right-click),
  **Trackpad** (relative cursor), **Scroll** (swipe + two-finger scroll)
- **Native phone keyboard, live typing**: tap ⌨ Keys (or the floating
  ⌨ on the display) and your real phone keyboard opens — type and it
  lands on the PC keystroke by keystroke. No text box, no Send button.
  Composing/swipe/autocorrect diffed live, backspace/enter/space exact,
  suggestions disabled for passwords/code. Slim special-keys bar above
  the keyboard (sticky Ctrl/Alt/Win/Shift, Esc/Tab/arrows/F-keys),
  video resizes *above* it (never covered), landscape-optimised,
  ⟳ Rotate for a bigger PC display
- **Device auto-detect**: model, resolution/dpi/aspect, refresh rate,
  foldable hinge posture, orientation → auto layout, keyboard size,
  touch targets, video scaling and fps cap. Shown on the connect
  screen and in ⚙ Quality. Profiles unit-tested (S26 Ultra class,
  small phone, tablet, foldable open/closed)
- Pinch zoom around your fingers, two-finger pan when zoomed (scroll
  at 1x), double-tap zoom, cursor-follow panning
- **🌍 Outside-home help screen**: Cloudflare Tunnel (free pick),
  Tailscale, free-VPS relay, port-forward warning — see ../deploy/
- Mouse panel: left/middle/right, scroll, reset zoom
- Clipboard send, file send (SHA-256 verified by host), privacy blank,
  kill switch, disconnect
- Quality: display fps cap (30/15/8), image smoothing
- Live stats: fps · kbps · frame age
- E2E crypto native Kotlin: X25519 + HKDF + ChaCha20-Poly1305,
  byte-identical to the Python host (parity tests in `app/src/test/`)
- Deep link: `gx6remote://connect?device=GX6-XXXX-XXXX&relay=ws://host:8765`

**Install (sideload)**

1. Copy `app-debug.apk` to the phone.
2. Tap it → allow "install unknown apps" for your file manager/browser.
3. Open **GX6 Remote**, enter relay (e.g. `ws://192.168.1.10:8765` on
   your WiFi, or your Tailscale relay), device ID and pairing code from
   the PC host, tap **Connect**, approve on the PC.

Debug-signed: fine for sideloading/testing, not Play Store. Release
signing + store listing are future work. Android **host** mode
(MediaProjection) is roadmap, not in this app.

## Build

No Android Studio needed:

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk   # platform 34 + build-tools 34
export KOTLINC=/path/to/kotlinc/bin/kotlinc
export KOTLIN_STDLIB=/path/to/kotlinc/lib/kotlin-stdlib.jar
./build-apk.sh   # -> app/build/outputs/apk/debug/app-debug.apk
```

Or open this folder in Android Studio (AGP 8.5.2, Kotlin 2.0.20,
compile/target SDK 34, min SDK 26, zero library dependencies) and Run.

Crypto parity tests (JVM):

```sh
kotlinc app/src/main/java/com/geniusx6/gx6remote/crypto/GxCrypto.kt \
  app/src/test/java/com/geniusx6/gx6remote/CryptoTest.kt \
  -include-runtime -d /tmp/test.jar && java -jar /tmp/test.jar
```
