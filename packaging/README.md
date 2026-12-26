# GX6 Remote — packaging & installers

Free, unlimited, open-source remote desktop.
Copyright (c) 2026 GeniusX6 (Adhip Pandey). MIT licence.

Three ways to install, all user-space first — GX6 Remote should never
need admin rights just to try it.

## 1. Linux, no sudo (`../install.sh`)

From a repo checkout:

```sh
./install.sh
```

Or piped, once a release tarball exists:

```sh
GX6_REMOTE_TARBALL_URL=https://example.com/gx6-remote.tar.gz \
  sh -c 'curl -fsSL https://example.com/install.sh | sh'
```

The tarball URL is intentionally **not** hard-coded to a guessed address —
set `GX6_REMOTE_TARBALL_URL` to the real release URL when publishing.
(The example host above is a placeholder, not a live download.)

What it does:

- Installs `gx6remote` + `controller` to `~/.local/share/gx6-remote`
  (override with `GX6_REMOTE_HOME`).
- Writes a launcher shim at `~/.local/bin/gx6-remote` that runs the
  installed executable, or `python3 -m gx6remote` for the Python package.
- No sudo, no system changes. Safe to re-run — it refreshes its own
  payload and rewrites the shim (idempotent).
- Warns if `~/.local/bin` is not on your `PATH`, with the exact fix.

Uninstall: `rm -rf ~/.local/share/gx6-remote ~/.local/bin/gx6-remote`

Requires `python3` (the relay/host is Python).

## 2. Windows, no admin (`../install.ps1`)

From a repo checkout, in PowerShell:

```powershell
powershell -ExecutionPolicy Bypass -File .\install.ps1
```

Or with a release zip: set `$env:GX6_REMOTE_ZIP_URL` first.

What it does:

- Installs to `%LOCALAPPDATA%\GX6Remote` (override with `GX6_REMOTE_HOME`).
- Writes `gx6-remote.cmd` in `%LOCALAPPDATA%\GX6Remote\bin` and adds that
  folder to your **user** PATH (no admin). Open a new terminal after.
- Safe to re-run (idempotent).

**Status: untested** — written without a Windows machine. Review before
running. Requires Python 3 on PATH (`python` or `py`).

Note: this installs the relay/host package. The native Windows host agent
is separate — see `../windows/README.md`.

## 3. Debian/Ubuntu package (`build-deb.sh`)

```sh
packaging/build-deb.sh            # → packaging/dist/gx6-remote_1.0.0_all.deb
GX6_VERSION=1.0.1 packaging/build-deb.sh
sudo apt install ./packaging/dist/gx6-remote_1.0.0_all.deb
```

- Building needs only `dpkg-deb`, no root. Installing the `.deb` is the
  one path that uses sudo, because it writes to `/usr`.
- Layout: app in `/usr/lib/gx6-remote/`, launcher `/usr/bin/gx6-remote`,
  docs in `/usr/share/doc/gx6-remote/`. `Architecture: all`,
  `Depends: python3 (>= 3.10)`.
- Optional args: `build-deb.sh [SRC_DIR] [OUT_DIR]` to package a
  different checkout or output folder.

## Release checklist (when publishing)

1. Build the tarball/zip with `gx6remote/`, `controller/`, `README.md`,
   `LICENSE` at the top (one wrapping folder is fine — installers handle
   both).
2. Point `GX6_REMOTE_TARBALL_URL` / `GX6_REMOTE_ZIP_URL` at the real
   release assets; publish checksums alongside.
3. Build the `.deb` with the release version and attach it too.
4. Sign what you can (Windows `.exe`, Android APK) — unsigned builds
   trigger SmartScreen / sideload warnings.
