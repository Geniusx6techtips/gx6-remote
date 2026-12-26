# GX6 Remote — Windows host

Free, unlimited, open-source remote desktop.
Copyright (c) 2026 GeniusX6 (Adhip Pandey). MIT licence.

## Honest status: skeleton, untested

`gx6_host_windows.cpp` was written on a Linux machine with **no Windows
toolchain** (no MSVC, no mingw, no zig), so it has **not been compiled or
run**. It needs Visual Studio 2022 to build, and you should expect to fix
small compile errors on the first build. Nothing here has been verified
against a real Windows desktop yet.

What the code contains:

| Part | State |
| --- | --- |
| Mouse / wheel / keyboard injection (`SendInput`, VK + Unicode text) | Real code |
| Screen capture (DXGI Desktop Duplication, `AcquireNextFrame`) | Real code |
| JPEG encode (WIC, quality setting) | Real code |
| WebSocket client (WinHTTP, `/ws?role=host&device=ID`) | Real code |
| Pairing code + host approval prompt | Real code (code check is in the handshake layer, see below) |
| Privacy blank overlay, kill switch `Ctrl+Alt+Shift+Q` | Real code |
| Clipboard get/set (text) | Real code |
| **End-to-end encryption (X25519 + ChaCha20-Poly1305)** | **TODO — not wired in** |
| JSON parsing | Tiny field extractors only, not a real parser |
| File transfer, multi-monitor mapping | Protocol reserved, not implemented |

### The crypto gate (important)

The relay protocol treats session payloads as opaque ciphertext — the relay
must never see your screen. Because the E2E layer is not wired into this
skeleton yet, the host **refuses to start** unless you pass
`--allow-plaintext-dev`. That flag is for trusted-LAN development only.
Do not use it over the internet. Wiring in libsodium
(`crypto_kx` + `crypto_aead_chacha20poly1305`) or Windows BCrypt is the
first job before any real release.

### Privacy blank caveat

The overlay window blanks the local screen, but on many setups DXGI capture
then sees the black overlay too (the overlay *is* the desktop). Proper
privacy blanking needs a virtual/indirect display driver — roadmap item.

## Build (Visual Studio 2022)

1. Install Visual Studio 2022 with the **Desktop development with C++**
   workload.
2. Open a command prompt in this folder and run:

   ```bat
   build.bat
   ```

   The script finds MSVC via `vswhere`, sets up the x64 environment, and
   compiles `gx6_host_windows.exe`. Or compile by hand from an
   *x64 Native Tools Command Prompt*:

   ```bat
   cl /std:c++17 /EHsc /O2 gx6_host_windows.cpp /Fe:gx6_host_windows.exe ^
      /link winhttp.lib d3d11.lib dxgi.lib windowscodecs.lib crypt32.lib user32.lib gdi32.lib ole32.lib
   ```

## Run (dev mode)

Start the GX6 relay first (see the repo root README), then:

```bat
gx6_host_windows.exe --relay localhost --port 8080 --allow-plaintext-dev
```

It prints a **device ID** and a **6-digit pairing code**. Give both to the
person controlling. When they connect, Windows pops up an approval prompt —
nothing is shared or controlled until you click **Yes**.

Options: `--tls` for `wss://`, `--device <id>`, `--fps <n>`,
`--quality <1-100>`, `--help`.

**Kill switch:** `Ctrl+Alt+Shift+Q` stops the host immediately.

Notes:

- Run it as the logged-in user, not as a service. It cannot capture the
  secure desktop (UAC prompts, lock screen, Ctrl+Alt+Del) — that needs a
  SYSTEM service + session handling, which is roadmap work.
- Capture is the primary monitor only for now.
- Unsigned `.exe`: Windows SmartScreen will warn. Code signing is a
  release-pipeline item, not something this skeleton solves.
