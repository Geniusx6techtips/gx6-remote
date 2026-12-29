#!/bin/sh
# GX6 Remote — build a Debian/Ubuntu .deb package
# Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
# Free, unlimited, open-source remote desktop. No account, no session cap.
#
# Usage:
#   packaging/build-deb.sh [SRC_DIR] [OUT_DIR]
#     SRC_DIR  repo checkout to package   (default: repo root)
#     OUT_DIR  where the .deb lands       (default: packaging/dist)
#   GX6_VERSION=1.6.0 packaging/build-deb.sh
#
# Needs dpkg-deb (package: dpkg). No root required to BUILD the .deb;
# installing it (sudo apt install ./gx6-remote_*.deb) is the user's call.
# For a no-sudo install use ../install.sh instead.
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
SRC_DIR="${1:-$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)}"
OUT_DIR="${2:-$SCRIPT_DIR/dist}"
VERSION="${GX6_VERSION:-1.6.0}"
ARCH="${GX6_ARCH:-all}"   # pure Python + web controller: architecture-free
PKG="gx6-remote"

die() { printf 'build-deb: %s\n' "$*" >&2; exit 1; }

command -v dpkg-deb >/dev/null 2>&1 \
    || die "dpkg-deb not found. On Debian/Ubuntu: sudo apt install dpkg"
[ -d "$SRC_DIR/gx6remote" ] || [ -f "$SRC_DIR/gx6remote" ] \
    || die "no gx6remote package/binary in $SRC_DIR — pass the repo root as SRC_DIR"

STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT INT TERM

# --- payload ------------------------------------------------------------------
# /usr/lib/gx6-remote/    the app (gx6remote package/binary + controller)
# /usr/bin/gx6-remote     launcher shim
# /usr/share/doc/gx6-remote/  README + copyright
mkdir -p "$STAGE/usr/lib/gx6-remote" \
         "$STAGE/usr/bin" \
         "$STAGE/usr/share/doc/gx6-remote" \
         "$STAGE/DEBIAN"

if [ -d "$SRC_DIR/gx6remote" ]; then
    cp -R "$SRC_DIR/gx6remote" "$STAGE/usr/lib/gx6-remote/gx6remote"
    find "$STAGE/usr/lib/gx6-remote/gx6remote" -name '__pycache__' -type d \
        -exec rm -rf {} + 2>/dev/null || true
else
    cp "$SRC_DIR/gx6remote" "$STAGE/usr/lib/gx6-remote/gx6remote"
    chmod 755 "$STAGE/usr/lib/gx6-remote/gx6remote"
fi
if [ -d "$SRC_DIR/controller" ]; then
    cp -R "$SRC_DIR/controller" "$STAGE/usr/lib/gx6-remote/controller"
fi
[ -f "$SRC_DIR/README.md" ] && cp "$SRC_DIR/README.md" \
    "$STAGE/usr/share/doc/gx6-remote/README.md"
# GX6 family icon (original artwork by GeniusX6 (Adhip Pandey))
if [ -f "$SRC_DIR/assets/icons/icon-256.png" ]; then
    mkdir -p "$STAGE/usr/share/icons/hicolor/256x256/apps"
    cp "$SRC_DIR/assets/icons/icon-256.png" \
        "$STAGE/usr/share/icons/hicolor/256x256/apps/gx6-remote.png"
fi
if [ -f "$SRC_DIR/THIRD-PARTY-LICENSES.md" ]; then
    cp "$SRC_DIR/THIRD-PARTY-LICENSES.md" \
        "$STAGE/usr/share/doc/gx6-remote/THIRD-PARTY-LICENSES.md"
fi
if [ -f "$SRC_DIR/LICENSE" ]; then
    cp "$SRC_DIR/LICENSE" "$STAGE/usr/share/doc/gx6-remote/copyright"
else
    cat > "$STAGE/usr/share/doc/gx6-remote/copyright" <<'EOF'
GX6 Remote
Copyright (c) 2026 GeniusX6 (Adhip Pandey)
Licence: MIT — see https://opensource.org/licenses/MIT
EOF
fi

cat > "$STAGE/usr/bin/gx6-remote" <<'EOF'
#!/bin/sh
# GX6 Remote launcher (Debian package)
# Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
GX6_DIR=/usr/lib/gx6-remote
if [ -f "$GX6_DIR/gx6remote" ] && [ -x "$GX6_DIR/gx6remote" ]; then
    exec "$GX6_DIR/gx6remote" "$@"
fi
PYTHONPATH="$GX6_DIR${PYTHONPATH:+:$PYTHONPATH}" exec python3 -m gx6remote "$@"
EOF
chmod 755 "$STAGE/usr/bin/gx6-remote"

# --- control file ---------------------------------------------------------------
INSTALLED_KB=$(du -sk "$STAGE/usr" | cut -f1)
cat > "$STAGE/DEBIAN/control" <<EOF
Package: $PKG
Version: $VERSION
Section: net
Priority: optional
Architecture: $ARCH
Depends: python3 (>= 3.10)
Installed-Size: $INSTALLED_KB
Maintainer: GeniusX6 (Adhip Pandey)
Description: GX6 Remote — free, unlimited, open-source remote desktop
 Self-hostable remote desktop with a WebSocket relay, pairing code plus
 host approval, and end-to-end encrypted sessions (X25519 +
 ChaCha20-Poly1305) that the relay cannot read. No account, no session
 time limit, no per-device fee.
 .
 This package installs the relay/host (Python) and the web controller.
EOF

# Normalise permissions (dpkg-deb --root-owner-group handles ownership).
# mktemp -d is mode 700, and dpkg-deb rejects a control dir outside 755-775.
chmod 755 "$STAGE" "$STAGE/DEBIAN"
find "$STAGE/usr" -type d -exec chmod 755 {} +
find "$STAGE/usr" -type f -exec chmod 644 {} +
chmod 755 "$STAGE/usr/bin/gx6-remote"
[ -f "$STAGE/usr/lib/gx6-remote/gx6remote" ] && \
    chmod 755 "$STAGE/usr/lib/gx6-remote/gx6remote"

mkdir -p "$OUT_DIR"
DEB="$OUT_DIR/${PKG}_${VERSION}_${ARCH}.deb"
dpkg-deb --root-owner-group --build "$STAGE" "$DEB" >/dev/null
printf 'Built %s\n' "$DEB"
printf 'Install with: sudo apt install %s\n' "$DEB"
