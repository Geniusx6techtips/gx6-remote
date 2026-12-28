"""GX6 Remote host update-check tests (no network).

Credit: GeniusX6 (Adhip Pandey). MIT licence.
Run: python3 tests/test_updates.py
"""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from gx6remote import updates


def asset(name):
    return {"name": name, "size": 1000,
            "browser_download_url":
                "https://github.com/Geniusx6techtips/gx6-remote/"
                f"releases/download/v1.7.0/{name}"}


MIXED = [asset("gx6-remote-v1.7-release.apk"),
         asset("gx6-remote_1.7.0_all.deb"),
         asset("GX6Remote-Setup.exe"),
         asset("install.ps1"),
         asset("SHA256SUMS.txt")]


def test_version_compare():
    assert updates.is_newer("v1.7.0", "1.6.0")
    assert updates.is_newer("1.10.0", "1.6.0")  # numeric, not lexical
    assert not updates.is_newer("v1.6.0", "1.6.0")
    assert not updates.is_newer("v1.5.0", "1.6.0")
    assert not updates.is_newer("latest", "1.6.0")


def test_installer_selection_never_apk():
    linux = updates.select_installer_asset(MIXED, platform="linux")
    assert linux["name"] == "gx6-remote_1.7.0_all.deb"
    win = updates.select_installer_asset(MIXED, platform="win32")
    assert win["name"] == "GX6Remote-Setup.exe"
    # No .exe attached -> install.ps1; APK-only release -> None.
    win2 = updates.select_installer_asset(
        [a for a in MIXED if not a["name"].endswith(".exe")], platform="win32")
    assert win2["name"] == "install.ps1"
    assert updates.select_installer_asset(
        [asset("gx6-remote-v1.7-release.apk")], platform="linux") is None
    assert updates.select_installer_asset(MIXED, platform="darwin") is None


def test_parse_release_and_notice():
    payload = {"tag_name": "v1.7.0", "name": "GX6 Remote v1.7.0",
               "body": "## What's new\n- **Faster** frames",
               "html_url": "https://github.com/x/releases/tag/v1.7.0",
               "assets": MIXED}
    rel = updates.parse_release(payload, platform="linux")
    assert rel["version"] == "1.7.0"
    assert rel["installer"]["name"].endswith(".deb")
    text = updates.notice_text(rel, current="1.6.0")
    assert "1.7.0 is available (you have 1.6.0)" in text
    assert "• Faster frames" in text
    assert "Nothing was downloaded or installed automatically" in text
    assert updates.parse_release({"assets": []}) is None
    assert updates.parse_release("nope") is None


def test_throttle_and_optout(tmp_path=None):
    import tempfile
    home = tempfile.mkdtemp()
    # Fresh stamp -> throttled, no thread work needed.
    updates._stamp(home)
    assert updates._last_check(home) > 0
    updates.maybe_notify_in_background(home)  # must return, silent
    os.environ["GX6_REMOTE_NO_UPDATE_CHECK"] = "1"
    try:
        updates.maybe_notify_in_background(home + "-other")
    finally:
        del os.environ["GX6_REMOTE_NO_UPDATE_CHECK"]


if __name__ == "__main__":
    test_version_compare()
    test_installer_selection_never_apk()
    test_parse_release_and_notice()
    test_throttle_and_optout()
    print("test_updates: all passed")
