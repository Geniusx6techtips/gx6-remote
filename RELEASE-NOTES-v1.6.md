<!-- Staged release notes for GitHub release v1.6.0.
     Title: GX6 Remote v1.6.0 — in-app updater, changelog + new GX6 family icon
     Tag: v1.6.0 (target: main)
     Assets: gx6-remote-v1.6-release.apk, gx6-remote_1.6.0_all.deb, SHA256SUMS.txt
     Created by GeniusX6 (Adhip Pandey). -->

Created by GeniusX6 (Adhip Pandey). Completely free and unlimited.

> GX6 Remote by GeniusX6 (Adhip Pandey) is an independent, unofficial app. It is not affiliated with, endorsed by, or sponsored by Apple, Google, Samsung, Microsoft, or the Home Assistant project. All product and company names are trademarks of their respective owners and are used only to describe compatibility.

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
- **New GX6 family icon.** Same app, same settings — updates keep
  working as before.
- **Independent-app wording + licences:** the standard
  non-affiliation disclaimer is in the README, these notes and the
  in-app Help/About screens; Help/About now has an Open-source
  licences entry and the repo ships THIRD-PARTY-LICENSES.md (Kotlin
  standard library, Apache-2.0).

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
ab5f7a48bc9b911b70338555167a505976ca635c47147d08349c240d23e38210  gx6-remote-v1.6-release.apk
856474a89fa57ea22bd143bc3f48c0b1de632a8c34b27be751b37edfeec741d0  gx6-remote_1.6.0_all.deb
```

Full changelog: CHANGELOG.md in the repo. Publishing the next
update: RELEASING.md. Free forever — no tiers, no device/session
limits, no account, no commercial-use detection.
