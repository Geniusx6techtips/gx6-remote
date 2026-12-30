# Changelog

Created by GeniusX6 (Adhip Pandey).

All notable changes to Reach GX6 are documented here. The format is
based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and
the project aims to follow [Semantic Versioning](https://semver.org/)
once v1.0.0 is released. Until then, 0.x releases may change the wire
protocol between versions; the changelog will say so when they do.

Reach GX6 is completely free and unlimited at every version: no tiers,
no device/session limits, no account, no commercial-use detection.
A changelog entry will never announce a paywall.

## [1.7.0] — 2026-12-30

**Same app, new name: Reach GX6** (was GX6 Remote). Display name only — same icon, Android package, signing key, GitHub repo and updater asset file names, so existing installs update in place and keep settings, recents and pairing.

Professional polish release: light + dark GX design system on Android
and the PC host web controller, a tidy Settings screen, one-time tips,
and clearer loading/empty/error/offline states. No protocol, crypto,
pairing or updater changes — same free, unlimited Reach GX6.

### Changed
- **Renamed to Reach GX6** everywhere it is displayed: Android app label and titles, PC host/CLI and web controller, README, What's new, release notes and the F-Droid title. Package (`com.geniusx6.gx6remote`), signer, repo (`Geniusx6techtips/gx6-remote`), command (`gx6-remote`), data folder and updater asset names (`gx6-remote-v1.7-release.apk`, `gx6-remote_1.7.0_all.deb`) are unchanged. Entries below 1.7 keep the old name they shipped under.
- **Light + dark themes (Android):** Appearance follows the phone's
  system setting by default, or pick System / Light / Dark in the new
  Settings screen (top-right sliders icon, also in Help/About). One GX
  design system in both themes — same bars, cards, buttons, type and
  spacing, AA contrast (≥ 4.5:1) in both palettes, 48dp touch targets.
  The remote picture always stays on a dark letterbox so it is never
  washed out. Splash/status/navigation bars follow the theme.
- **Settings / About / licences tidied:** one Settings screen for
  Appearance, tips, Check for updates, What's new, About and
  Open-source licences; Help and About link into the same screens.
- **One-time dismissible tips:** a tip card on the connect screen and
  the session screen with **Got it** (never again) / **Show next time**
  (this launch only). Settings → "Show tips again" brings them back.
- **Loading / empty / error / offline states:** connecting disables the
  form with a spinner banner; banners are dismissible and theme-aware;
  the empty Recent devices state stays; a clear offline message shows
  on the connect screen and blocks Connect until the phone is back
  online (saved PCs are untouched).
- **Motion + accessibility:** subtle fade/slide/press/dismiss animation
  throughout, all of it honouring the phone's animator-scale
  (reduced-motion) setting; headings, content descriptions, live-region
  banners/tips and 48dp targets audited across bars/cards/buttons.
- **PC host web controller, same polish:** GX tokens replace the old
  blue styling — light/dark (system by default, Appearance button
  remembers System/Light/Dark), cards, 48px targets, focus rings,
  aria-live status with loading/error/success/offline kinds, a
  "Waiting for screen…" empty state, the same Got it / Show next time
  tip, and tidy Settings/About/licences sections. Crypto, protocol and
  session behaviour are unchanged.

### Notes
- Android 1.7 (versionCode 8), host/CLI 1.7.0. Updates keep settings,
  recents and pairing exactly as before. Credit: GeniusX6
  (Adhip Pandey). Independent, unofficial app — see README disclaimer.

## [1.6.0] — 2026-12-29

### Added
- **In-app updater (Android), same pattern as GX6 Find:** the app
  checks GitHub Releases in the background on launch (at most every
  6 hours, silent unless a newer version exists) and **never blocks
  or interrupts a remote session** — a prompt found while connected
  is held until you disconnect. The prompt shows the new version and
  a changelog summary from the release notes, with **Download &
  install** / **Later**; Android then asks you to tap Install once
  (sideloaded apps cannot install silently). Manual check any time:
  Help → **Check for updates** (shows your current version), also in
  About. Offline / GitHub rate-limit / already-latest are handled
  plainly. Only the `gx6-remote-vX.Y-release.apk` asset is ever
  offered — releases also carry .deb/.exe/.ps1 assets and the updater
  will never offer the wrong platform's installer. No new
  third-party libraries (the Kotlin standard library bundled in
  the APK is listed in THIRD-PARTY-LICENSES.md).
- **What's new / changelog in-app:** Help → What's new (bundled
  changelog + link to full GitHub releases), also in About. The
  version shown in the footer/About is now read from the installed
  package.
- **PC host/CLI update check:** `gx6-remote check-update` and
  `gx6-remote --version`; host/relay startup prints a throttled
  (once per 24h) notice with changelog summary and a link to the
  release/installer when a newer version exists. Notify + link only —
  nothing is ever downloaded or installed silently. Opt out with
  `GX6_REMOTE_NO_UPDATE_CHECK=1`. Host version unified with the app
  and release tag (1.6.0).
- **RELEASING.md:** exact repeatable publish steps (bump, changelog,
  build, verify signer, checksum, push, GitHub release tag/assets)
  so every update + changelog publishes the same way.
- **New GX6 family icon.** Same app, same settings — updates keep
  working. GX6 Remote by GeniusX6 (Adhip Pandey) is an independent,
  unofficial app, not affiliated with, endorsed by, or sponsored by
  Apple, Google, Samsung, Microsoft, or the Home Assistant project;
  product names are used only to describe compatibility. The
  standard disclaimer is now in the README, release notes and the
  in-app Help/About screens, with an Open-source licences entry
  (Kotlin standard library, Apache-2.0) in Help/About and
  THIRD-PARTY-LICENSES.md in the repo. The old third-party demo
  artwork was removed and replaced with an original synthetic
  illustration (`demo/pc-frame.png`).

## [1.5.0] — 2026-12-27

### Changed
- Android UI polish to professional standard (native Kotlin Views, no
  third-party libraries beyond the Kotlin standard library, no protocol/keyboard/device-detect change): design
  tokens (`ui/DesignTokens.kt` — GX brand red/green/black sampled from
  the avatar, 4dp spacing, radius, type, elevation, motion) applied
  everywhere. Connect screen: hero logo ring, brand title, trust chips,
  card with labelled icon inputs + focus/error states, primary Connect
  button with connecting state, status banner (loading/info/error),
  device card, recent devices with one-tap use/remove and an empty
  state, help menu (outside-home / pairing / about dialogs).
- Session HUD: glass top/bottom bars, live stats chips (fps · kbps ·
  frame age), icon+label tab bar with active states, floating keyboard
  button, waiting-for-screen loading card, slide-up panels (special
  keys, mouse, clipboard, quality with segmented fps + smoothing
  switch), styled kill confirmation.
- Accessibility + motion: 48dp touch targets, AA contrast throughout
  (white on brand red 4.7:1, secondary text ≥6.9:1), content
  descriptions, live-region status, heading semantics, subtle
  fade/slide entrances and button-press feedback, consistent dark
  theme (splash, dialogs, status/nav bars).

## [1.4.0] — 2026-12-27

### Fixed
- Typing accuracy (unlock passwords failed): host uinput typing now uses
  human-like timing — 8ms shift settle, 15ms key hold, 8ms inter-key gap
  (was zero-hold press+release with shift in the same frame, dropped by
  lock screens/compositors). Shift held across shifted runs, all input
  serialised under one lock with write-all semantics, minimum hold for
  special keys/backspace, caps-lock state tracked from kernel LED events
  so letter case stays exact. Full printable-ASCII round-trip tests.
- Android: composing text is buffered and only committed text is sent,
  exactly once — autocorrect/swipe replacement can no longer fire
  backspace storms at the PC. Suggestions/autocorrect remain disabled.
- Android release signing: proper release keystore (private, gitignored,
  backed up offline by owner), release-signed APK, SIGNING.md guide with
  Play Console internal-testing + F-Droid paths. Sideloads may still
  show Play Protect until Play/F-Droid distribution.

## [1.3.0] — 2026-12-27

### Fixed / Added
- Android keyboard is now the phone's native keyboard, live: tap ⌨ (or
  the floating ⌨ on the display) and type — every keystroke goes to the
  PC immediately. Empty type box + Send button removed. Composing,
  swipe-typing and autocorrect replacement are diffed into minimal PC
  operations; backspace/enter/space/tab handled; suggestions/autocorrect
  disabled at the IME level so passwords/code arrive exactly as typed.
  Slim special-keys bar (Ctrl/Alt/Win/Shift/Esc/Tab/arrows/F-keys) sits
  above the IME, display resizes above it, landscape + device
  auto-layout kept, typing indicator + haptic tap.
