"""gx6-remote command line: relay | host | pair | status | check-update.

Credit: GeniusX6 (Adhip Pandey). MIT licence.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import urllib.request

from . import protocol as proto
from .audit import verify as verify_audit
from .host import HostAgent
from . import __version__
from .relay import Relay
from .updates import check_update_manual, maybe_notify_in_background

DEFAULT_HOME = os.path.expanduser("~/GX6-Remote")


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(
        prog="gx6-remote",
        description="GX6 Remote: free, unlimited remote desktop. "
                    "No accounts, no time limits. By GeniusX6 (Adhip Pandey).")
    parser.add_argument("--version", action="version",
                        version=f"GX6 Remote {__version__} "
                                "(GeniusX6 (Adhip Pandey))")
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("relay", help="run the relay + web controller")
    p.add_argument("--host", default="0.0.0.0")
    p.add_argument("--port", type=int, default=8765)
    p.add_argument("--cooling-off", type=float, default=10.0,
                   help="anti-scam cooling-off seconds (default 10)")
    p.add_argument("--audit", default=os.path.join(DEFAULT_HOME, "relay-audit.jsonl"))

    p = sub.add_parser("host", help="share this computer")
    p.add_argument("--relay", default="ws://127.0.0.1:8765")
    p.add_argument("--device", default=None)
    p.add_argument("--code", default=None, help="6-digit pairing code")
    p.add_argument("--demo", action="store_true",
                   help="synthetic demo desktop instead of the real screen")
    p.add_argument("--approve-all", action="store_true",
                   help="auto-approve controllers (demo / trusted setups only)")
    p.add_argument("--fps", type=int, default=10)
    p.add_argument("--width", type=int, default=1280)
    p.add_argument("--height", type=int, default=800)
    p.add_argument("--audit", default=os.path.join(DEFAULT_HOME, "host-audit.jsonl"))
    p.add_argument("--inbox", default=os.path.join(DEFAULT_HOME, "inbox"))
    p.add_argument("--paused-file", default=os.path.join(DEFAULT_HOME, "PAUSED"))
    p.add_argument("--code-ttl", type=int, default=600,
                   help="pairing code lifetime seconds (default 600)")

    p = sub.add_parser("pair", help="print a fresh device ID + pairing code")
    p.add_argument("--device", default=None)
    p.add_argument("--relay", default=None,
                   help="relay URL to embed in the gx6remote:// deep link "
                        "(e.g. wss://remote.example.com)")

    p = sub.add_parser("status", help="relay status / audit verification")
    p.add_argument("--relay", default="http://127.0.0.1:8765")
    p.add_argument("--audit", default=None, help="verify this audit JSONL chain")

    sub.add_parser("check-update",
                   help="check GitHub Releases for a newer GX6 Remote "
                        "(notify + link only; never installs silently)")

    args = parser.parse_args(argv)

    if args.command == "check-update":
        return check_update_manual()

    if args.command == "pair":
        device = args.device or proto.generate_device_id()
        print(f"Device ID:    {device}")
        print(f"Pairing code: {proto.generate_pairing_code()}")
        print("Start the host with these, then give them to the controller. "
              "Codes expire (10 min default) and are rate-limited.")
        if args.relay:
            print(f"Deep link (QR-able, code NOT included): "
                  f"{proto.connect_deep_link(device, args.relay)}")
        return 0

    if args.command == "status":
        if args.audit:
            ok, count, message = verify_audit(args.audit)
            print(f"audit {args.audit}: {'OK' if ok else 'BROKEN'} "
                  f"({count} records) -- {message}")
            return 0 if ok else 1
        try:
            with urllib.request.urlopen(args.relay.rstrip("/") + "/status",
                                        timeout=5) as resp:
                print(json.dumps(json.loads(resp.read()), indent=2))
        except OSError as exc:
            print(f"relay not reachable at {args.relay}: {exc}", file=sys.stderr)
            return 1
        return 0

    if args.command == "relay":
        maybe_notify_in_background(DEFAULT_HOME)
        relay = Relay(args.host, args.port, audit_path=args.audit,
                      cooling_off=args.cooling_off).start()
        print(f"GX6 Remote relay on http://{args.host}:{relay.port}/")
        print("Web controller is served at / -- open it on any phone or PC.")
        print("Free forever. No accounts, no limits. Ctrl-C to stop.")
        try:
            relay._thread.join()
        except KeyboardInterrupt:
            relay.stop()
        return 0

    if args.command == "host":
        maybe_notify_in_background(DEFAULT_HOME)
        agent = HostAgent(
            relay_url=args.relay, device_id=args.device,
            pairing_code=args.code, demo=args.demo,
            approve_all=args.approve_all, fps=args.fps,
            width=args.width if not args.demo else 960,
            height=args.height if not args.demo else 540,
            audit_path=args.audit, inbox=args.inbox,
            paused_file=args.paused_file, code_ttl=args.code_ttl)
        agent.connect()
        print("Waiting for a controller... Ctrl-C to stop. "
              f"Kill switch: create {args.paused_file}")
        try:
            agent.run()
        except KeyboardInterrupt:
            agent.stop()
        return 0
    return 2


if __name__ == "__main__":
    raise SystemExit(main())
