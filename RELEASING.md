# GX6 Remote — releasing a new version

Created by GeniusX6 (Adhip Pandey). Free and unlimited.

This is the exact, repeatable release process — the same publish flow
as the other GX6 apps. Since v1.6 the Android app and the PC host/CLI
check GitHub Releases for updates, so the tag and asset names below
are not decoration: get them exactly right or installed apps will not
see (or will not pick) the update.

**Signing key rule, first and always:** the Android release keystore
lives only in `android/release-keystore/` on the owner's machine
(gitignored). Never commit it, never upload it, never put it or its
password in GitHub Secrets, chat, issues or logs. Back the whole
folder up in two offline places (see `android/SIGNING.md`). If the
key is lost, Android refuses updates signed with a new key and every
user must uninstall/reinstall.

Replace `X.Y` with the new app version (e.g. `1.7`) and `X.Y.0` with
the release version (e.g. `1.7.0`) in every step. One version number
for everything: Android app `X.Y`, host/CLI `X.Y.0`, tag `vX.Y.0`.

## 1. Bump the version

Android version name and code must match in both build files, and the
code must increase by 1 every release (Android refuses a lower/equal
code as an update):

- `android/build-apk.sh`: `VERSION_NAME="X.Y"` and `VERSION_CODE=<old + 1>`
- `android/app/build.gradle.kts`: `versionName = "X.Y"` and
  `versionCode = <old + 1>`
- `MainActivity.kt`: `FALLBACK_VERSION = "X.Y"` and a new entry at the
  top of `BUNDLED_CHANGELOG` (the in-app What's new). The version
  shown in the app is read from the installed package, so there is no
  other in-app string to change.
- Host/CLI: `gx6remote/__init__.py` `__version__ = "X.Y.0"`,
  `pyproject.toml` `version = "X.Y.0"`, and the default in
  `packaging/build-deb.sh` (`GX6_VERSION` default `X.Y.0`).

## 2. Changelog

Add a `## [X.Y.0] — <date>` entry at the top of `CHANGELOG.md`,
newest first. Write the first lines as a plain summary for users:
the in-app update prompt shows a short summary of the GitHub release
notes (step 7) and the host notice does the same, so keep the
changelog entry, the bundled What's new, and the release notes
consistent.

## 3. Build

```bash
cd android && ./build-apk.sh
```

This produces the debug APK and, because the private release keystore
is present locally, the release-signed APK:

```
android/app/build/outputs/apk/release/gx6-remote-vX.Y-release.apk
```

If it says "release keystore not present", stop — a debug-signed APK
must never be released; users could not update over it.

Build the Linux package too when the host changed:

```bash
packaging/build-deb.sh   # → packaging/dist/gx6-remote_X.Y.0_all.deb
```

## 4. Verify the APK before it goes anywhere

Using `aapt2`/`apksigner` from the Android SDK build-tools (the same
ones `build-apk.sh` used):

```bash
aapt2 dump badging android/app/build/outputs/apk/release/gx6-remote-vX.Y-release.apk | head -3
# package: name='com.geniusx6.gx6remote' versionCode='<new code>' versionName='X.Y'
apksigner verify --verbose --print-certs \
  android/app/build/outputs/apk/release/gx6-remote-vX.Y-release.apk
```

Check both:

- Verification succeeds (v2/v3 scheme true).
- The signer certificate SHA-256 digest is **identical** to the
  previous release APK. Same signer = Android accepts it as an update
  keeping user data. Different signer = stop, you signed with the
  wrong key.

Run the tests:

```bash
python3 -m unittest discover -s tests && python3 tests/test_updates.py
# Android updater logic (plain JVM):
kotlinc android/app/src/main/java/com/geniusx6/gx6remote/update/UpdateLogic.kt \
  android/app/src/test/java/com/geniusx6/gx6remote/UpdateLogicTest.kt \
  -include-runtime -d /tmp/u.jar && java -jar /tmp/u.jar
```

## 5. Name the release assets and checksum them

The Android updater picks **only** an asset named
`gx6-remote-vX.Y-release.apk` (then any `gx6-remote*.apk`) — that is
the exact name the build already produces. The host notice picks
`gx6-remote_X.Y.0_all.deb` on Linux. Attach exactly:

- `gx6-remote-vX.Y-release.apk` (Android, release-signed)
- `gx6-remote_X.Y.0_all.deb` (Linux host, when built)
- `SHA256SUMS.txt`

Append the new checksums to `SHA256SUMS.txt` in the repo root (keep
the previous lines; filenames must be the asset names above so users
can verify the file they actually downloaded):

```bash
cd android/app/build/outputs/apk/release
sha256sum gx6-remote-vX.Y-release.apk >> ../../../../../SHA256SUMS.txt
```

## 6. Push the source

Commit/push the source changes (version bump, changelog,
`SHA256SUMS.txt`, code, docs) to `main`. Confirm
`android/release-keystore/` is still gitignored and nothing secret is
in the push. Credit is GeniusX6 (Adhip Pandey) only.

## 7. Create the GitHub release

Tag must be `vX.Y.0` (both updaters parse the version from the tag),
title `GX6 Remote vX.Y.0 — <short summary>`, target `main`, and
attach the assets from step 5. The release-notes body is what users
see summarised in the update prompt — start it with a short
plain-language summary, then detail, then install/update notes and
checksums.

With the GitHub CLI:

```bash
gh release create vX.Y.0 \
  android/app/build/outputs/apk/release/gx6-remote-vX.Y-release.apk \
  packaging/dist/gx6-remote_X.Y.0_all.deb \
  SHA256SUMS.txt \
  --title "GX6 Remote vX.Y.0 — <short summary>" \
  --notes-file RELEASE-NOTES-vX.Y.md
```

Or in the browser: repo → Releases → Draft a new release → tag
`vX.Y.0`, title as above, paste the notes, drag in the same files,
Publish.

## 8. Verify the published update path

- `https://github.com/Geniusx6techtips/gx6-remote/releases/latest`
  shows the new tag and the APK asset with the exact name above.
- On a phone with the previous version: Help → Check for updates
  offers the new version with the changelog summary, downloads, and
  Android's installer updates in place (pairing/settings kept).
- On a PC with the previous host: `gx6-remote check-update` prints
  the notice + installer link (it never installs anything itself).
