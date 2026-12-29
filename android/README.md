# GX6 Remote — Android controller

Completely free, unlimited, open-source remote desktop.
Copyright (c) 2026 GeniusX6 (Adhip Pandey). MIT licence.

## Status: native app v1.6 (versionCode 7), release-signed APK ✅

Polished native Kotlin app — no WebView, no third-party library dependencies (Kotlin standard library only, Apache-2.0 — see THIRD-PARTY-LICENSES.md).
GX design-token UI (brand red/green/black sampled from the GX avatar):
hero connect screen, glass session HUD, stats chips, slide-up panels,
48dp touch targets, AA contrast, content descriptions, subtle
fade/slide/press motion, consistent dark theme. Min Android 8.0
(API 26), target SDK 34.

Release APK: `app/build/outputs/apk/release/gx6-remote-v1.6-release.apk`
(release-signed — see [SIGNING.md](SIGNING.md); the keystore is private
and never committed). A debug-signed build is also produced at
`app/build/outputs/apk/debug/app-debug.apk` for development.

**Design system**

- `app/src/main/java/com/geniusx6/gx6remote/ui/DesignTokens.kt` —
  single source of truth: colours (with verified WCAG contrast),
  4dp spacing, radius, typography, elevation, sizes, motion.
- `ui/GxUi.kt` — builders on the tokens (surfaces, glass bars, pills,
  tinted vector icons, press/entrance animation, accessibility helpers).
- `res/drawable/ic_*.xml` — 30 hand-drawn 24dp stroke icons, tinted
  from the tokens at runtime. `res/values/colors.xml` mirrors the
  tokens the theme/splash need before Kotlin runs.

**Features**

- Connect screen: hero logo, trust chips, card with labelled icon
  inputs (relay + device ID + 6-digit pairing code, focus/error
  states), connecting state + status banner, recent devices
  (one-tap use/remove, empty state), help menu
- Session HUD: glass top/bottom bars, device + E2E indicator, live
  stats chips (fps · kbps · frame age), icon tab bar with active
  states, floating keyboard button, waiting-for-screen loading card
- Full-screen session canvas, pinch zoom, brand cursor marker
- Touch modes: **Direct** (tap/drag/long-press right-click),
  **Trackpad** (relative cursor), **Scroll** (swipe + two-finger scroll)
- **Native phone keyboard, live typing**: tap Keys (or the floating
  keyboard button on the display) and your real phone keyboard opens —
  type and it lands on the PC keystroke by keystroke. No text box, no
  Send button. Composing buffered, only committed text sent exactly
  once, suggestions/autocorrect disabled for passwords/code. Slim
  special-keys bar above the keyboard (sticky Ctrl/Alt/Win/Shift,
  Esc/Tab/arrows/F-keys), video resizes *above* it (never covered),
  landscape-optimised, Rotate for a bigger PC display
- **Device auto-detect**: model, resolution/dpi/aspect, refresh rate,
  foldable hinge posture, orientation → auto layout, keyboard size,
  touch targets, video scaling and fps cap. Shown on the connect
  screen and in Quality. Profiles unit-tested (S26 Ultra class,
  small phone, tablet, foldable open/closed)
- Pinch zoom around your fingers, two-finger pan when zoomed (scroll
  at 1x), double-tap zoom, cursor-follow panning
- **Outside-home help**: Cloudflare Tunnel (free pick), Tailscale,
  free-VPS relay, port-forward warning — see ../deploy/
- Mouse panel, clipboard send, file send (SHA-256 verified by host),
  privacy blank, kill switch, disconnect
- Quality: segmented fps cap (30/15/8), image-smoothing switch
- E2E crypto native Kotlin: X25519 + HKDF + ChaCha20-Poly1305,
  byte-identical to the Python host (parity tests in `app/src/test/`)
- **In-app updater (v1.6)**: background GitHub Releases check on
  launch (throttled 6h, silent, never during a session — held until
  disconnect), prompt with changelog summary + Download & install /
  Later, manual **Help → Check for updates**, **Help → What's new**
  bundled changelog. Only the `gx6-remote-vX.Y-release.apk` asset is
  ever offered. See ../RELEASING.md for the publish flow
- Deep link: `gx6remote://connect?device=GX6-XXXX-XXXX&relay=ws://host:8765`

**Install (sideload)**

1. Copy `gx6-remote-v1.6-release.apk` to the phone.
2. Tap it → allow "install unknown apps" for your file manager/browser.
   Play Protect may still warn on a direct APK install — verify the
   published SHA-256 first (see [SIGNING.md](SIGNING.md)).
3. Open **GX6 Remote**, enter relay (e.g. `ws://<relay-host>:8765` on
   your WiFi, or your Tailscale relay), device ID and pairing code from
   the PC host, tap **Connect**, approve on the PC.

Android **host** mode (MediaProjection) is roadmap, not in this app.

## Build

No Android Studio needed:

```sh
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk   # platform 34 + build-tools 34
export KOTLINC=/path/to/kotlinc/bin/kotlinc
./build-apk.sh
# -> app/build/outputs/apk/debug/app-debug.apk          (always)
# -> app/build/outputs/apk/release/gx6-remote-v1.6-release.apk
#    (only when the private release-keystore/ is present)
```

Or open this folder in Android Studio (AGP 8.5.2, Kotlin 2.0.20,
compile/target SDK 34, min SDK 26, no third-party library dependencies (Kotlin standard library only, Apache-2.0 — see THIRD-PARTY-LICENSES.md)) and Run.

Unit tests (plain JVM, no Android):

```sh
kotlinc app/src/main/java/com/geniusx6/gx6remote/crypto/GxCrypto.kt \
  app/src/test/java/com/geniusx6/gx6remote/CryptoTest.kt \
  -include-runtime -d /tmp/test.jar && java -jar /tmp/test.jar
kotlinc app/src/main/java/com/geniusx6/gx6remote/device/DeviceProfile.kt \
  app/src/test/java/com/geniusx6/gx6remote/DeviceProfileTest.kt \
  -include-runtime -d /tmp/test2.jar && java -jar /tmp/test2.jar
kotlinc app/src/main/java/com/geniusx6/gx6remote/input/TextDiffer.kt \
  app/src/test/java/com/geniusx6/gx6remote/TextDifferTest.kt \
  -include-runtime -d /tmp/test3.jar && java -jar /tmp/test3.jar
```
