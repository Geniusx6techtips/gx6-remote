<!-- Staged release notes for GitHub release v1.6.0.
     Title: GX6 Remote v1.6.0 — in-app updater + changelog
     Tag: v1.6.0 (target: main)
     Assets: gx6-remote-v1.6-release.apk, gx6-remote_1.6.0_all.deb, SHA256SUMS.txt
     Created by GeniusX6 (Adhip Pandey). -->

Created by GeniusX6 (Adhip Pandey). Completely free and unlimited.

GX6 Remote now updates itself, the same way as the other GX6 apps —
publish an update and changelog once on GitHub Releases and every
installed app can find it.

## What's new in 1.6

- **In-app updater (Android):** the app checks GitHub Releases in the
  background on launch (at most every 6 hours, silent unless a newer
  version exists) and **never blocks or interrupts a remote session**
  — a prompt found while connected waits until you disconnect. The
  prompt shows the new version and a changelog summary, with
  **Download & install / Later**; Android then asks you to tap
  Install once (sideloaded apps can't install silently). Your pairing
  and settings stay as they are. Manual check any time:
  **Help → Check for updates**.
- **What's new / changelog in-app:** **Help → What's new** (also in
  About), plus the full changelog on GitHub.
- **PC host/CLI update check:** `gx6-remote check-update` and
  `gx6-remote --version`; host/relay startup prints a once-a-day
  notice with the changelog summary and installer link when a newer
  version exists. Notify + link only — nothing is ever downloaded or
  installed silently. Opt out: `GX6_REMOTE_NO_UPDATE_CHECK=1`.
  Host version is now unified with the app and release tag (1.6.0).
- Only the correct asset is ever offered: Android gets
  `gx6-remote-v1.6-release.apk`, Linux gets the `.deb` — never the
  wrong platform's installer.

## Install / update

- **Android:** if you already have GX6 Remote 1.5, this is the last
  manual install — download `gx6-remote-v1.6-release.apk` below,
  verify the SHA-256, and install over the top (same signing key,
  data kept). From 1.6 on, updates arrive in-app.
- **Linux host:** `sudo apt install ./gx6-remote_1.6.0_all.deb`, or
  `./install.sh` from a checkout.
- **Windows:** `install.ps1` from a checkout (untested on real
  Windows — review before use).

## SHA-256

```
c408a242880910151ba93e8c586294e420e9d99362af5a07cc9babe4a30c4091  gx6-remote-v1.6-release.apk
c01aaa1571b201176e6859ae21cf77e5edb14252e8b3bf603e928c544b175790  gx6-remote_1.6.0_all.deb
```

Full changelog: CHANGELOG.md in the repo. Publishing the next
update: RELEASING.md. Free forever — no tiers, no device/session
limits, no account, no commercial-use detection.