- Host fix: Linux uinput sink now types text events via a US-layout
  evdev map (previously ignored, so phone typing never reached a
  Wayland/uinput host). No protocol change; old controllers keep working.

## [1.2.0] — 2026-12-27

### Fixed / Added
- Android keyboard UX: compact collapsible panel, session video resizes
  above keyboard (not covered), smaller scrollable special-keys rows,
  hide/show toggle, landscape optimisation + rotate button, pinch-zoom
  focal pan / two-finger pan / double-tap / cursor-follow.
- Android device auto-detect (model, px/dpi/aspect, refresh Hz, foldable
  hinge, orientation) driving layout, keyboard size, touch targets,
  video scaling and fps cap; detected device shown in connect + quality.
- Outside-home connection: in-app help + deploy/ guides and configs
  (Cloudflare Tunnel free pick, Tailscale, free-VPS relay with
  Caddy/nginx TLS, port-forward warning), QR/deep-link connect,
  Python host/controller wss:// TLS client, Android wss SNI/hostname
  verification. E2E unchanged; relay/tunnel forwards ciphertext only.

## [Unreleased]

### Added

- Project documentation: README (manifesto, status, install
  quickstart, comparison, roadmap, licence decision), ARCHITECTURE,
  SECURITY, CONTRIBUTING, MIT LICENSE, and this changelog.
