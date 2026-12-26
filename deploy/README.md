# GX6 Remote — connect from outside home

Created by GeniusX6 (Adhip Pandey). Completely free and unlimited.

Your PC host + relay stay at home. Your phone connects in from anywhere.
**Every option below keeps the session end-to-end encrypted** (X25519 +
ChaCha20-Poly1305): a relay, tunnel or VPS only forwards ciphertext and
cannot read your screen, inject input, or impersonate your PC. TLS
(`wss://`) additionally protects connection metadata.

## ★ Pick for most people: Cloudflare Tunnel (free, no port-forward)

No router changes, no public IP needed, works behind CGNAT.

**Quick tunnel (no account, address changes each restart)** — on the PC:

```sh
# install cloudflared once (Linux example; see Cloudflare docs for your OS)
# then, with GX6 relay already running on port 8876:
cloudflared tunnel --url http://localhost:8876
```

It prints `https://xxxx.trycloudflare.com`. In the Android app use:

```
Relay:     wss://xxxx.trycloudflare.com
Device ID: (same as at home)
Code:      (same 6-digit code)
```

Host keeps connecting locally (`ws://127.0.0.1:8876`) — only the phone
uses the tunnel. Restarting cloudflared changes the address; update the
app relay field when it does.

**Permanent address (free Cloudflare account + a domain you own):**
see `cloudflared-config.yml` in this folder. You get e.g.
`wss://remote.yourdomain.com` forever.

## Option 2: Tailscale (free personal, private)

Install Tailscale on the PC and the phone, sign in to the same account.
In the app: `ws://100.x.x.x:8876` using the PC's Tailscale IP
(`tailscale ip -4` on the PC). Nothing is exposed to the public
internet. Downside: Tailscale app must run on the phone.

## Option 3: Self-host the relay on a free VPS

Oracle Cloud Always Free (or any small VPS) + a domain:

```sh
# on the VPS
git clone https://github.com/Geniusx6techtips/gx6-remote.git
cd gx6-remote
python3 -m gx6remote.cli relay --host 127.0.0.1 --port 8765
# put Caddy (deploy/Caddyfile) or nginx (deploy/nginx.conf) in front for TLS
```

Then **both** ends use the public relay — host connects *out*, so no
home port-forward either:

```sh
# on the home PC
python3 -m gx6remote.cli host --relay wss://relay.yourdomain.com
# Android app relay field: wss://relay.yourdomain.com
```

## Option 4: Port-forward — last resort, not recommended

Forwarding the relay port on your router exposes it to constant internet
scanning. The pairing code is rate-limited and sessions are E2E, but you
lose the "nothing public" safety of options 1–3. If you must: never use
`--approve-all`, rotate the pairing code often, keep host approval on,
and put TLS in front. Prefer 1–3.

## QR / deep link

The host prints a deep link on startup (pairing code deliberately NOT
included, so a photographed QR cannot connect by itself):

```
gx6remote://connect?device=GX6-XXXX-XXXX&relay=wss%3A%2F%2Fremote.example.com
```

Turn it into a QR code with any QR generator; scanning fills relay +
device in the app, you still type the 6-digit code.
`python3 -m gx6remote.cli pair --relay wss://remote.example.com` prints one.

## Safety checklist for outside-home use

- Keep host approval ON for new controllers (no `--approve-all` on a
  public relay/tunnel).
- Rotate the 6-digit code; short `--code-ttl` when not expecting yourself.
- Kill switch: create `~/GX6-Remote/PAUSED` on the PC, or Kill in the app.
- Audit log on the PC records every session (hash-chained).
