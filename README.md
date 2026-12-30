# Reach GX6

<img src="assets/icon.png" alt="Reach GX6 icon" width="128">

**Created by GeniusX6 (Adhip Pandey)**

> **Same app, new name: Reach GX6** (was GX6 Remote, renamed in v1.7). Same icon, same package, same signing key, same repo and same update files — existing installs update in place and keep their settings, recent PCs and pairing.

> Reach GX6 by GeniusX6 (Adhip Pandey) is an independent, unofficial app. It is not affiliated with, endorsed by, or sponsored by Apple, Google, Samsung, Microsoft, or the Home Assistant project, or by any other product named in this document. All product and company names are trademarks of their respective owners and are used only to describe compatibility.

> **Completely free. Completely unlimited. Forever.**
>
> No tiers. No device limits. No session limits. No time limits.
> No account. No sign-up. No commercial-use detection.
> No "free for personal use" trap. Use it at home, use it at work,
> use it for your business, use it for a thousand machines.
> Self-host the relay for free, or connect directly.
> The code is open source under the MIT licence — read it, fork it, ship it.

Reach GX6 is an open-source remote desktop: see and control another
computer's screen, mouse, and keyboard, with end-to-end encryption and a
relay that cannot read your session.

## The manifesto

Remote desktop became a rent-extraction business. The pattern is familiar:

- "Free" that means *personal use only* — until an algorithm decides your
  home office, your second monitor, or helping your mum too often looks
  "commercial", and your session gets cut to a few minutes.
- Features that cost nothing to unlock — an address book, two-factor
  authentication, an audit log, a privacy screen, more than N devices —
  locked behind a subscription.
- Accounts you never wanted, telemetry you cannot audit because the client
  is closed source, and a relay you must trust because you cannot run your own.
- Open-source editions where the *server* features that matter (SSO, 2FA,
  audit, console) are the paid part.

Reach GX6 rejects all of that, permanently, as a design rule — not a
promotional period:

1. **No artificial limits in the software.** Devices, sessions, session
   length, monitors, and features are not metered. The only limits are
   physical ones: your network, your hardware, and the bandwidth of
   whatever relay *you* choose to run. If you self-host, nobody can
   throttle, expire, or revoke you.
2. **No account, ever required.** Identity is a cryptographic key pair on
   your device. Pairing is a QR code or short code you compare yourself.
   An optional directory/address-book sync may come later; it will never
   be required to connect.
3. **No commercial-use detection.** There is no heuristic watching how you
   use it, because there is nothing to sell you. Commercial use is
   explicitly allowed under the MIT licence.
4. **Everything open.** Client, host agent, and relay are all in this repo
   under the same licence. There is no "Pro server" with the security
   features removed from the free one.
5. **The relay is untrusted by design.** Sessions are end-to-end encrypted
   (X25519 + ChaCha20-Poly1305). A relay — ours, yours, anyone's — forwards
   ciphertext. It cannot read your screen, inject input, or impersonate a
   paired host. See [SECURITY.md](SECURITY.md).
6. **Anti-scam by default.** Remote tools are a favourite weapon of
   tech-support scammers. Reach GX6 has no unauthenticated
   "read me your ID and password" flow, shows a persistent banner on the
   host while someone is connected, makes the kill switch one keypress,
   and puts a cooling-off delay in front of brand-new controllers.
   See [SECURITY.md](SECURITY.md).

If a future change would break any of these six rules, it does not ship.
That is the whole business model: there isn't one.

## Status — read this before you rely on it

Reach GX6 v1 is a **secure core**, not yet a polished product. This
section is deliberately honest. Rows marked "verified" passed the
loopback integration tests and demo in this repo (36 tests, 27 Dec 2026);
anything else is skeleton or roadmap, not a promise.

