"""GX6 Remote host/CLI update check (v1.6).

Same publish flow as the Android app: releases live on GitHub
(Geniusx6techtips/gx6-remote), tag ``vX.Y.Z``. The host only ever
*notifies* and links to the release page / matching installer asset —
it never downloads or installs anything silently. Installing stays a
deliberate user action (re-run install.sh / install.ps1, or install
the .deb).

Checks are throttled (once per 24h, state in
``~/GX6-Remote/update-check.json``), run on a daemon thread so host /
relay startup never blocks, and fail silently offline or when GitHub
rate-limits. Opt out entirely with ``GX6_REMOTE_NO_UPDATE_CHECK=1``.
Manual check: ``gx6-remote check-update``.

Credit: GeniusX6 (Adhip Pandey). MIT licence.
"""
from __future__ import annotations

import json
import os
import re
import sys
import threading
import time
import urllib.error
import urllib.request

from . import __version__

LATEST_API = ("https://api.github.com/repos/Geniusx6techtips/"
              "gx6-remote/releases/latest")
RELEASES_PAGE = "https://github.com/Geniusx6techtips/gx6-remote/releases/latest"
CHECK_INTERVAL_SECONDS = 24 * 60 * 60  # once a day at most


def version_parts(raw: str):
    """'v1.10.0' -> (1, 10, 0); None if it does not start with a number."""
    s = str(raw).strip()
    if s[:1] in ("v", "V"):
        s = s[1:].strip()
    m = re.match(r"(\d+(?:\.\d+)*)", s)
    if not m:
        return None
    return tuple(int(p) for p in m.group(1).split("."))


def is_newer(latest: str, current: str) -> bool:
    a, b = version_parts(latest), version_parts(current)
    if a is None or b is None:
        return False
    n = max(len(a), len(b))
    return a + (0,) * (n - len(a)) > b + (0,) * (n - len(b))


def select_installer_asset(assets, platform: str | None = None):
    """Pick this platform's installer asset, or None.

    Releases carry several assets (Android .apk, .deb, .ps1, checksums).
    Linux -> the .deb, Windows -> .exe/.msi then install.ps1, anything
    else -> None (the notice then just links the release page).
    Only https download URLs count; the Android APK is never offered
    to a PC host.
    """
    platform = platform or sys.platform
    usable = [a for a in assets
              if isinstance(a, dict)
              and str(a.get("browser_download_url", "")).startswith("https://")]
    def first(pred):
        return next((a for a in usable if pred(str(a.get("name", "")).lower())), None)
    if platform.startswith("linux"):
        return first(lambda n: n.startswith("gx6-remote") and n.endswith(".deb"))
    if platform.startswith("win"):
        return (first(lambda n: n.endswith((".exe", ".msi")))
                or first(lambda n: n == "install.ps1"))
    return None


def parse_release(payload: dict, platform: str | None = None):
    """GitHub latest-release JSON -> dict, or None if unusable."""
    if not isinstance(payload, dict):
        return None
    tag = payload.get("tag_name")
    if not tag or version_parts(tag) is None:
        return None
    assets = payload.get("assets") or []
    return {
        "tag": tag,
        "version": ".".join(str(p) for p in version_parts(tag)),
        "title": (payload.get("name") or "").strip(),
        "notes": (payload.get("body") or "").strip(),
        "page": payload.get("html_url") or RELEASES_PAGE,
        "installer": select_installer_asset(assets, platform),
    }


