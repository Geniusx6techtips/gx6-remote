"""Minimal RFC 6455 WebSocket server + client. Standard library only.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

Supports: HTTP Upgrade handshake, text/binary frames, client masking,
ping/pong, close, and reassembly of fragmented messages.  No extensions
(no permessage-deflate) -- frames are relayed opaquely anyway.
"""
from __future__ import annotations

import base64
import hashlib
import os
import socket
import ssl
import struct
import threading

GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
OP_CONT, OP_TEXT, OP_BINARY, OP_CLOSE, OP_PING, OP_PONG = 0, 1, 2, 8, 9, 10
MAX_MESSAGE = 32 * 1024 * 1024  # generous ceiling; frames/files are chunked


class WSClosed(Exception):
    pass


def accept_key(client_key: str) -> str:
    digest = hashlib.sha1((client_key + GUID).encode()).digest()
    return base64.b64encode(digest).decode()


def encode_frame(opcode: int, payload: bytes, mask: bool = False,
                 fin: bool = True, mask_key: bytes | None = None) -> bytes:
    header = bytearray()
    header.append((0x80 if fin else 0) | opcode)
    mask_bit = 0x80 if mask else 0
    n = len(payload)
    if n < 126:
        header.append(mask_bit | n)
    elif n <= 0xFFFF:
        header.append(mask_bit | 126)
        header += struct.pack(">H", n)
    else:
        header.append(mask_bit | 127)
        header += struct.pack(">Q", n)
    if mask:
        key = mask_key or os.urandom(4)
        header += key
        payload = _apply_mask(payload, key)
    return bytes(header) + payload


