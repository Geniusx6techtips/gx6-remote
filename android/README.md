# GX6 Remote — Android controller

Free, unlimited, open-source remote desktop.
Copyright (c) 2026 GeniusX6 (Adhip Pandey). MIT licence.

## Honest status: skeleton, no APK built

This was written on a machine with **no Android SDK**, so **no APK has been
built or tested** from it. It is a Kotlin WebView shell around the web
controller — the same controller used in a browser — so pairing, E2E
crypto, video decode and input mapping live in one codebase, not two.

What is here:

- `app/src/main/java/com/geniusx6/gx6remote/MainActivity.kt` — WebView
  shell: JavaScript + DOM storage, file chooser (send files to host),
  keep-screen-on, back-button handling, `window.GX6Native` JS bridge.
- `app/src/main/AndroidManifest.xml` — minimal permissions (internet only,
  effectively). No camera/mic/storage/accessibility.
- `app/src/main/assets/controller.html` — **placeholder page**, not the
  real controller. Replace it with the built web controller before a
  release build.
- Gradle files (`settings.gradle.kts`, root + `app/build.gradle.kts`,
  `gradle.properties`) — AGP 8.5.2, Kotlin 2.0.20, compile/target SDK 34,
  min SDK 26 (Android 8.0+). No library dependencies on purpose.

## Build

### Android Studio (easiest)

1. Install Android Studio (Ladybug or newer) with SDK 34.
2. **File → Open** this `android/` folder and let Gradle sync.
3. Copy the built web controller over
   `app/src/main/assets/controller.html` (optional for a first test — the
   placeholder page explains itself on screen).
4. Plug in a phone with USB debugging, or start an emulator, and press
   **Run**. For a shareable APK: **Build → Build App Bundle(s) / APK(s) →
   Build APK(s)**.

### Command line

You need JDK 17 and the Android SDK, plus a Gradle wrapper. The wrapper
jar is not vendored in this skeleton, so generate it once with any local
Gradle install (`gradle wrapper`), or just use Android Studio, which
creates it on sync. Then:

```sh
cd android
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # unsigned release APK; sign before sharing
```

Point the app at a controller page without rebuilding (dev):

```sh
adb shell am start -n com.geniusx6.gx6remote/.MainActivity \
  --es controller_url "https://your-relay.example/controller.html"
```

## Touch and keyboard mapping (web controller contract)

The mapping itself lives in the web controller; the native shell just
delivers the events. The agreed contract:

| Gesture / input | Sent to host |
| --- | --- |
| Tap | Left click at that point |
| Long-press | Right click |
| One-finger drag | Mouse move with left button held (drag) |
| Two-finger drag | Scroll wheel |
| Pinch | Zoom the local view only (nothing sent) |
| Soft keyboard | `{"type":"text",...}` / `{"type":"key","vk":...}` |
| Hardware keyboard | Key events forwarded as Windows VK codes |

Coordinates are normalised `0..1` across the host screen, same as every
other controller. Clipboard sync is a TODO in `MainActivity` and must ship
behind a visible user toggle — no silent clipboard access.

## Roadmap (not in this skeleton)

- **Android host mode** — sharing the phone's screen via `MediaProjection`
  with a foreground service, plus an `AccessibilityService` for input
  injection. That needs its own consent flow, Play-policy review
  (accessibility use is heavily scrutinised), and per-OEM testing. It is
  deliberately **not** stubbed here so nobody mistakes it for working.
- Deep-link parsing (`gx6remote://connect?...` is declared in the
  manifest, not yet handled).
- Release hardening: `usesCleartextTraffic=false` (wss only), signed
  release builds, app icon.
