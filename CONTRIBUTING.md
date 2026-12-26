# Contributing to GX6 Remote

Created by GeniusX6 (Adhip Pandey).

Thanks for helping build remote desktop that is completely free and
unlimited: no tiers, no device/session limits, no account, no
commercial-use detection. Contributions of code, platform testing,
documentation, translation, and security review are all welcome.

## The rules that do not change

These are the project's constitution (see the manifesto in
[README.md](README.md)). Pull requests that break them will be declined
however good the code is:

1. No artificial limits: no device/session/time metering, no feature
   flags tied to payment, no licence server.
2. No account required to connect. Optional sync/console features must
   stay optional.
3. No commercial-use detection, telemetry by default, or phone-home.
4. The relay must never gain access to session plaintext or keys.
5. No stealth/surveillance features: no hidden operation, no banner
   suppression, no silent install for watching people.
6. Security features (encryption, approval, audit, 2FA/passkeys when
   they land) belong in the free, open code — never a paid tier.

## Before you start

- **Check the Status table in README.md.** Windows, Android, Wayland,
  HDR/AV1, audio, clipboard, and file transfer are skeleton/roadmap
  areas; work there is welcome, but coordinate first so effort lands in
  the intended design (see [ARCHITECTURE.md](ARCHITECTURE.md)).
- **Open an issue first** for anything non-trivial: describe the
  problem, the platform, and your proposed approach. For small fixes
  (typos, obvious bugs, tests), a pull request directly is fine.
- **Security issues are different:** report privately first, per
  [SECURITY.md](SECURITY.md). Do not open a public issue or PR that
  details an unpatched vulnerability.

## Development setup

The repository is organised by component (host, controller, relay,
shared protocol library, installers). Build and test instructions live
with each component; start there. General expectations:

- Build from a clean checkout using only the documented steps. If a
  step is missing, fixing the docs is a valued contribution.
- Run the component's test suite before submitting, and add tests for
  bug fixes (a failing test first, then the fix, is ideal).
- Protocol changes need extra care: update ARCHITECTURE.md and
  SECURITY.md in the same PR, state the compatibility impact
  (old host ↔ new controller and vice versa), and add/adjust test
  vectors where they exist.
- Never commit secrets, device identity keys, pairing data, or audit
  logs. The `.gitignore` covers the common cases; it is a safety net,
  not a substitute for checking `git status`.

## Code and design guidelines

- **Keep the security core small.** Handshake, framing, encryption,
  approval, and audit code should be boring, explicit, and heavily
  commented. Cleverness there is a defect.
- **No home-grown cryptography.** Use the established primitives in
  SECURITY.md (X25519, ChaCha20-Poly1305, HKDF, identity signatures).
  Proposing a change to the cryptographic design requires a written
  rationale in the issue before code.
- **Capability checks before action.** Host code must verify the
  granted capability (view/input/clipboard/files) before acting on any
  controller message, and must fail closed.
- **Fail loud, not silent.** Key mismatches, authentication failures,
  and policy violations end the session and tell the user why, in plain
  language. Never add a silent "continue anyway" path.
- **Honest UI.** Connection state, encryption status, direct-vs-relayed,
  and platform limitations must be shown as they are. No fake
  "connected securely" states, no hiding the host banner.
- **Accessibility and localisation:** keyboard operability, readable
  contrast, and strings kept translatable. Warnings (especially
  anti-scam warnings) must stay plain-language in every locale.
- **Dependencies:** prefer permissively licensed (MIT/BSD/Apache-2.0)
  libraries compatible with this project's MIT licence; note new
  dependencies and their licences in the PR. Avoid GPL/AGPL
  dependencies in the core unless the maintainer explicitly agrees —
  see the licence decision in README.md.
- Match the existing style of the component you are editing; run its
  formatter/linter if one is configured.

## Platform testing — especially wanted

You do not need to write code to help. Reports from real hardware are
gold, particularly:

- Linux: X11 environments now; Wayland compositors (GNOME, KDE,
  wlroots-based) as portal support lands — compositor + version,
  capture/input behaviour, multi-monitor, fractional scaling.
- Windows: versions, UAC/secure-desktop behaviour, multi-monitor/DPI,
  privacy blank screen. (Skeleton today — expectations accordingly.)
- Android controllers: touch/trackpad feel, keyboard layouts and
  modifiers, pen input, foldables/DeX-style modes. (Skeleton today.)
- Networks: NAT types, corporate proxies, relay self-hosting setups,
  IPv6, captive portals — connection success/failure with logs
  (redact keys, pairing codes, and personal data before sharing).

A good bug report includes: GX6 Remote version/commit, host and
controller OS + version, direct or relayed, steps to reproduce,
expected vs actual, and relevant log excerpts with secrets removed.

## Pull requests

- One logical change per PR; keep diffs reviewable.
- Describe *why*, not just *what*; link the issue it addresses.
- Update CHANGELOG.md under **Unreleased** for user-visible changes,
  and README/ARCHITECTURE/SECURITY where behaviour or claims change.
  Documentation must never claim a skeleton/roadmap feature works.
- Be ready for review questions, especially on anything touching
  crypto, approval, input injection, or the relay. That scrutiny is
  the project working as intended, not a personal judgement.
- By contributing, you agree your contribution is licensed under the
  project's MIT licence (inbound = outbound). Keep copyright notices
  intact; new files may carry the project credit line:
  "Created by GeniusX6 (Adhip Pandey)" for project files, with your own
  authorship noted in commit history and, where appropriate, file
  headers — the MIT licence requires preserving notices, and credit
  should stay accurate.

## Name and forks

The code is MIT: fork it, embed it, sell support around it, build a
business on it — commercial use is explicitly fine. The **name**
"GX6 Remote" (and GeniusX6) identifies this project and its official
releases: forks and redistributions must use their own name and must
not imply endorsement by GeniusX6 (Adhip Pandey), particularly if they
add limits, accounts, telemetry, or stealth features this project
refuses to ship.

## Conduct

Be direct, be kind, assume good faith, and argue about the work rather
than the person. Harassment, discrimination, and publishing other
people's private information are not acceptable in project spaces.
Maintainers may close issues/PRs and remove participants who make the
project hostile to contribute to.

## Questions

Open a discussion/issue on the repository. For security reports, use
the private route in [SECURITY.md](SECURITY.md) instead.
