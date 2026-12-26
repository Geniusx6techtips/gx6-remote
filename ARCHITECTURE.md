# GX6 Remote — Architecture

Created by GeniusX6 (Adhip Pandey).

This document describes how GX6 Remote is put together, what v1 actually
does, and where the design is deliberately shaped for later versions.
Anything marked **skeleton** or **roadmap** is not a working feature;
see the Status table in [README.md](README.md) and the honest limits in
[SECURITY.md](SECURITY.md).

## Design principles

1. **The relay is untrusted.** All session content is end-to-end
   encrypted between controller and host. The relay routes ciphertext;
   it holds no session keys and cannot impersonate a paired host.
2. **Identity is a key pair, not an account.** Each device generates its
   own identity keys locally. Pairing pins the host's public key on the
   controller. There is no central directory that must be trusted — or
   that can lock you out.
3. **Small, auditable core.** The security-critical path (handshake,
   framing, encryption, approval, audit) is kept small enough to review.
   Platform capture/input code sits behind narrow interfaces so a bug in
   a codec or a compositor quirk cannot silently weaken the protocol.
4. **Transport is replaceable.** v1 uses WebSocket because it is simple,
   debuggable, and works through almost any proxy. The session protocol
   above the transport is designed so WebRTC (v2) and optionally QUIC
   (v4) can carry the same encrypted messages with better latency and
   NAT traversal.
5. **No artificial limits anywhere in the stack.** No device registry
   caps, no session metering, no feature flags tied to a licence server.
   There is no licence server.
6. **Capability-based authorisation.** View, input, clipboard, and file
   access are separate capabilities, granted per controller, so "can see
   my screen" never automatically means "can type and copy files".
   (v1 grants view+input together after approval; splitting the grants
   in the UI is roadmap — the protocol carries capabilities from day
   one so the split does not need a protocol break.)

## Components

```
+-------------------+        +-------------------+        +-------------------+
|    Controller     |        |       Relay       |        |       Host        |
|  (desktop;        |  WSS   |  (self-hostable;  |  WSS   |  (Linux X11 v1;   |
|   Android =       +<------>+   forwards        +<------>+   Windows/Wayland |
|   skeleton)       |        |   ciphertext)     |        |   = skeleton/     |
|                   |        |                   |        |   roadmap)        |
|  - decode/display |        |  - rendezvous by  |        |  - capture        |
|  - input capture  |        |    pairing code   |        |  - input inject   |
|  - pairing UI     |        |  - no session     |        |  - approval UI    |
|  - identity keys  |        |    keys, ever     |        |  - banner + kill  |
+-------------------+        +-------------------+        |  - audit log      |
        ^                                                 +-------------------+
        |            direct / LAN connection (same protocol, no relay)
        +------------------------------------------------------------------+
```

### Host agent

Runs on the machine being controlled. Responsibilities:

- Generate and store the host identity key pair (private key never
  leaves the device; stored with OS-appropriate file permissions, and
  in the OS keystore where available — keystore integration is roadmap
  on some platforms).
- Present the pairing QR code / short code; show the approval prompt,
  the persistent "someone is connected" banner, and the kill switch.
- Capture the screen, encode frames, inject mouse/keyboard input.
- Enforce capability grants and the cooling-off policy for new
  controllers; write the hash-chained audit log.
- Terminate sessions immediately on kill, on approval revocation, or on
  policy violation (e.g. input received without the input capability).

### Controller

Runs on the machine doing the controlling. Responsibilities:

- Generate and store its own identity key pair; pin paired hosts'
  public keys after the user confirms the short authentication string.
- Decode and display frames; capture mouse, keyboard, and (roadmap)
  touch/pen input; send input events with physical scancodes plus a
  separate text channel, so keyboard layout differences do not corrupt
  typing (a long-standing complaint against incumbents).
- Show connection state honestly: direct vs relayed, encryption status,
  and the host identity it is talking to.

### Relay

A small, standalone, self-hostable server. Responsibilities — and only
these:

- Rendezvous: let a controller and host that present the same pairing
  rendezvous identifier find each other, then splice their connections.
- Forward bytes in both directions without decrypting, inspecting, or
  storing session content.
- Apply basic abuse controls to *itself* (connection rate limits,
  maximum message size, idle timeouts) so a public relay is not trivially
  turned into an open proxy. These protect the relay operator's
  bandwidth; they are not product tiers and do not exist on a relay you
  run for yourself unless you configure them.

