# GX6 Remote — Security

Created by GeniusX6 (Adhip Pandey).

GX6 Remote gives one computer control of another. That is one of the
most sensitive things software can do, and this document treats it that
way: what the design protects, what it does not, and where v1 is
honestly limited. If anything here conflicts with the code, the code is
the bug — please report it (see *Reporting* below).

> Status note: v1 is pending integration verification (see the Status
> table in [README.md](README.md)). This document describes the
> security design v1 is built to; items marked **roadmap** are not yet
> implemented, and no external security audit has been performed yet.

## Security goals

1. A relay — or anyone on the network path — cannot read or tamper with
   a session, and cannot impersonate a paired host.
2. Nobody controls a host without either explicit approval on that host,
   or a prior pairing plus explicit unattended-access opt-in.
3. The host user can always see that a session is active and can always
   kill it instantly.
4. The design resists tech-support-scam abuse: no unauthenticated
   ID-plus-password flow, friction for brand-new controllers, and
   warnings that name the risk in plain language.
5. No account, no telemetry, no licence server — so there is no central
   database of who controls what, waiting to be breached or subpoenaed.

Non-goals: protecting a host that is already compromised (malware with
local access can read the screen and the keys); hiding the *existence*
of a connection from a network observer or relay operator (metadata);
defending against a host user who is talked into approving a scammer —
we add friction and warnings, we cannot add judgement.

## Cryptography

- **Identity:** each device generates a long-term identity key pair
  locally on first run. Private keys never leave the device and are
  stored with restrictive OS file permissions (OS keystore integration
  where available is roadmap on some platforms).
- **Key agreement:** ephemeral **X25519** per session, authenticated by
  the long-term identity keys signing the handshake transcript.
  Ephemeral secrets are discarded at session end, giving forward
  secrecy: later compromise of a device does not decrypt recorded past
  sessions.
- **Session encryption:** **ChaCha20-Poly1305** AEAD, separate keys per
  direction derived via HKDF from the X25519 shared secret, nonces from
  per-direction sequence numbers (never reused under the same key),
  with sequence/direction/session bound as associated data.
- **Replay protection:** receivers enforce a sequence window; replayed,
  duplicated, reflected, or out-of-window messages are dropped, and any
  AEAD authentication failure terminates the session.
- **No home-grown primitives.** Only standard, widely reviewed
  constructions above. The protocol framing around them is ours and is
  exactly why external review is wanted.

## Pairing

Pairing is how a controller learns which host key to trust — without an
account or a central directory.

- The host displays a **QR code** (and an equivalent short code for
  manual entry) encoding its identity public key fingerprint and
  rendezvous information.
- On first connection, both sides display a **short authentication
  string** derived from the handshake. The user confirms the strings
  match before the host key is pinned on the controller. If they do not
  match, something is intercepting the connection — abort.
- After pairing, the controller **pins** the host key. A later key
  change (new install, replaced machine, or attack) produces a hard
  warning requiring explicit re-pairing — never a silent accept.
- Pairing codes are single-purpose and short-lived; a photographed QR
  code does not grant silent future access, because approval (below)
  still applies and unattended access is a separate opt-in.

## Approval and authorisation

- **Attended by default.** Every session from an unpaired or
  non-unattended controller requires approval on the host, showing who
  is asking (controller name + key fingerprint), whether they are
  paired or brand-new, and what capabilities they request.
- **Unattended is opt-in, per controller.** Only a previously paired
  controller can be granted unattended access, only by an explicit
  setting on the host, and it can be revoked per controller at any
  time. There is no global "allow anyone with the password" mode.
- **Capabilities are separate grants:** view, input, clipboard, file
  transfer. (v1 grants view+input together on approval; clipboard/file
  are roadmap features. The protocol carries capabilities separately so
  the split needs no wire-format break.)
- **No shared passwords.** There is no host password to phish, reuse,
  brute-force, or read out over the phone. Possession of the paired
  controller's private key plus host policy is the credential.

## Anti-scam design

Remote-access tools are routinely abused by tech-support scammers, and
regulators and security agencies explicitly warn about it. GX6 Remote
is designed to be a bad scam tool:

- **No unauthenticated "give me your ID and password" flow.** Connecting
  requires pairing (QR/short code + matching authentication string) and
  host approval. There is nothing a scammer can ask a victim to read
  out that silently grants control.