| Area | v1 intent | Status |
|---|---|---|
| End-to-end encryption (X25519 + ChaCha20-Poly1305) | Core of the protocol | **Verified** — RFC vectors, JS/Python parity |
| Pairing (short code; QR roadmap), host approval prompt | Core of the protocol | **Verified** — expiry, rate-limit, approval |
| Relay (self-hostable, forwards ciphertext only) | Core component | **Verified** loopback/LAN; `wss://` via Cloudflare Tunnel/Caddy/nginx — see [deploy/](deploy/README.md) |
| Direct / LAN connection | Via relay on LAN | **Verified** loopback/LAN relay; P2P NAT traversal roadmap |
| Linux host (X11) — capture + input | Primary v1 host | **Capture verified** (Xvfb x11grab); uinput/xdotool input code-complete, untested on real desktop |
| Web controller (view + mouse/keyboard, phone + desktop browser) | Primary v1 controller | **Verified** protocol/crypto; browser UI not yet live-tested |
| Video | JPEG frames over WebSocket (simple, correct, not fast) | v1 design; see limits below |
| Anti-scam banner, kill switch, cooling-off | Core safety UX | **Verified** in tests/demo |
| Audit log (tamper-evident hash chain) | Local, on the host + relay | **Verified** incl. tamper detection |
| Windows host | Skeleton only | **Skeleton / roadmap — not usable yet** |
| Android controller | Native Kotlin app v1.7, release-signed APK (GX design-system UI in light + dark, Settings/appearance, one-time tips, loading/empty/error/offline states, native phone keyboard with live typing, device auto-layout, touch modes, clipboard/files, stats, in-app updater + What's new) | **Working controller — sideload APK; host mode roadmap** |
| Wayland host (PipeWire + xdg-desktop-portal) | Planned | **Roadmap — no portal capture yet** |
| Hardware video (H.264/AV1), HDR, 4:4:4, 120 Hz | Planned | **Roadmap — not in v1** |
| Clipboard (controller→host) + file transfer (SHA-256) | v1 | **Verified** in demo; audio roadmap |
| Updates | In-app updater (Android) + host update notice, from GitHub Releases | **Working v1.7** — Android downloads the release-signed APK in-app (Android asks you to tap Install once; never during a session); host/CLI notifies + links, never installs silently. Signed installers still roadmap |

Known v1 limits, plainly:

- **JPEG frames over WebSocket** are simple and portable, but they use
  more bandwidth and add more latency than a real video codec. Fine for
  support and admin work; not for gaming or video editing. The transport
  is designed to be replaced (WebRTC, then optionally QUIC) without
  changing the security model — see [ARCHITECTURE.md](ARCHITECTURE.md).
- **No Wayland portal capture yet.** On Wayland desktops, capture and
  input must go through PipeWire and the xdg-desktop-portal with user
  consent; v1 does not implement that path. X11 is the v1 Linux target.
- **Unsigned builds.** Until release signing is in place, your OS may
  warn about the binaries, and you should verify downloads against the
  published checksums and build from source if in doubt.
- **No external security audit yet.** The design follows standard
  practice and the code is open for review, but "open" is not the same
  as "audited". See the threat model in [SECURITY.md](SECURITY.md).

## Download & updates

Releases are published on GitHub — same flow for every GX6 app:
**https://github.com/Geniusx6techtips/gx6-remote/releases/latest**

- **Android:** download `gx6-remote-vX.Y-release.apk` (release-signed),
  verify it against `SHA256SUMS.txt` on the release, and sideload it.
  From v1.6 the app updates itself: it checks GitHub Releases in the
  background on launch (at most every 6 hours, never during a remote
  session) and offers **Download & install / Later** with the
  changelog summary; Android then asks you to tap Install once.
  Manual check any time: **Help → Check for updates**; changelog:
  **Help → What's new**.
- **Linux host:** `gx6-remote_X.Y.0_all.deb` on the release, or
  `./install.sh` from a checkout. `gx6-remote check-update` checks
  for a newer release and links the installer; host/relay startup
  prints the same notice at most once a day
  (`GX6_REMOTE_NO_UPDATE_CHECK=1` turns it off). The host never
  downloads or installs anything silently.
- **Windows:** `install.ps1` from a checkout (untested on real
  Windows — review before use); `gx6-remote check-update` works the
  same way once installed.

Publishing a new version (bump, changelog, build, checksum, push,
release tag/assets) is documented step-by-step in
[RELEASING.md](RELEASING.md).

## Install (quickstart)

> The commands below are **placeholders** that match the `install.sh`
> (Linux/macOS) and `install.ps1` (Windows) scripts at the root of this
> repository. Replace `YOUR-GITHUB-USER` with the account hosting the
> release you trust. Always read an install script before piping it into
> a shell — including ours.

### Linux / macOS

From a checkout (the supported route until releases exist):

```sh
git clone https://github.com/YOUR-GITHUB-USER/gx6-remote.git
cd gx6-remote
./install.sh
```

One-liner placeholder, once a release tarball is published — the
installer deliberately does not hard-code a guessed download address,
so the tarball URL is passed in:

```sh
GX6_REMOTE_TARBALL_URL=https://example.com/gx6-remote.tar.gz \
  sh -c "$(curl -fsSL https://raw.githubusercontent.com/YOUR-GITHUB-USER/gx6-remote/main/install.sh)"
```

The installer is user-space only (no sudo): it installs into
`~/.local/share/gx6-remote` with a `gx6-remote` launcher in
`~/.local/bin`, and is safe to re-run.

### Windows (PowerShell)

From a checkout:

```powershell
git clone https://github.com/YOUR-GITHUB-USER/gx6-remote.git
cd gx6-remote
powershell -ExecutionPolicy Bypass -File .\install.ps1
```

Placeholder, once a release zip is published:

```powershell
$env:GX6_REMOTE_ZIP_URL = "https://example.com/gx6-remote.zip"
irm https://raw.githubusercontent.com/YOUR-GITHUB-USER/gx6-remote/main/install.ps1 -OutFile install.ps1
notepad install.ps1   # inspect first
.\install.ps1
```

The Windows installer is user-space only (no admin rights), installs
into `%LOCALAPPDATA%\GX6Remote`, and is safe to re-run. It is currently
**untested on a real Windows machine** — review it before use.

### Self-host the relay (free, unlimited)

The relay is a small standalone component in this repo. Run it on any
box you control — a VPS, a home server, a Raspberry Pi — and point both
ends at it. It only ever forwards encrypted traffic, so it does not need
to be trusted with your screen contents, only to be available. Exact
command-line flags are being finalised during integration and will be
documented with the relay component; conceptually you start the relay
on a port you choose, then give host and controller its address, e.g.
`wss://relay.example.com:8443` with your own hostname substituted. Put the relay behind
TLS (or a reverse proxy that terminates TLS) if it is reachable from the
internet — not because the session needs it (sessions are already
end-to-end encrypted), but to protect connection metadata and to stop
trivial abuse of the relay itself.

### Build from source

Clone the repo and follow the build instructions for the component you
want. Building from source is always supported and is the recommended
route until signed releases exist.

## Connect from outside home

Phone outside, PC at home — four secure ways, cheapest first. Full
step-by-step + config examples in [deploy/README.md](deploy/README.md).
The session stays end-to-end encrypted in every option; any relay or
tunnel only forwards ciphertext.

1. **★ Cloudflare Tunnel (free, no port-forward, no account for quick
   tunnel):** on the PC `cloudflared tunnel --url http://localhost:8876`,
   then in the app use relay `wss://xxxx.trycloudflare.com` with the same
   device ID + code. Permanent address with a free account + your domain.
2. **Tailscale (free personal):** Tailscale on PC + phone, relay
   `ws://100.x.x.x:8876`. Nothing public.
3. **Self-host relay on a free VPS** behind Caddy/nginx TLS; host and
   phone both use `wss://relay.yourdomain.com`, host connects out.
4. **Port-forward — last resort, not recommended:** exposes the relay to
   internet scans; never `--approve-all` that way. Prefer 1–3.

The host prints a QR-able `gx6remote://connect?...` deep link (pairing
code deliberately not included).

## How a session works (30-second version)

1. The host shows a pairing QR code / short code. The controller scans
   or types it. Both sides derive the same short authentication string;
   you confirm they match. That pins the host's identity key — no
   account, no central directory to trust.
2. Every session negotiates fresh ephemeral X25519 keys, so compromising
   one session key does not decrypt past or future sessions.
3. The host sees an approval prompt naming the controller, unless that
   controller was previously paired *and* unattended access was
   explicitly enabled for it.
4. Screen frames and input flow as ChaCha20-Poly1305 ciphertext, either
   directly or through a relay that cannot decrypt them.
5. While connected, the host shows a persistent banner. One keypress
   kills the session. Every connect/disconnect is written to a local,
   hash-chained audit log.

Details: [ARCHITECTURE.md](ARCHITECTURE.md) ·
[SECURITY.md](SECURITY.md)

## How Reach GX6 compares

Qualitative comparison based on public documentation and reviews as of
late December 2026. Features and terms change; check each vendor's own
pages for current details. No prices are quoted here because published
prices for several of these products conflict across regions and
promotions — the point is the *model*, not this month's number.

| Product | What it does well | The gap Reach GX6 aims at |
|---|---|---|
| **RustDesk** | Open-source client + self-hostable ID/relay servers; the closest incumbent in spirit | Address book, console, 2FA/OIDC/LDAP and audit are in the paid Server Pro; public relay has required account login; Wayland support still rough. GX6: those features are in the free code or on the free roadmap, no account anywhere. |
| **AnyDesk** | Very fast proprietary codec, tiny portable client, good on weak links | Closed source; free tier is personal-only with commercial-use enforcement; self-hosting only at the top tier. GX6: open, self-host free, commercial use allowed. |
| **TeamViewer** | Broadest enterprise/MSP feature set, multi-monitor, recording, browser client | Closed source; free is personal-only with detection and session cut-offs; no self-host. GX6: no detection, no cut-offs, self-host. |
| **Parsec** | Low-latency gaming/creative streaming, good controller feel | Closed; free/Warp are non-commercial; 4:4:4, pen pressure, privacy mode and multi-monitor are paid; no self-host; Linux host weak. GX6: those are roadmap features in the free code — but Parsec's latency today is far ahead of GX6 v1's JPEG frames. |
| **Sunshine / Moonlight** | Best open-source video pipeline: hardware H.264/HEVC/AV1, HDR, high refresh | Built for game streaming on a LAN/VPN: no relay/NAT service, weak support workflow (approval, audit, file/clipboard). GX6: support-grade pairing/approval/audit first, Sunshine-class video as the v2+ target. |
| **MeshCentral** | Fully open fleet console: RBAC, 2FA/FIDO, recording, consent prompts, all in the free code | Browser-based desktop is functional rather than fast; you run and maintain the whole server; feel/latency not its focus. GX6: native controller + modern video roadmap, with MeshCentral-style governance in the open code. |

RustDesk, AnyDesk, TeamViewer, Parsec, Sunshine, Moonlight and MeshCentral are trademarks of their respective owners. Reach GX6 is an independent app and is not affiliated with, endorsed by, or sponsored by any of them; the names above are used only to identify the products being compared.

Honest summary: today, every product above is more mature than GX6
Remote v1. GX6's bet is that "completely free, completely unlimited, no
account, no detection, relay cannot decrypt, anti-scam by default" is a
combination none of them offer — and that starting from a small,
auditable, secure core is how you get there without recreating the
paywall later.

## Roadmap

Roadmap items are intentions, not promises or dates. Order may change
based on what integration testing and early users actually hit.

### v1 — Secure core (current)

- End-to-end encrypted sessions: X25519 key agreement,
  ChaCha20-Poly1305, ephemeral per-session keys, host identity pinning.
- Pairing by QR / short code; attended approval by default; unattended
  only for previously paired controllers with explicit opt-in.
- Self-hostable relay (ciphertext only) + direct/LAN connections.
- Linux (X11) host, desktop controller, JPEG frames over WebSocket.
- Anti-scam basics: persistent host banner, one-key kill, cooling-off
  for new controllers, no unauthenticated ID+password flow.
- Local tamper-evident audit log (hash chain).
- Windows host is a skeleton; Android controller is a native app (debug APK, sideload).

### v2 — Real video and real desktops

- WebRTC transport (ICE/STUN/TURN) replacing WebSocket for media;
  hardware H.264 encode/decode, AV1 where hardware supports it.
- Wayland host via PipeWire + xdg-desktop-portal (consent-based capture
  and input, restore tokens for unattended-where-the-compositor-allows).
- Windows host: DXGI Desktop Duplication capture, `SendInput`,
  secure-desktop/UAC handling, privacy blank screen.
- Android controller: trackpad + direct-touch modes, floating keyboard
  with modifiers, pen input.
- Clipboard (text/image), resumable file transfer with hashes,
  multi-monitor as separate windows, Opus audio.
- Signed releases and signed auto-update.

### v3 — Governance without a paywall

- Optional console: device groups, per-capability authorisation
  (view / input / files / clipboard as separate grants), time-boxed
  guest links, session handover and co-control.
- Passkey/FIDO2 and TOTP for the optional console; OIDC SSO — in the
  open code, not a paid tier.
- Recording (opt-in, visible indicator), audit export (syslog/SIEM).
- Wake-on-LAN, reboot-and-reconnect, virtual display matching the
  controller, HDR/10-bit/4:4:4 negotiation with honest fallbacks.
- Browser controller; macOS host; Android host (consent-forward, using
  MediaProjection + Accessibility, with its platform limits stated).

### v4 — Only if the core earns it

- QUIC transport option alongside WebRTC.
- Pen pressure/tilt, gamepad, relative-mouse gaming mode at
  Sunshine-class latency, with published glass-to-glass benchmarks.
- Local, opt-in assistive features (e.g. OCR of the remote screen) —
  never cloud-by-default, never telemetry.
- Fleet/RBAC/SCIM for organisations that self-host — still free.

Explicit non-goals at every version: accounts required to connect,
commercial-use detection, device/session metering, telemetry by default,
and a paid tier that withholds security features.

## Licence decision: MIT

Reach GX6 is licensed under the **MIT licence** — see
[LICENSE](LICENSE). Copyright (c) 2026 GeniusX6 (Adhip Pandey).

Why MIT, and not a copyleft licence such as AGPL-3.0?

- **Adoption is the mission.** The goal is for "free and unlimited"
  remote desktop to become the default expectation. MIT lets anyone —
  individuals, businesses, distros, other open-source projects, even
  commercial products — embed, bundle, and redistribute Reach GX6
  without licence friction or legal review. Every extra adoption is a
  machine that no longer needs a metered, account-gated tool.
- **Compatibility.** MIT composes cleanly with the permissively licensed
  building blocks this space uses (WebRTC, Opus, dav1d, coturn-style
  relays) and avoids forcing codec/library choices for licence reasons.
- **The anti-lock-in risk is real, and AGPL was seriously considered.**
  AGPL would force anyone running a modified Reach GX6 as a network
  service to publish their changes, which directly attacks the
  "take the free code, sell the hosted tier" move. That is a genuine
  protection, and projects like RustDesk chose AGPL for exactly that
  reason. We weighed it and chose adoption over compulsion: a fork that
  adds a paywall still has to compete with the free, unlimited original,
  and the original stays free either way. If that bet proves wrong, the
  decision can be revisited for future code — existing MIT releases
  remain MIT forever, which is itself a guarantee to users.
- **Name protection is separate from code licence.** MIT grants rights
  to the *code*, not to the *name*. "Reach GX6" and the GeniusX6 name
  identify this project and its official releases; forks and commercial
  redistributions must not present themselves as Reach GX6 or imply
  endorsement by GeniusX6 (Adhip Pandey). This trademark/name protection
  is how users can tell the genuinely free original from a rebranded,
  metered fork — without restricting what anyone may do with the code.

In short: MIT for maximum spread, name protection for trust, and the
six manifesto rules above as the project's constitution.

## Contributing

Bug reports, platform testing (especially Wayland compositors, Windows,
and Android devices), security review, and code are all welcome. See
[CONTRIBUTING.md](CONTRIBUTING.md). Security issues: please report
privately first, as described in [SECURITY.md](SECURITY.md).

## Credit

Created by **GeniusX6 (Adhip Pandey)**.

Reach GX6 stands on decades of open-source work — WebRTC, PipeWire,
Opus, and the many remote-desktop projects that proved each piece
possible. Third-party components bundled in the release binaries (the
Kotlin standard library in the Android APK) and build tooling are
listed with their licences in
[THIRD-PARTY-LICENSES.md](THIRD-PARTY-LICENSES.md); their copyrights
remain with their authors. The app code itself has no third-party
library dependencies beyond the Kotlin standard library and the
Android/Python standard libraries.

## Core quick start (v1, verified)

The Python core (stdlib only) runs today:

```bash
python3 -m gx6remote.cli relay --port 8765        # relay + web controller
python3 -m gx6remote.cli host --relay ws://RELAY-IP:8765   # share this PC
# then open http://RELAY-IP:8765/ on any phone/PC, enter device ID + code

python3 demo/run_demo.py                    # loopback demo + evidence
python3 -m unittest discover -s tests       # test suite
python3 -m gx6remote.cli pair               # fresh device ID + code
python3 -m gx6remote.cli status             # relay status
```

Verified in v1: X25519/HKDF/ChaCha20-Poly1305 against RFC vectors, the
browser controller's pure-JS crypto byte-identical to the Python core,
pairing expiry + rate-limit lockout, host approval with anti-scam
cooling-off, opaque-ciphertext relaying, JPEG frame streaming, mouse/
touch/keyboard input, clipboard-to-host, SHA-256-verified file transfer,
privacy blank, PAUSED kill switch, and hash-chained audit logs.
Clipboard sync back to the controller and audio remain roadmap items.

## Trademarks and independence

Reach GX6 by GeniusX6 (Adhip Pandey) is an independent, unofficial
app. It is not affiliated with, endorsed by, or sponsored by Apple,
Google, Samsung, Microsoft, or the Home Assistant project, or by any
other product or company named in this document. All product and
company names are trademarks of their respective owners and are used
only to describe compatibility or for comparison.

Apple, iPhone and FaceTime are trademarks of Apple Inc., registered in
the U.S. and other countries and regions. Android is a trademark of
Google LLC. Samsung and Galaxy are trademarks of Samsung Electronics.
Windows is a trademark of Microsoft. Linux® is the registered
trademark of Linus Torvalds. RustDesk, AnyDesk, TeamViewer, Parsec,
Sunshine, Moonlight, MeshCentral, Jellyfin, Frigate, Tailscale and
Cloudflare are trademarks of their respective owners.

The Reach GX6 icon is original artwork created by GeniusX6
(Adhip Pandey) for the GX6 family (procedurally generated; the
generator is kept with the GX design system), and
`demo/pc-frame.png` is an original synthetic illustration generated
for this project. No third-party artwork, logos or icon assets are
bundled.
