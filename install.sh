#!/bin/sh
# GX6 Remote — Linux user-space installer
# Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
# Free, unlimited, open-source remote desktop. No account, no session cap.
#
# Usage:
#   ./install.sh                          # from a repo checkout
#   curl -fsSL <url>/install.sh | sh      # needs GX6_REMOTE_TARBALL_URL set
#   GX6_REMOTE_TARBALL_URL=https://…/gx6-remote.tar.gz sh install.sh
#
# Installs into ~/.local/share/gx6-remote with a launcher at
# ~/.local/bin/gx6-remote. No sudo, no system changes, safe to re-run
# (idempotent: re-running just refreshes the installed copy).
#
# Uninstall:  rm -rf ~/.local/share/gx6-remote ~/.local/bin/gx6-remote
set -eu

INSTALL_DIR="${GX6_REMOTE_HOME:-$HOME/.local/share/gx6-remote}"
BIN_DIR="$HOME/.local/bin"
LAUNCHER="$BIN_DIR/gx6-remote"

say() { printf '%s\n' "$*"; }
die() { printf 'gx6-remote install: %s\n' "$*" >&2; exit 1; }

# --- work out where the source files are ----------------------------------
# When run from a checkout, $0 sits next to gx6remote/ + controller/.
# When piped from curl, $0 is "sh" and there is no checkout, so download
# a release tarball instead. The tarball URL is deliberately NOT hard-coded
# to a guessed address: set GX6_REMOTE_TARBALL_URL once a release exists.
SRC_DIR=""
case "$0" in
    */*) _dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd) ;;
    *)   _dir=$(pwd) ;;
esac
if [ -d "$_dir/gx6remote" ] || [ -f "$_dir/gx6remote" ]; then
    SRC_DIR="$_dir"
fi

TMP_DIR=""
cleanup() { if [ -n "$TMP_DIR" ]; then rm -rf "$TMP_DIR"; fi; }
trap cleanup EXIT INT TERM

if [ -z "$SRC_DIR" ]; then
    if [ -z "${GX6_REMOTE_TARBALL_URL:-}" ]; then
        die "no local checkout found and GX6_REMOTE_TARBALL_URL is not set.
Either clone the repo and run ./install.sh from inside it, or set
GX6_REMOTE_TARBALL_URL to a gx6-remote release .tar.gz and re-run."
    fi
    command -v curl >/dev/null 2>&1 || die "curl is required to download GX6 Remote"
    command -v tar  >/dev/null 2>&1 || die "tar is required to unpack GX6 Remote"
    TMP_DIR=$(mktemp -d)
    say "Downloading GX6 Remote…"
    curl -fsSL "$GX6_REMOTE_TARBALL_URL" -o "$TMP_DIR/gx6-remote.tar.gz" \
        || die "download failed: $GX6_REMOTE_TARBALL_URL"
    mkdir -p "$TMP_DIR/src"
    tar -xzf "$TMP_DIR/gx6-remote.tar.gz" -C "$TMP_DIR/src" \
        || die "could not unpack the downloaded tarball"
    # Tarball may wrap everything in one top folder (GitHub style) or not.
    if [ -d "$TMP_DIR/src/gx6remote" ] || [ -f "$TMP_DIR/src/gx6remote" ]; then
        SRC_DIR="$TMP_DIR/src"
    else
        for _d in "$TMP_DIR/src"/*/; do
            if [ -d "${_d}gx6remote" ] || [ -f "${_d}gx6remote" ]; then
                SRC_DIR=${_d%/}
                break
            fi
        done
    fi
    [ -n "$SRC_DIR" ] || die "tarball did not contain a gx6remote package/binary"
fi

command -v python3 >/dev/null 2>&1 \
    || die "python3 is required (GX6 Remote's relay/host is Python). Install python3 and re-run."

# --- install ----------------------------------------------------------------
say "Installing GX6 Remote to $INSTALL_DIR"
mkdir -p "$INSTALL_DIR" "$BIN_DIR"

# Refresh our own payload; leave anything else the user put there alone.
rm -rf "$INSTALL_DIR/gx6remote" "$INSTALL_DIR/controller"
if [ -d "$SRC_DIR/gx6remote" ]; then
    cp -R "$SRC_DIR/gx6remote" "$INSTALL_DIR/gx6remote"
    # Drop bytecode caches from the copy so stale .pyc can't shadow source.
    find "$INSTALL_DIR/gx6remote" -name '__pycache__' -type d -exec rm -rf {} + 2>/dev/null || true
elif [ -f "$SRC_DIR/gx6remote" ]; then
    cp "$SRC_DIR/gx6remote" "$INSTALL_DIR/gx6remote"
    chmod +x "$INSTALL_DIR/gx6remote"
fi
if [ -d "$SRC_DIR/controller" ]; then
    cp -R "$SRC_DIR/controller" "$INSTALL_DIR/controller"
fi
for _f in README.md LICENSE; do
    [ -f "$SRC_DIR/$_f" ] && cp "$SRC_DIR/$_f" "$INSTALL_DIR/$_f"
done

# --- launcher shim ------------------------------------------------------------
# Prefer a real executable if one was installed; otherwise run the
# Python package. Written fresh every run, so re-installs stay consistent.
cat > "$LAUNCHER" <<EOF
#!/bin/sh
# GX6 Remote launcher — installed by install.sh
# Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
GX6_DIR="$INSTALL_DIR"
if [ -f "\$GX6_DIR/gx6remote" ] && [ -x "\$GX6_DIR/gx6remote" ]; then
    exec "\$GX6_DIR/gx6remote" "\$@"
fi
PYTHONPATH="\$GX6_DIR\${PYTHONPATH:+:\$PYTHONPATH}" exec python3 -m gx6remote "\$@"
EOF
chmod +x "$LAUNCHER"

say "Installed."
say "  Launcher: $LAUNCHER"
say "  Files:    $INSTALL_DIR"
case ":$PATH:" in
    *":$BIN_DIR:"*) ;;
    *) say ""
       say "Note: $BIN_DIR is not on your PATH yet. Add it with:"
       say "  echo 'export PATH=\"\$HOME/.local/bin:\$PATH\"' >> ~/.profile"
       say "then open a new terminal. Or run $LAUNCHER directly." ;;
esac
say ""
say "Try: gx6-remote --help"