def _apply_mask(payload: bytes, key: bytes) -> bytes:
    if not payload:
        return payload
    repeated = (key * ((len(payload) + 3) // 4))[:len(payload)]
    return (int.from_bytes(payload, "little") ^
            int.from_bytes(repeated, "little")).to_bytes(len(payload), "little")


def decode_frame_header(buf: bytes):
    """Parse a frame header from buf. Returns (fin, opcode, masked, length,
    header_len) or None if more bytes are needed. Used by tests."""
    if len(buf) < 2:
        return None
    fin = bool(buf[0] & 0x80)
    opcode = buf[0] & 0x0F
    masked = bool(buf[1] & 0x80)
    length = buf[1] & 0x7F
    pos = 2
    if length == 126:
        if len(buf) < pos + 2:
            return None
        length = struct.unpack(">H", buf[pos:pos + 2])[0]
        pos += 2
    elif length == 127:
        if len(buf) < pos + 8:
            return None
        length = struct.unpack(">Q", buf[pos:pos + 8])[0]
        pos += 8
    if masked:
        pos += 4
    return fin, opcode, masked, length, pos


class WSConnection:
    """A WebSocket over an already-connected socket."""

    def __init__(self, sock: socket.socket, is_client: bool = False):
        self.sock = sock
        self.is_client = is_client  # clients must mask everything they send
        self._buf = b""
        self._send_lock = threading.Lock()
        self.closed = False
        self.peer = sock.getpeername() if sock else None

    # -- low level ------------------------------------------------------
    def _read_exact(self, n: int) -> bytes:
        while len(self._buf) < n:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise WSClosed("connection closed by peer")
            self._buf += chunk
        out, self._buf = self._buf[:n], self._buf[n:]
        return out

    def _read_frame(self):
        head = self._read_exact(2)
        fin = bool(head[0] & 0x80)
        opcode = head[0] & 0x0F
        masked = bool(head[1] & 0x80)
        length = head[1] & 0x7F
        if length == 126:
            length = struct.unpack(">H", self._read_exact(2))[0]
        elif length == 127:
            length = struct.unpack(">Q", self._read_exact(8))[0]
        if length > MAX_MESSAGE:
            raise WSClosed(f"frame too large: {length}")
        mask_key = self._read_exact(4) if masked else None
        payload = self._read_exact(length) if length else b""
        if mask_key:
            payload = _apply_mask(payload, mask_key)
        return fin, opcode, payload

    def _send_frame(self, opcode: int, payload: bytes) -> None:
        frame = encode_frame(opcode, payload, mask=self.is_client)
        with self._send_lock:
            self.sock.sendall(frame)

    # -- public ---------------------------------------------------------
    def send_text(self, text: str) -> None:
        self._send_frame(OP_TEXT, text.encode())

    def send_binary(self, data: bytes) -> None:
        self._send_frame(OP_BINARY, data)

    def send_ping(self, data: bytes = b"gx6") -> None:
        self._send_frame(OP_PING, data)

    def close(self, code: int = 1000, reason: str = "") -> None:
        if self.closed:
            return
        self.closed = True
        try:
            self._send_frame(OP_CLOSE, struct.pack(">H", code) + reason.encode()[:120])
        except OSError:
            pass
        try:
            self.sock.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass
        try:
            self.sock.close()
        except OSError:
            pass

    def recv_message(self, timeout: float | None = None):
        """Return (opcode, payload) for the next complete data message.

        Ping is answered with pong transparently. Raises WSClosed on close
        or EOF, socket.timeout on timeout.
        """
        self.sock.settimeout(timeout)
        fragments, frag_opcode = [], None
        total = 0
        while True:
            fin, opcode, payload = self._read_frame()
            if opcode == OP_PING:
                self._send_frame(OP_PONG, payload)
                continue
            if opcode == OP_PONG:
                continue
            if opcode == OP_CLOSE:
                self.closed = True
                raise WSClosed("close frame received")
            if opcode in (OP_TEXT, OP_BINARY):
                if fin:
                    return opcode, payload
                fragments, frag_opcode, total = [payload], opcode, len(payload)
                continue
            if opcode == OP_CONT:
                fragments.append(payload)
                total += len(payload)
                if total > MAX_MESSAGE:
                    raise WSClosed("message too large")
                if fin:
                    return frag_opcode, b"".join(fragments)
                continue
            raise WSClosed(f"unknown opcode {opcode}")


# ---------------------------------------------------------------- handshake
def read_http_request(sock: socket.socket):
    """Read an HTTP request head. Returns (method, path, headers dict lower)."""
    data = b""
    while b"\r\n\r\n" not in data:
        chunk = sock.recv(4096)
        if not chunk:
            raise WSClosed("EOF during HTTP request")
        data += chunk
        if len(data) > 65536:
            raise WSClosed("HTTP request head too large")
    head = data.split(b"\r\n\r\n", 1)[0].decode("iso-8859-1")
    lines = head.split("\r\n")
    method, path = lines[0].split(" ", 2)[0], lines[0].split(" ", 2)[1]
    headers = {}
    for line in lines[1:]:
        if ":" in line:
            k, v = line.split(":", 1)
            headers[k.strip().lower()] = v.strip()
    return method, path, headers


def server_handshake(sock: socket.socket, headers: dict) -> WSConnection:
    key = headers.get("sec-websocket-key")
    if not key or "websocket" not in headers.get("upgrade", "").lower():
        raise WSClosed("not a WebSocket upgrade request")
    response = (
        "HTTP/1.1 101 Switching Protocols\r\n"
        "Upgrade: websocket\r\n"
        "Connection: Upgrade\r\n"
        f"Sec-WebSocket-Accept: {accept_key(key)}\r\n\r\n"
    )
    sock.sendall(response.encode())
    return WSConnection(sock, is_client=False)


def client_connect(host: str, port: int, path: str,
                   timeout: float = 10.0, secure: bool = False) -> WSConnection:
    """Connect a WebSocket client. secure=True wraps TLS (wss://) with
    certificate + hostname verification, so a host/controller can reach a
    relay behind Cloudflare Tunnel / Caddy / nginx / a VPS reverse proxy.
    Session content is E2E-encrypted either way; TLS protects metadata."""
    sock = socket.create_connection((host, port), timeout=timeout)
    if secure:
        ctx = ssl.create_default_context()
        sock = ctx.wrap_socket(sock, server_hostname=host)
    key = base64.b64encode(os.urandom(16)).decode()
    request = (
        f"GET {path} HTTP/1.1\r\n"
        f"Host: {host}" + (f":{port}" if port not in (80, 443) else "") + "\r\n"
        "Upgrade: websocket\r\n"
        "Connection: Upgrade\r\n"
        f"Sec-WebSocket-Key: {key}\r\n"
        "Sec-WebSocket-Version: 13\r\n\r\n"
    )
    sock.sendall(request.encode())
    data = b""
    while b"\r\n\r\n" not in data:
        chunk = sock.recv(4096)
        if not chunk:
            raise WSClosed("EOF during handshake")
        data += chunk
    head = data.split(b"\r\n\r\n", 1)[0].decode("iso-8859-1")
    if "101" not in head.split("\r\n", 1)[0]:
        raise WSClosed(f"handshake refused: {head.splitlines()[0]}")
    if accept_key(key).lower() not in head.lower():
        raise WSClosed("bad Sec-WebSocket-Accept")
    conn = WSConnection(sock, is_client=True)
    leftover = data.split(b"\r\n\r\n", 1)[1]
    if leftover:
        conn._buf = leftover
    return conn


def parse_ws_url(url: str):
    """ws://host:port/path or wss://host/path -> (host, port, path).

    wss:// defaults to 443 and means TLS (see client_connect secure=True
    and is_secure_url). The relay itself speaks plain ws on localhost/LAN;
    TLS is terminated by Cloudflare Tunnel / Caddy / nginx in front of it.
    """
    secure = url.startswith("wss://")
    if not secure and not url.startswith("ws://"):
        raise ValueError(f"unsupported URL: {url}")
    rest = url[6:] if secure else url[5:]
    hostport, _, path = rest.partition("/")
    path = "/" + path if path else "/"
    if ":" in hostport:
        host, port = hostport.rsplit(":", 1)
        return host, int(port), path
    return hostport, 443 if secure else 80, path


def is_secure_url(url: str) -> bool:
    return url.startswith("wss://")
