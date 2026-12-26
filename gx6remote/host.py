"""GX6 Remote Linux host agent.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

Connects out to a relay (no inbound ports, works behind NAT), registers a
device ID + public key + pairing-code hash, waits for a controller, asks
the human to approve (unless --approve-all / paired key), then streams
E2E-encrypted frames and applies E2E-encrypted input.

Safety: privacy blank toggle, PAUSED kill-switch file, in-session kill
message, anti-scam approval banner, hash-chained audit log.
"""
from __future__ import annotations

import base64
import json
import os
import threading
import time

from . import protocol as proto
from . import ws as wsmod
from .audit import AuditLog
from .capture import (DemoDesktop, FfmpegCapture, SpectacleCapture,
                      blank_jpeg, pipewire_args, x11grab_args)
from .crypto import derive_session, fingerprint, generate_keypair, x25519
from .input_linux import Clipboard, choose_sink
from .relay import ANTI_SCAM


class HostAgent:
    def __init__(self, relay_url="ws://127.0.0.1:8765", device_id=None,
                 pairing_code=None, demo=False, approve_all=False,
                 approval_callback=None, audit_path=None, inbox=None,
                 paused_file=None, fps=10, width=960, height=540,
                 paired_pubkeys=None, code_ttl=600, display=None,
                 keypair=None, log=print):
        self.relay_url = relay_url
        self.device_id = device_id or proto.generate_device_id()
        self.pairing_code = pairing_code or proto.generate_pairing_code()
        self.demo = demo
        self.approve_all = approve_all
        self.approval_callback = approval_callback
        self.audit = AuditLog(audit_path)
        self.inbox = inbox or os.path.expanduser("~/GX6-Remote/inbox")
        self.paused_file = paused_file or os.path.expanduser("~/GX6-Remote/PAUSED")
        self.fps, self.width, self.height = fps, width, height
        self.paired_pubkeys = paired_pubkeys or []
        self.code_ttl = code_ttl
        self.display = display or os.environ.get("DISPLAY", ":0")
        self.log = log
        self.private_key, self.public_key = keypair or generate_keypair()
        self.desktop = DemoDesktop(width, height) if demo else None
        self.sink, self.sink_desc = choose_sink(
            demo=demo, desktop=self.desktop, width=width, height=height,
            display=self.display)
        self.clipboard = Clipboard()
        self.privacy_blank = False
        self.session_active = False
        self.frames_sent = 0
        self.files_received = []
        self._conn = None
        self._send_cipher = None
        self._recv_cipher = None
        self._session_id = None
        self._stop = threading.Event()
        self._frame_thread = None
        self._early_blobs = []  # ciphertext that beat session_established
        self._capture = None
        self._send_lock = threading.Lock()  # seal+send must be atomic

    # ------------------------------------------------------------- connect
    def connect(self):
        host, port, _ = wsmod.parse_ws_url(self.relay_url)
        path = f"/ws?role=host&device={self.device_id}"
        self._conn = wsmod.client_connect(host, port, path,
                                 secure=wsmod.is_secure_url(self.relay_url))
        self._conn.send_text(json.dumps({
            "type": "register",
            "pubkey": base64.b64encode(self.public_key).decode(),
            "pairing_code_hash": proto.hash_pairing_code(
                self.device_id, self.pairing_code),
            "code_ttl": self.code_ttl,
            "approve_all": self.approve_all,
            "paired_pubkeys": self.paired_pubkeys,
        }))
        opcode, payload = self._conn.recv_message(timeout=10)
        msg = json.loads(payload.decode())
        if msg.get("type") != "registered":
            raise RuntimeError(f"relay refused registration: {msg}")
        self.audit.log("host_registered", device=self.device_id,
                       host_key=fingerprint(self.public_key), demo=self.demo,
                       input_backend=self.sink_desc)
        self.log(f"GX6 Remote host ready. Device ID: {self.device_id}  "
                 f"Pairing code: {self.pairing_code} "
                 f"(expires in {self.code_ttl // 60} min)")
        self.log(f"Input backend: {self.sink_desc}")
        self.log("Android deep link (code not included): "
                 + proto.connect_deep_link(self.device_id, self.relay_url))
        return self

    def refresh_pairing_code(self, code=None):
        self.pairing_code = code or proto.generate_pairing_code()
        self._conn.send_text(json.dumps({
            "type": "refresh_code",
            "pairing_code_hash": proto.hash_pairing_code(
                self.device_id, self.pairing_code),
            "code_ttl": self.code_ttl}))
        self.log(f"New pairing code: {self.pairing_code}")
        return self.pairing_code

    # ---------------------------------------------------------------- run
    def run(self, timeout=None):
        """Main loop. Blocks; run in a thread for tests/demo."""
        if self._conn is None:
            self.connect()
        deadline = time.time() + timeout if timeout else None
        while not self._stop.is_set():
            if deadline and time.time() > deadline:
                break
            try:
                opcode, payload = self._conn.recv_message(timeout=1.0)
            except TimeoutError:
                continue
            except (OSError, wsmod.WSClosed):
                break
            if opcode == wsmod.OP_BINARY:
                if self._recv_cipher is None:
                    self._early_blobs.append(payload)
                else:
                    self._on_ciphertext(payload)
                continue
            msg = json.loads(payload.decode())
            kind = msg.get("type")
            if kind == "session_request":
                self._on_session_request(msg)
            elif kind == "session_established":
                self._on_established(msg)
            elif kind == "session_closed":
                self._on_session_closed(msg.get("reason", ""))
        self._end_session_local("host loop ended")

    def stop(self):
        self._stop.set()
        if self._conn:
            try:
                self._conn.send_text(json.dumps({"type": "session_close"}))
            except Exception:
                pass
            self._conn.close()

    # ------------------------------------------------------------- session
    def _on_session_request(self, msg):
        controller_fp = fingerprint(base64.b64decode(msg["controller_pubkey"]))
        auto = bool(msg.get("auto_approve")) or self.approve_all
        self.audit.log("session_request", device=self.device_id,
                       session=msg["session_id"], controller_key=controller_fp,
                       paired=bool(msg.get("paired")), auto=auto)
        # Host banner state: always logged, always shown to the human.
        self.log("=" * 64)
        self.log(f"REMOTE SESSION REQUEST from {msg.get('controller_id')} "
                 f"(key {controller_fp})")
        self.log(ANTI_SCAM)
        self.log("=" * 64)
        if auto:
            approved = True
            self.log("Auto-approved (--approve-all or paired key).")
        elif self.approval_callback is not None:
            approved = bool(self.approval_callback(msg))
        else:
            answer = input("Approve this session? Type YES to approve: ")
            approved = answer.strip() == "YES"
        self.audit.log("session_decision", device=self.device_id,
                       session=msg["session_id"], approved=approved)
        self._conn.send_text(json.dumps({
            "type": "session_decision", "session_id": msg["session_id"],
            "approved": approved}))

    def _on_established(self, msg):
        controller_pub = base64.b64decode(msg["controller_pubkey"])
        shared = x25519(self.private_key, controller_pub)
        self._send_cipher, self._recv_cipher = derive_session(
            shared, self.public_key, controller_pub, role="host")
        self._session_id = msg["session_id"]
        self.session_active = True
        self.audit.log("session_established", device=self.device_id,
                       session=self._session_id,
                       controller_key=fingerprint(controller_pub))
        self.log(f"Session established ({self._session_id}). "
                 f"Create {self.paused_file} or send kill to end it.")
        early, self._early_blobs = self._early_blobs, []
        for blob in early:
            self._on_ciphertext(blob)
        self._frame_thread = threading.Thread(target=self._frame_loop,
                                              daemon=True)
        self._frame_thread.start()

    def _on_session_closed(self, reason):
        self.audit.log("session_closed", device=self.device_id,
                       session=self._session_id, reason=reason)
        self.log(f"Session closed: {reason}")
        self._end_session_local(reason)

    def _end_session_local(self, reason):
        self.session_active = False
        self._send_cipher = self._recv_cipher = None
        self._session_id = None
        if self._capture:
            self._capture.stop()
            self._capture = None

    # -------------------------------------------------------------- frames
    def _next_frame_jpeg(self) -> bytes | None:
        if self.privacy_blank:
            return blank_jpeg(self.width, self.height)
        if self.demo:
            return self.desktop.render_jpeg()
        if self._capture is None:
            import shutil
            if os.environ.get("WAYLAND_DISPLAY") and shutil.which("spectacle"):
                # KDE Wayland bridge (~2-3 fps) until portal capture (v2).
                # pipewire_args needs a portal-granted node; x11grab on
                # Xwayland is black. Spectacle grabs the real desktop.
                self._capture = SpectacleCapture(self.width, self.height).start()
                self.log("Capture: spectacle bridge (Wayland/KDE, ~2-3 fps)")
            elif os.environ.get("WAYLAND_DISPLAY") and shutil.which("gst-launch-1.0"):
                self._capture = FfmpegCapture(pipewire_args(fps=self.fps)).start()
            else:
                args = x11grab_args(self.display, self.width, self.height,
                                    fps=self.fps)
                self._capture = FfmpegCapture(args).start()
        return self._capture.next_frame(timeout=5)

    def _frame_loop(self):
        interval = 1.0 / max(1, self.fps)
        assembler_note = None
        while self.session_active and not self._stop.is_set():
            if os.path.exists(self.paused_file):
                self.audit.log("kill_switch_paused_file", device=self.device_id)
                self.log(f"PAUSED kill-switch file present ({self.paused_file}); "
                         "ending session.")
                try:
                    self._conn.send_text(json.dumps({"type": "session_close"}))
                except Exception:
                    pass
                self._end_session_local("PAUSED kill switch")
                break
            started = time.time()
            try:
                jpeg = self._next_frame_jpeg()
            except Exception as exc:  # capture failure must not kill agent
                assembler_note = str(exc)
                jpeg = blank_jpeg(self.width, self.height,
                                  f"Capture error: {exc}"[:60])
            if jpeg:
                header = {"type": proto.FRAME, "seq": self.frames_sent,
                          "width": self.width, "height": self.height,
                          "format": "jpeg", "privacy": self.privacy_blank}
                if self.demo:
                    header["demo_state"] = self.desktop.state()
                try:
                    self._send_encrypted(header, jpeg)
                except OSError:
                    break  # connection went away mid-frame
                self.frames_sent += 1
            elapsed = time.time() - started
            if elapsed < interval:
                time.sleep(interval - elapsed)

    def _send_encrypted(self, header: dict, payload: bytes = b""):
        # Seal and send under one lock: replay counters must arrive in
        # order even though the frame thread and reply paths both send.
        with self._send_lock:
            if self._send_cipher is None or self._conn is None:
                return
            blob = self._send_cipher.seal(
                proto.encode_message(header, payload),
                aad=self._session_id.encode())
            self._conn.send_binary(blob)

    # -------------------------------------------------------------- inbound
    def _on_ciphertext(self, blob: bytes):
        try:
            plaintext = self._recv_cipher.open(
                blob, aad=self._session_id.encode())
            header, payload = proto.decode_message(plaintext)
        except (ValueError, KeyError) as exc:
            self.audit.log("bad_ciphertext_dropped", device=self.device_id,
                           error=str(exc))
            return
        kind = header.get("type")
        try:
            if kind == proto.INPUT:
                event = proto.validate_input(header["event"])
                self.sink.apply(event)
            elif kind == proto.CLIPBOARD:
                self.clipboard.set(proto.validate_clipboard(header))
                self.audit.log("clipboard_received", device=self.device_id,
                               chars=len(header.get("text", "")))
            elif kind == proto.FILE_CHUNK_T:
                self._on_file_chunk(header, payload)
            elif kind == proto.PRIVACY:
                self.privacy_blank = bool(header.get("blank"))
                self.audit.log("privacy_blank", device=self.device_id,
                               blank=self.privacy_blank)
                self.log(f"Privacy blank: {self.privacy_blank}")
            elif kind == proto.KILL:
                self.audit.log("kill_message", device=self.device_id)
                self.log("Kill message received; ending session.")
                self._conn.send_text(json.dumps({"type": "session_close"}))
                self._end_session_local("kill message")
            elif kind == proto.HELLO:
                self._send_encrypted({"type": proto.STATE,
                                      "input_backend": self.sink_desc,
                                      "demo": self.demo,
                                      "privacy": self.privacy_blank})
        except (ValueError, KeyError, OSError) as exc:
            self.audit.log("inbound_error", device=self.device_id,
                           kind=str(kind), error=str(exc))

    _assembler = None

    def _on_file_chunk(self, header, payload):
        if self._assembler is None:
            self._assembler = proto.FileAssembler()
        result = self._assembler.add(header, payload)
        if result is None:
            return
        name, data = result  # SHA-256 already verified by the assembler
        os.makedirs(self.inbox, exist_ok=True)
        path = os.path.join(self.inbox, name)
        if os.path.exists(path):
            stem, ext = os.path.splitext(name)
            path = os.path.join(self.inbox, f"{stem}-{int(time.time())}{ext}")
        with open(path, "wb") as fh:
            fh.write(data)
        self.files_received.append(path)
        self.audit.log("file_received", device=self.device_id,
                       name=os.path.basename(path), size=len(data))
        self.log(f"File received: {path} ({len(data)} bytes, SHA-256 verified)")
        self._send_encrypted({"type": proto.FILE_DONE,
                              "name": os.path.basename(path), "size": len(data)})