- v1 secure-core design: end-to-end encryption (ephemeral X25519 +
  ChaCha20-Poly1305), QR/short-code pairing with host-key pinning,
  attended approval by default, per-controller unattended opt-in,
  anti-scam cooling-off/banner/kill switch, and a hash-chained local
  audit log. See SECURITY.md for the design and its honest limits.
- Self-hostable relay design: forwards ciphertext only, holds no
  session keys, free to run for unlimited devices and sessions.

### Notes

- v1 integration is in progress. The README Status table is the source
  of truth for what is verified working versus skeleton/roadmap.
  Windows, Android, Wayland portal capture, HDR/AV1, audio, clipboard,
  and file transfer are **not** v1 features.
- v1 video is JPEG frames over WebSocket; WebRTC transport and
  hardware codecs are the v2 target.
- v1 builds are unsigned; signed releases are on the roadmap.

## [0.1.0] — Unreleased (initial v1 core)

First public milestone once integration verification completes.
Entries below describe the intended scope of that milestone and will be
corrected to match what actually ships.

### Added

- Linux (X11) host: screen capture, mouse/keyboard injection, pairing
  QR/short code, approval prompt, persistent session banner, one-key
  kill switch.
- Desktop controller: paired-host list with pinned keys, frame display,
  absolute pointer, scancode keyboard plus Unicode text channel.
- Relay: rendezvous by pairing identifier, ciphertext forwarding,
  self-hostable with no artificial limits.
- Direct/LAN connections using the same encrypted protocol.
- Local audit log with hash-chained entries on the host.

### Known limitations

- JPEG frames over WebSocket: high bandwidth, not suitable for gaming
  or video work.
- No Wayland (PipeWire/xdg-desktop-portal) capture yet.
- Windows host and Android controller/host are skeletons only.
- No audio, clipboard sync, or file transfer yet.
- Unsigned builds; no external security audit yet.

[Unreleased]: https://github.com/YOUR-GITHUB-USER/gx6-remote/compare/HEAD
