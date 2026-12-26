"""GX6 Remote relay: pairing, approval, and opaque ciphertext forwarding.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

The relay is deliberately dumb and blind:
  * No accounts. No limits. No session time caps. Ever.
  * It stores only a SHA-256 hash of the 6-digit pairing code, with expiry.
  * Pairing attempts are rate-limited (lockout after repeated failures).
  * A new controller needs explicit host approval, with a cooling-off delay
    and an anti-scam warning, unless the host opted into --approve-all or
    the controller key is already paired.
  * After approval it forwards binary frames byte-for-byte.  Those frames
    are ChaCha20-Poly1305 ciphertext; the relay cannot read screens, input,
    clipboard or files, and it never tries.
"""
from __future__ import annotations

import base64
import hmac
import json
import os
import secrets
import socket
import socketserver
import threading
import time

from . import ws as wsmod
from .audit import AuditLog
from .crypto import fingerprint
from .protocol import hash_pairing_code, now_iso

ANTI_SCAM = (
    "STOP. If someone phoned or messaged you and told you to install GX6 "
    "Remote or read out a code, this is a scam -- hang up and do not "
    "approve. Real banks, police and tech companies never ask for remote "
    "access. Only approve if YOU started this session."
)
MAX_PAIRING_FAILURES = 5
LOCKOUT_SECONDS = 60
DEFAULT_CODE_TTL = 600  # pairing codes live 10 minutes by default


class Device:
    def __init__(self, device_id, conn, pubkey, code_hash, expires_at,
                 approve_all, paired_pubkeys):
        self.device_id = device_id
        self.conn = conn
        self.pubkey = pubkey                  # bytes
        self.code_hash = code_hash
        self.expires_at = expires_at
        self.approve_all = approve_all
        self.paired_pubkeys = set(paired_pubkeys)  # base64 strings
        self.failures = 0
        self.locked_until = 0.0
        self.controller = None                # active Controller or None
        self.pending = {}                     # session_id -> Controller
        self.lock = threading.Lock()


class Controller:
    def __init__(self, conn, pubkey_b64, controller_id):
        self.conn = conn
        self.pubkey_b64 = pubkey_b64
        self.controller_id = controller_id
        self.session_id = None
        self.device = None