The relay necessarily sees metadata: that two endpoints connected, when,
for how long, and roughly how much data flowed. It does not see screen
contents, keystrokes, or files. See the trust model below.

### Shared protocol library

Handshake, message framing, encryption, capability negotiation, and
audit-log formatting live in one shared library used by host, controller,
and (for framing only) the relay. One implementation of the security
path, reviewed once, used everywhere.

## Protocol

### Session establishment

1. **Rendezvous.** Controller and host connect to the relay (or directly
   on a LAN) and present a rendezvous identifier derived from the
   pairing code. The relay splices the two connections. The rendezvous
   identifier is not a credential: knowing it lets you *attempt* a
   handshake, nothing more.
2. **Handshake.** Both sides exchange ephemeral X25519 public keys and
   prove possession of their long-term identity keys by signing the
   handshake transcript. The controller checks the host identity against
   the key pinned at pairing time; a mismatch is a hard failure with a
   loud warning, never a silent "continue anyway" default.
3. **Key derivation.** Session keys are derived from the ephemeral
   X25519 shared secret via HKDF, with separate keys per direction.
   Ephemeral keys are discarded at session end (forward secrecy).
4. **Approval.** The host presents the controller's identity (name and
   fingerprint, paired vs brand-new) and requested capabilities. The
   session carries no screen data and accepts no input until approved,
   unless the controller is paired *and* unattended access was
   explicitly enabled for it. New controllers are subject to the
   cooling-off policy (see [SECURITY.md](SECURITY.md)).
5. **Steady state.** Encrypted messages flow in both directions (below).
6. **Teardown.** Either side may end the session at any time; the host
   kill switch ends it immediately and unconditionally. Both sides log
   the disconnect to the audit log where applicable.

### Message layer

Every post-handshake message is encrypted with ChaCha20-Poly1305:

- A per-direction key from the handshake; a nonce built from a
  monotonically increasing per-direction sequence number, so a nonce is
  never reused with the same key.
- The sequence number, direction, and session identifier are bound as
  associated data, so messages cannot be replayed, reordered silently,
  or reflected back at the sender.
- Receivers enforce a replay window and drop duplicates/out-of-window
  messages; authentication failure terminates the session rather than
  attempting recovery with attacker-controlled input.

Message types (v1 core, plus reserved types so later features do not
break the wire format):

| Type | Direction | v1 |
|---|---|---|
| `hello` / capability negotiation | both | Yes |
| `approval_request` / `approval_result` | both | Yes |
| `frame` (encoded screen frame + geometry + cursor) | host → controller | Yes (JPEG) |
| `input_pointer` (absolute position, buttons, wheel) | controller → host | Yes |
| `input_key` (physical scancode + modifiers) | controller → host | Yes |
| `input_text` (Unicode text, IME-friendly) | controller → host | Yes |
| `ping` / `pong` (liveness, latency estimate) | both | Yes |
| `session_end` (with reason) | both | Yes |
| `clipboard` | both | Reserved — roadmap |
| `file_offer` / `file_chunk` | both | Reserved — roadmap |
| `audio` (Opus) | both | Reserved — roadmap |
| `input_pen`, `input_touch`, `input_gamepad` | controller → host | Reserved — roadmap |

Unknown message types are ignored (and logged), never treated as fatal,
so newer controllers can talk to older hosts with graceful feature
loss. Capability negotiation at `hello` time decides which types each
side will actually send.

### Video in v1 — and why it changes

v1 sends **JPEG frames**: each frame is a self-contained image. That is
deliberately boring — no codec state to desynchronise, trivial to debug,
works everywhere — and deliberately temporary. JPEG has no inter-frame
compression, so bandwidth is high and latency is whatever the network
gives you. It is suitable for support/admin work, not gaming.

The frame message carries codec identifier, dimensions, and timing
metadata from day one, so v2 can negotiate hardware H.264 (and AV1
where available) inside the same encrypted message layer. HDR, 10-bit,
4:4:4 chroma, and high refresh rates are roadmap negotiation options,
with explicit fallback rather than silent colour wash-out. **None of
H.264/AV1/HDR is in v1.**

### Input model

- **Pointer:** absolute coordinates normalised to the host display,
  button state, wheel deltas. Relative-mouse mode (for games) is
  roadmap.
- **Keyboard:** physical scancodes (position-based) as the primary
  channel, so shortcuts land where fingers expect; a separate Unicode
  text channel for IME/composed input. Layout is negotiated, not
  assumed.