def fetch_latest(current: str = __version__, timeout: float = 6.0):
    """Blocking fetch. Returns (release_dict_or_None, error_or_None).

    error is a plain-language string for the manual check; background
    callers ignore it. rate_limited is reported via error text only.
    """
    req = urllib.request.Request(LATEST_API, headers={
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        # GitHub requires a User-Agent; no personal data in it.
        "User-Agent": f"GX6-Remote/{current}",
    })
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        if exc.code in (403, 429):
            return None, ("Couldn't check for updates right now — GitHub is "
                          "rate-limiting checks from this network. "
                          "Try again later.")
        if exc.code == 404:
            return None, "No GX6 Remote release found on GitHub yet. Try again later."
        return None, (f"Couldn't check for updates — GitHub answered "
                      f"{exc.code}. Try again later.")
    except (OSError, ValueError):
        return None, ("Couldn't check for updates. Check your internet "
                      "connection and try again.")
    release = parse_release(payload)
    if release is None:
        return None, ("Couldn't check for updates — GitHub sent something "
                      "unexpected. Try again later.")
    return release, None


def notice_text(release: dict, current: str = __version__) -> str:
    lines = [f"GX6 Remote {release['version']} is available "
             f"(you have {current})."]
    summary = notes_summary(release.get("notes", ""))
    if summary:
        lines.append(summary)
    installer = release.get("installer")
    if installer:
        lines.append(f"Installer: {installer['name']} — "
                     f"{installer['browser_download_url']}")
    lines.append(f"Release + changelog: {release['page']}")
    lines.append("Nothing was downloaded or installed automatically — "
                 "updating is your call.")
    return "\n".join(lines)


def notes_summary(body: str, max_lines: int = 6, max_chars: int = 420) -> str:
    out = []
    for raw in (body or "").replace("\r\n", "\n").split("\n"):
        line = raw.strip()
        line = re.sub(r"^#{1,6}\s*", "", line)
        line = re.sub(r"^[-*]\s+", "• ", line)
        line = line.replace("**", "").replace("__", "").replace("`", "")
        line = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", line).strip()
        if line:
            out.append(line)
    if not out:
        return ""
    text = "\n".join(out[:max_lines])
    truncated = len(out) > max_lines
    if len(text) > max_chars:
        text = text[:max_chars].rsplit(" ", 1)[0]
        truncated = True
    return text + ("\n…" if truncated else "")


def _state_path(home: str) -> str:
    return os.path.join(home, "update-check.json")


def _last_check(home: str) -> float:
    try:
        with open(_state_path(home), encoding="utf-8") as fh:
            return float(json.load(fh).get("last_check", 0))
    except (OSError, ValueError, AttributeError):
        return 0.0


def _stamp(home: str) -> None:
    try:
        os.makedirs(home, exist_ok=True)
        with open(_state_path(home), "w", encoding="utf-8") as fh:
            json.dump({"last_check": time.time()}, fh)
    except OSError:
        pass


def check_update_manual(current: str = __version__) -> int:
    """`gx6-remote check-update`: always reports, never installs."""
    print(f"GX6 Remote {current} — checking GitHub Releases…")
    release, error = fetch_latest(current)
    if error:
        print(error)
        return 1
    if not is_newer(release["version"], current):
        print(f"You're up to date — GX6 Remote {current} is the latest version.")
        return 0
    print(notice_text(release, current))
    return 0


def maybe_notify_in_background(home: str, current: str = __version__) -> None:
    """Throttled, non-blocking startup notice for host/relay.

    Returns immediately; a daemon thread does the network check and
    prints one notice if a newer release exists. Silent offline,
    rate-limited, up to date, or opted out. Never downloads/installs.
    """
    if os.environ.get("GX6_REMOTE_NO_UPDATE_CHECK"):
        return
    if time.time() - _last_check(home) < CHECK_INTERVAL_SECONDS:
        return

    def run():
        release, error = fetch_latest(current)
        # Stamp on success and on rate-limit so we back off; a plain
        # offline failure retries next start (still at most one
        # attempt per process start, on a background thread).
        if release is not None or (error and "rate-limiting" in error):
            _stamp(home)
        if release and is_newer(release["version"], current):
            print("\n" + notice_text(release, current) + "\n", flush=True)

    threading.Thread(target=run, name="gx6-update-check", daemon=True).start()