- **Cooling-off for new controllers.** A brand-new, unpaired controller
  faces a deliberate delay and an extra, plainly worded warning on the
  host before approval can be granted ("Someone you have not paired
  with wants to control this computer. If a caller told you to install
  this, hang up — banks and Microsoft do not ask for remote access.").
  The delay is configurable by the host owner; it cannot be shortened
  by the controller.
- **Persistent banner.** While any session is active, the host shows a
  banner that the controller cannot hide, naming the connected
  controller.
- **One-key kill.** A single keypress (and an on-screen button) ends
  the session immediately, from the host, unconditionally. The
  controller cannot block, delay, or restart it.
- **Dangerous-combination friction (roadmap hardening):** new controller
  + file transfer + privacy blank screen in one session gets extra
  warnings or refusal, because that combination is a scam/exfiltration
  signature.
- **No stealth mode.** GX6 Remote will not add hidden operation,
  silent install for surveillance, or banner suppression. Forks that
  add those may not use the GX6 Remote name (see the licence/name note
  in [README.md](README.md)).

## Privacy

- **Privacy blank screen:** the host can blank its physical display
  while a session runs, so bystanders cannot watch. Platform support
  varies; in v1 this is best-effort and **not available on every
  platform** (Windows/Wayland implementations are skeleton/roadmap).
  The banner and kill switch remain available to the host user.
- **Input lock (roadmap):** optionally ignore local mouse/keyboard
  during a session to prevent fights over the pointer.
- **No telemetry.** GX6 Remote does not phone home: no usage analytics,
  no crash reports by default, no account. If a future version offers
  opt-in diagnostics, it will be off by default and documented here.
- **Metadata honesty:** a relay operator or network observer can see
  endpoints, timing, duration, and approximate volume. Self-host the
  relay or connect directly to control who sees even that.

## Audit log

- The host records connect/disconnect, controller fingerprint,
  capabilities granted, approval/denial, cooling-off events, and
  kill-switch use (file-transfer hashes join when file transfer ships).
- Entries form a **hash chain**: each entry includes the hash of the
  previous entry, so editing or deleting history breaks the chain and
  is detectable on verification.
- The log is local to the host by default. Export (syslog/SIEM) is
  roadmap and opt-in. A hash chain detects tampering; it does not
  prevent a local attacker with write access from truncating the log —
  the truncation itself is visible as a broken/shortened chain only if
  a prior chain head was recorded elsewhere. We state that limit
  rather than oversell "tamper-proof".

## Threat model

| Threat | Mitigation | Residual risk |
|---|---|---|
| Relay operator reads/tampers with session | End-to-end X25519 + ChaCha20-Poly1305; relay holds no session keys | Metadata (timing/volume/endpoints); denial of service — self-host or go direct |
| Network attacker (MITM) impersonates host | Host key pinned at pairing; signed handshake; key-change hard warning | First pairing without comparing the authentication string — the UI must make comparing the easy path |
| Scammer talks victim into connecting | No ID+password flow; pairing + approval; cooling-off + plain-language warning; banner; one-key kill | A determined social-engineering victim can still approve. Friction reduces, never eliminates. |
| Stolen paired controller device | Per-controller revocation on host; unattended opt-in per controller; audit log shows use | Until revoked, a thief with the unlocked device has the granted capabilities. Protect devices with OS lock/encryption. |
| Brute force / credential stuffing | No passwords to guess; rendezvous identifier is not a credential; handshake requires private keys | Relay-level flooding — relay rate limits; self-host to control exposure |
| Malicious controller exploits host parser/codec | Small protocol core; unknown message types ignored; AEAD failure ends session; capability checks before acting on input | v1 has had no external audit or fuzzing campaign yet — treat as unproven (see limits) |
| Malicious host exploits controller (frame decoder) | Frames decoded as data only; size/geometry sanity limits; no code execution from session content | JPEG decoder bugs in platform libraries; keep OS/libraries updated |
| Compromised host or controller OS | Out of scope — endpoint compromise defeats any remote-desktop tool | Use OS updates, disk encryption, least-privilege accounts |
| Supply-chain attack on releases | Open source; build-from-source supported; checksums for releases | **v1 builds are unsigned** — verify checksums, prefer building from source; signed releases + signed auto-update are roadmap |
| Traffic analysis | Padding/cover traffic not in v1 | Observer can infer session timing/volume. Not defended in v1; do not use where that matters. |

## Honest v1 limits

Read these as part of the security posture, not fine print:

- **JPEG frames over WebSocket.** Simple and correct, but high
  bandwidth, TCP head-of-line blocking, and no hardware codec. Not a
  confidentiality issue (frames are encrypted), but a performance and
  traffic-analysis one: frame sizes leak screen-change patterns to a
  metadata observer.
- **No Wayland portal capture yet.** v1 Linux host targets X11.
  Wayland support requires PipeWire + xdg-desktop-portal consent flows
  and is roadmap. Do not run an X11 session *solely* to use GX6 Remote
  if your threat model preferred Wayland's isolation.
- **Windows and Android are skeletons.** Do not rely on them; they are
  not security-reviewed, functional hosts/controllers yet.
- **Unsigned builds.** No code-signing certificates, no signed
  auto-update in v1. Verify checksums; build from source if in doubt.
  An unsigned binary from an untrusted mirror is exactly as trustworthy
  as the mirror.
- **No external audit, no bug bounty yet.** The cryptography uses
  standard primitives, but the protocol, framing, and platform code
  have not had independent review. Security researchers: review is
  genuinely welcome (see Reporting).
- **No HDR/AV1/4:4:4, no audio/clipboard/file transfer in v1.** Absent
  features cannot leak data, but do not assume a roadmap feature's
  protections exist before it ships and is documented here.
- **Key storage** relies on OS file permissions in v1; hardware-backed
  keystore storage is roadmap where platforms allow it.

## Reporting a vulnerability

Please report security issues **privately first**, so a fix can ship
before details are public:

- Use the repository host's private vulnerability-reporting feature if
  enabled (GitHub: *Security → Report a vulnerability*), or
- Contact the maintainer, GeniusX6 (Adhip Pandey), through the contact
  channel listed on the repository profile.

Include: affected component/version, platform, reproduction steps, and
impact. Please do not open a public issue for an unpatched
vulnerability. There is no bug bounty at this time — credit in the
changelog and release notes is offered gladly. Coordinated disclosure
timeline will be agreed with the reporter; the default aim is a fix and
public note within 90 days, sooner for actively exploited issues.

## Security roadmap

- Signed releases (platform code signing + signed checksums) and
  signed auto-update with rollback.
- Fuzzing of protocol parsers and frame handling; published test
  vectors for the handshake/message layer.
- Independent security audit, funded however an actually-free project
  can fund it, with the report published in full.
- Passkey/FIDO2 + TOTP for the optional console; per-capability UI
  grants; time-boxed guest links; dangerous-combination refusal.
- OS keystore / hardware-backed identity key storage.
- Optional traffic padding for metadata resistance, with its bandwidth
  cost stated plainly.