- **Touch/pen/gamepad:** reserved message types; Android controller and
  pen pressure/tilt are roadmap. v1 does not claim them.

## Transport: WebSocket now, WebRTC next, QUIC later

### v1 — WebSocket (WSS through the relay, or direct)

- One ordered, reliable stream per session; messages framed as above.
- Traverses corporate proxies and captive portals better than UDP;
  relay splicing is trivial; TLS to the relay protects metadata in
  transit (session content is already end-to-end encrypted).
- Costs: TCP head-of-line blocking and no built-in NAT traversal —
  hence the relay as the default path, direct connection where the
  host is reachable (LAN, VPN, port-forward).

### v2 — WebRTC

- ICE/STUN/TURN for NAT traversal, with the GX6 relay able to act as
  the TURN/rendezvous point you self-host; DTLS-SRTP for media,
  data channels for input/control.
- The GX6 session encryption and identity pinning remain *inside* —
  WebRTC is transport, not a substitute for the pairing/approval model.
- Enables a browser controller later without a second protocol.

### v4 — QUIC (optional)

- Multiplexed streams + datagrams, TLS 1.3, connection migration.
  Attractive for latency, but QUIC has no built-in NAT traversal or
  browser peer-to-peer story, so it complements rather than replaces
  WebRTC. Only pursued if measurements justify it.

The protocol-abstraction rule: nothing above the transport may assume
TCP ordering or WebSocket framing. If a feature only works on one
transport, it is designed wrong.

## Capture and input per OS

| Platform | Capture | Input | v1 status |
|---|---|---|---|
| Linux X11 | X11 screen capture (shared-memory where available) | XTest / uinput fallback | **Primary v1 host** (pending integration verification) |
| Linux Wayland | PipeWire + xdg-desktop-portal ScreenCast/RemoteDesktop, per-monitor streams, restore tokens | Portal `Notify*` events; uinput only where permitted | **Roadmap — no portal capture yet.** Wayland compositors rightly forbid silent global capture; GX6 will use the consent-based portal path, not workarounds. |
| Windows | DXGI Desktop Duplication (GPU texture, cursor shape); Windows.Graphics.Capture fallback; service + per-session agent for login/UAC secure desktop | `SendInput` with scancodes; `SendSAS` for Ctrl+Alt+Del | **Skeleton only** |
| Android (controller) | MediaCodec hardware decode | Touch/trackpad modes, floating keyboard, pen | **Skeleton only** |
| Android (host) | MediaProjection (per-session consent; secure surfaces stay blank) | Accessibility `dispatchGesture` | **Roadmap**, with platform limits stated honestly |
| macOS (host) | ScreenCaptureKit | CGEvent | **Roadmap** |

Login-screen and lock-screen control is hard on every platform (secure
desktops, compositor consent, DRM/KMS capture on Linux) and is treated
as its own roadmap item per platform — v1 does not claim it.

## Relay trust model

What the relay **can** do:

- See that two endpoints rendezvoused, when, for how long, and the
  approximate volume/timing of ciphertext.
- Refuse or drop connections (availability is the relay operator's
  choice — run your own if that matters).
- Attempt to connect a controller to the wrong host, or inject bytes.

What the relay **cannot** do:

- Read screen contents, keystrokes, clipboard, or files — it never
  holds session keys.
- Impersonate a paired host — the controller verifies the host identity
  key pinned at pairing; a substituted key fails the handshake loudly.
- Inject input or frames — ChaCha20-Poly1305 authentication fails on
  any tampered, replayed, or reflected message, and the session ends.
- Learn long-term identity private keys — they never leave the devices.

Residual risks are metadata analysis and denial of service, both
mitigated by self-hosting and by direct/LAN connections. Full threat
model: [SECURITY.md](SECURITY.md).

## Audit log

The host keeps a local, append-only audit log: timestamp, controller
identity fingerprint, capabilities granted, approval outcome,
connect/disconnect, kill-switch use, and (roadmap) file-transfer hashes.
Each entry includes the hash of the previous entry (a hash chain), so
deleting or editing history is detectable. The log stays on the host by
default; export to syslog/SIEM is roadmap and always opt-in. The relay
keeps no session-content log because it has no session content.

## What is intentionally not here

- No account system, licence server, or telemetry pipeline — by design,
  not by omission.
- No chat/video-conferencing/RMM suite. GX6 Remote does remote desktop;
  scope creep is how free tools become bloated paid suites.
- No cloud dependency. Every component runs on hardware you control.
