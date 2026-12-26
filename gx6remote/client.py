"""GX6 Remote Python controller client (used by the demo and tests;
the browser controller in controller/index.html speaks the same protocol).

Credit: GeniusX6 (Adhip Pandey). MIT licence.
"""
from __future__ import annotations

import base64
import json
import queue
import threading

from . import protocol as proto
from . import ws as wsmod
from .crypto import derive_session, generate_keypair, x25519


class ControllerClient:
    def __init__(self, relay_url, device_id, pairing_code,
                 controller_id="python-controller", keypair=None):
        self.relay_url = relay_url
        self.device_id = device_id
        self.pairing_code = pairing_code
        self.controller_id = controller_id
        self.private_key, self.public_key = keypair or generate_keypair()
        self._conn = None
        self._send_cipher = None
        self._recv_cipher = None
        self.session_id = None
        self.waiting_message = None
        self._inbox: queue.Queue = queue.Queue()
        self._reader = None
        self.closed_reason = None
        self._send_lock = threading.Lock()

    def connect(self, timeout=15.0):
        host, port, _ = wsmod.parse_ws_url(self.relay_url)
        path = f"/ws?role=controller&device={self.device_id}"
        self._conn = wsmod.client_connect(host, port, path, timeout=timeout,
                                 secure=wsmod.is_secure_url(self.relay_url))
        self._conn.send_text(json.dumps({
            "type": "request_session",
            "pairing_code": self.pairing_code,
            "controller_pubkey": base64.b64encode(self.public_key).decode(),
            "controller_id": self.controller_id,
        }))
        # Control phase: waiting_approval / error / session_established.
        while True:
            opcode, payload = self._conn.recv_message(timeout=timeout)
            if opcode != wsmod.OP_TEXT:
                continue
            msg = json.loads(payload.decode())
            if msg.get("type") == "waiting_approval":
                self.waiting_message = msg
                continue
            if msg.get("type") == "session_established":
                host_pub = base64.b64decode(msg["host_pubkey"])
                shared = x25519(self.private_key, host_pub)
                self._send_cipher, self._recv_cipher = derive_session(
                    shared, host_pub, self.public_key, role="controller")
                self.session_id = msg["session_id"]
                break
            raise RuntimeError(msg.get("error", f"relay said: {msg}"))
        self._reader = threading.Thread(target=self._read_loop, daemon=True)
        self._reader.start()
        self.send_message({"type": proto.HELLO,
                           "controller_id": self.controller_id})
        return self

    def _read_loop(self):
        try:
            while True:
                opcode, payload = self._conn.recv_message(timeout=None)
                if opcode == wsmod.OP_BINARY:
                    plaintext = self._recv_cipher.open(
                        payload, aad=self.session_id.encode())
                    self._inbox.put(proto.decode_message(plaintext))
                else:
                    msg = json.loads(payload.decode())
                    if msg.get("type") == "session_closed":
                        self.closed_reason = msg.get("reason", "")
                        break
        except Exception as exc:  # noqa: BLE001 - surfaced via closed_reason
            self.closed_reason = self.closed_reason or str(exc)
        finally:
            self._inbox.put(None)

    # -------------------------------------------------------------- sending
    def send_message(self, header: dict, payload: bytes = b""):
        with self._send_lock:  # seal+send atomic: counters stay in order
            blob = self._send_cipher.seal(
                proto.encode_message(header, payload),
                aad=self.session_id.encode())
            self._conn.send_binary(blob)

    def send_input(self, event: dict):
        self.send_message({"type": proto.INPUT,
                           "event": proto.validate_input(event)})

    def send_text(self, text: str):
        self.send_input({"kind": "text", "text": text})

    def send_clipboard(self, text: str):
        self.send_message({"type": proto.CLIPBOARD, "text": text})

    def send_file(self, name: str, data: bytes):
        for header, chunk in proto.chunk_file(name, data):
            self.send_message(header, chunk)

    def set_privacy(self, blank: bool):
        self.send_message({"type": proto.PRIVACY, "blank": blank})

    def kill(self):
        self.send_message({"type": proto.KILL})

    # ------------------------------------------------------------- receiving
    def recv_message(self, timeout=10.0):
        item = self._inbox.get(timeout=timeout)
        if item is None:
            raise ConnectionError(f"session closed: {self.closed_reason}")
        return item

    def recv_frame(self, timeout=10.0):
        """Next (header, jpeg_bytes), skipping non-frame messages."""
        while True:
            header, payload = self.recv_message(timeout=timeout)
            if header.get("type") == proto.FRAME:
                return header, payload

    def close(self):
        try:
            if self._conn:
                self._conn.send_text(json.dumps({"type": "session_close"}))
        except Exception:
            pass
        if self._conn:
            self._conn.close()
