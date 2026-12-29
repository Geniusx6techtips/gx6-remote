# Third-party licences — GX6 Remote

Created by GeniusX6 (Adhip Pandey). GX6 Remote's own code and artwork
are MIT licensed (see [LICENSE](LICENSE)). The components below are
not covered by that MIT licence; their copyrights and licences remain
with their authors.

GX6 Remote by GeniusX6 (Adhip Pandey) is an independent, unofficial
app. It is not affiliated with, endorsed by, or sponsored by Apple,
Google, Samsung, Microsoft, or the Home Assistant project. All
product and company names are trademarks of their respective owners
and are used only to describe compatibility.

## Bundled in the Android APK

### Kotlin standard library — Apache License 2.0

The Android app is written in Kotlin and bundles the Kotlin standard
library (`kotlin-stdlib`), Copyright 2010–2024 JetBrains s.r.o. and
Kotlin contributors, licensed under the Apache License, Version 2.0.
Full licence text: https://www.apache.org/licenses/LICENSE-2.0

Apache-2.0 notice (summary of the conditions that apply): you may use,
reproduce and distribute the Kotlin standard library, provided you
give recipients a copy of the Apache License 2.0, retain the copyright,
patent, trademark and attribution notices, mark any files you changed,
and include the contents of any NOTICE file. It is provided "AS IS",
without warranties or conditions of any kind. The app has no other
third-party library dependencies; the rest is the Android framework
provided by the device.

## Host / relay (.deb and source installs)

The Python host and relay use only the Python standard library
(Python Software Foundation License; Python is not bundled in the
.deb — it is a system dependency). No third-party Python packages are
bundled.

## Build tooling only (not shipped in the app)

### Pillow — HPND licence

The GX6 family icons and the synthetic demo illustration
(`demo/pc-frame.png`) were generated with Pillow (Python Imaging
Library fork), Copyright © 2010 by Jeffrey A. Clark and contributors,
Copyright © 1995–2011 by Secret Labs AB, Copyright © 1995–2011 by
Fredrik Lundh, licensed under the HPND licence
(https://github.com/python-pillow/Pillow/blob/main/LICENSE).
Pillow is a build-time tool only and is not bundled in the APK or .deb.