class Relay:
    def __init__(self, host="0.0.0.0", port=8765, controller_html=None,
                 audit_path=None, cooling_off=10.0):
        self.host, self.port = host, port
        self.cooling_off = cooling_off
        self.audit = AuditLog(audit_path)
        self.devices: dict[str, Device] = {}
        self._lock = threading.Lock()
        self._html = controller_html
        self._server = None
        self._thread = None

    # ------------------------------------------------------------ serving
    def start(self):
        relay = self

        class Handler(socketserver.BaseRequestHandler):
            def handle(self):
                relay._handle(self.request)

        class Server(socketserver.ThreadingMixIn, socketserver.TCPServer):
            daemon_threads = True
            allow_reuse_address = True

        self._server = Server((self.host, self.port), Handler)
        self.port = self._server.server_address[1]
        self._thread = threading.Thread(target=self._server.serve_forever,
                                        daemon=True)
        self._thread.start()
        self.audit.log("relay_start", port=self.port)
        return self

    def stop(self):
        if self._server:
            self._server.shutdown()
            self._server.server_close()
            self._server = None

    def status(self) -> dict:
        with self._lock:
            devices = list(self.devices.values())
        return {
            "service": "gx6-remote relay", "free": True, "limits": None,
            "devices_online": len(devices),
            "sessions_active": sum(1 for d in devices if d.controller),
            "time": now_iso(),
        }

    def _controller_html(self) -> bytes:
        if self._html and os.path.exists(self._html):
            with open(self._html, "rb") as fh:
                return fh.read()
        default = os.path.join(os.path.dirname(__file__), "..",
                               "controller", "index.html")
        if os.path.exists(default):
            with open(default, "rb") as fh:
                return fh.read()
        return b"<h1>GX6 Remote</h1><p>controller/index.html not found</p>"

    # ----------------------------------------------------------- handling
    def _handle(self, sock: socket.socket):
        try:
            sock.settimeout(30)
            method, path, headers = wsmod.read_http_request(sock)
            route = path.split("?", 1)[0]
            if "websocket" in headers.get("upgrade", "").lower():
                if route != "/ws":
                    self._http(sock, 404, b"not found")
                    return
                conn = wsmod.server_handshake(sock, headers)
                query = dict(p.split("=", 1) for p in
                             path.split("?", 1)[1].split("&") if "=" in p) \
                    if "?" in path else {}
                role, device_id = query.get("role"), query.get("device", "")
                if role == "host":
                    self._host_loop(conn, device_id)
                elif role == "controller":
                    self._controller_loop(conn, device_id)
                else:
                    conn.send_text(json.dumps(
                        {"type": "error", "error": "role must be host|controller"}))
                    conn.close()
                return
            if route in ("/", "/index.html"):
                self._http(sock, 200, self._controller_html(),
                           "text/html; charset=utf-8")
            elif route in ("/health", "/status"):
                self._http(sock, 200, json.dumps(self.status()).encode(),
                           "application/json")
            else:
                self._http(sock, 404, b"not found")
        except (OSError, wsmod.WSClosed):
            pass
        finally:
            try:
                sock.close()
            except OSError:
                pass

    @staticmethod
    def _http(sock, code, body, content_type="text/plain"):
        reason = {200: "OK", 404: "Not Found"}[code]
        head = (f"HTTP/1.1 {code} {reason}\r\nContent-Type: {content_type}\r\n"
                f"Content-Length: {len(body)}\r\nConnection: close\r\n"
                "Cache-Control: no-store\r\n\r\n")
        sock.sendall(head.encode() + body)

    @staticmethod
    def _send_json(conn, obj):
        conn.send_text(json.dumps(obj))

    @staticmethod
    def _recv_json(conn, timeout=30):
        opcode, payload = conn.recv_message(timeout=timeout)
        if opcode != wsmod.OP_TEXT:
            raise wsmod.WSClosed("expected JSON control message")
        return json.loads(payload.decode())

    # --------------------------------------------------------------- host
    def _host_loop(self, conn, device_id):
        device = None
        try:
            msg = self._recv_json(conn)
            if msg.get("type") != "register" or not device_id:
                self._send_json(conn, {"type": "error", "error": "register first"})
                return
            pubkey = base64.b64decode(msg["pubkey"])
            if len(pubkey) != 32:
                raise ValueError("bad host pubkey")
            ttl = min(int(msg.get("code_ttl", DEFAULT_CODE_TTL)), 86400)
            device = Device(
                device_id, conn, pubkey, str(msg["pairing_code_hash"]),
                time.time() + ttl, bool(msg.get("approve_all")),
                msg.get("paired_pubkeys", []))
            with self._lock:
                old = self.devices.get(device_id)
                self.devices[device_id] = device
            if old is not None:
                try:
                    old.conn.close()
                except Exception:
                    pass
            self.audit.log("host_registered", device=device_id,
                           host_key=fingerprint(pubkey),
                           approve_all=device.approve_all)
            self._send_json(conn, {"type": "registered", "device_id": device_id,
                                   "code_ttl": ttl})
            # Host control loop: session decisions + opaque forwarding.
            while True:
                opcode, payload = conn.recv_message(timeout=None)
                if opcode == wsmod.OP_BINARY:
                    with device.lock:
                        peer = device.controller
                    if peer is not None:
                        peer.conn.send_binary(payload)  # ciphertext, untouched
                    continue
                msg = json.loads(payload.decode())
                if msg.get("type") == "session_decision":
                    self._on_decision(device, msg)
                elif msg.get("type") == "session_close":
                    self._end_session(device, "host closed session")
                elif msg.get("type") == "refresh_code":
                    with device.lock:
                        device.code_hash = str(msg["pairing_code_hash"])
                        device.expires_at = time.time() + min(
                            int(msg.get("code_ttl", DEFAULT_CODE_TTL)), 86400)
                        device.failures = 0
                        device.locked_until = 0
                    self.audit.log("pairing_code_refreshed", device=device_id)
        except (OSError, wsmod.WSClosed, ValueError, KeyError,
                json.JSONDecodeError):
            pass
        finally:
            if device is not None:
                with self._lock:
                    if self.devices.get(device_id) is device:
                        del self.devices[device_id]
                self._end_session(device, "host disconnected", notify_host=False)
                self.audit.log("host_disconnected", device=device_id)
            conn.close()

    def _on_decision(self, device: Device, msg: dict):
        session_id = msg.get("session_id")
        with device.lock:
            controller = device.pending.pop(session_id, None)
        if controller is None:
            return
        if not msg.get("approved"):
            self.audit.log("session_rejected", device=device.device_id,
                           session=session_id)
            self._send_json(controller.conn,
                            {"type": "session_rejected",
                             "error": "host did not approve this session"})
            controller.conn.close()
            return
        with device.lock:
            if device.controller is not None:
                busy = True
            else:
                device.controller = controller
                controller.device = device
                controller.session_id = session_id
                busy = False
        if busy:
            self._send_json(controller.conn,
                            {"type": "error", "error": "device busy"})
            controller.conn.close()
            return
        self.audit.log("session_established", device=device.device_id,
                       session=session_id,
                       controller_key=fingerprint(
                           base64.b64decode(controller.pubkey_b64)))
        # Host first, so it can derive keys before the controller can send.
        self._send_json(device.conn, {
            "type": "session_established", "session_id": session_id,
            "controller_pubkey": controller.pubkey_b64})
        self._send_json(controller.conn, {
            "type": "session_established", "session_id": session_id,
            "host_pubkey": base64.b64encode(device.pubkey).decode()})

    def _end_session(self, device: Device, reason: str, notify_host=True):
        with device.lock:
            controller, device.controller = device.controller, None
            pending = list(device.pending.values())
            device.pending.clear()
        for c in pending:
            try:
                self._send_json(c.conn, {"type": "error", "error": reason})
                c.conn.close()
            except Exception:
                pass
        if controller is not None:
            self.audit.log("session_ended", device=device.device_id,
                           session=controller.session_id, reason=reason)
            try:
                self._send_json(controller.conn,
                                {"type": "session_closed", "reason": reason})
            except Exception:
                pass
            controller.conn.close()
            if notify_host:
                try:
                    self._send_json(device.conn,
                                    {"type": "session_closed", "reason": reason})
                except Exception:
                    pass

    # --------------------------------------------------------- controller
    def _controller_loop(self, conn, device_id):
        controller = None
        try:
            msg = self._recv_json(conn)
            if msg.get("type") != "request_session":
                self._send_json(conn, {"type": "error",
                                       "error": "request_session first"})
                return
            pubkey_b64 = str(msg["controller_pubkey"])
            if len(base64.b64decode(pubkey_b64)) != 32:
                raise ValueError("bad controller pubkey")
            with self._lock:
                device = self.devices.get(device_id)
            if device is None:
                self._send_json(conn, {"type": "error",
                                       "error": "device offline or unknown"})
                return
            # --- pairing code check: expiry + rate limit + constant time
            now = time.time()
            with device.lock:
                locked = now < device.locked_until
                expired = now > device.expires_at
                code_ok = hmac.compare_digest(
                    hash_pairing_code(device_id, str(msg.get("pairing_code", ""))),
                    device.code_hash)
                if not locked and not expired and not code_ok:
                    device.failures += 1
                    if device.failures >= MAX_PAIRING_FAILURES:
                        device.locked_until = now + LOCKOUT_SECONDS
                        device.failures = 0
                elif code_ok and not locked and not expired:
                    device.failures = 0
            if locked:
                self.audit.log("pairing_locked_out", device=device_id)
                self._send_json(conn, {"type": "error", "error":
                                       "too many wrong codes; try again later"})
                return
            if expired:
                self._send_json(conn, {"type": "error", "error":
                                       "pairing code expired; ask host for a new one"})
                return
            if not code_ok:
                self.audit.log("pairing_failed", device=device_id)
                self._send_json(conn, {"type": "error",
                                       "error": "wrong pairing code"})
                return

            controller = Controller(conn, pubkey_b64,
                                    str(msg.get("controller_id", "controller")))
            session_id = secrets.token_hex(8)
            controller.session_id = session_id
            paired = pubkey_b64 in device.paired_pubkeys
            auto = paired or device.approve_all
            with device.lock:
                device.pending[session_id] = controller
            self.audit.log("session_requested", device=device_id,
                           session=session_id, paired=paired, auto=auto)
            if not auto:
                # Anti-scam cooling-off: warn the controller side, and give
                # the human at the host time to think before approval can
                # take effect (the decision is only forwarded after this).
                self._send_json(conn, {
                    "type": "waiting_approval",
                    "anti_scam": ANTI_SCAM,
                    "cooling_off_seconds": self.cooling_off,
                    "message": "Waiting for the person at the host computer "
                               "to approve. " + ANTI_SCAM})
                if self.cooling_off > 0:
                    time.sleep(self.cooling_off)
            self._send_json(device.conn, {
                "type": "session_request", "session_id": session_id,
                "controller_pubkey": pubkey_b64,
                "controller_id": controller.controller_id,
                "paired": paired, "auto_approve": auto,
                "anti_scam": ANTI_SCAM})
            # Forward controller ciphertext to the host until close.  Before
            # establishment this loop simply waits (recv blocks); any binary
            # sent early is dropped because there is no session yet.
            while True:
                opcode, payload = conn.recv_message(timeout=None)
                if opcode == wsmod.OP_BINARY:
                    with device.lock:
                        active = device.controller is controller
                    if active:
                        device.conn.send_binary(payload)  # ciphertext only
                    continue
                msg = json.loads(payload.decode())
                if msg.get("type") == "session_close":
                    break
        except (OSError, wsmod.WSClosed, ValueError, KeyError,
                json.JSONDecodeError):
            pass
        finally:
            if controller is not None and controller.device is not None:
                self._end_session(controller.device, "controller disconnected")
            elif controller is not None:
                # Still pending: withdraw the request.
                with self._lock:
                    device = self.devices.get(device_id)
                if device is not None:
                    with device.lock:
                        device.pending.pop(controller.session_id, None)
            conn.close()


def serve(host="0.0.0.0", port=8765, **kwargs) -> Relay:
    return Relay(host, port, **kwargs).start()
