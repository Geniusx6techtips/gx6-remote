"""GX6 Remote wire protocol: message schemas and input mapping.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

E2E plaintext framing (inside the AEAD ciphertext, so the relay never sees
any of this):  4-byte big-endian header length || JSON header || raw payload.
Frames carry JPEG bytes as payload; file chunks carry raw bytes; everything
else is header-only JSON.
"""
from __future__ import annotations

import hashlib
import json
import os
import secrets
import string
import time
from urllib.parse import quote

VERSION = 1
MAX_CLIPBOARD = 1_000_000
MAX_FILE = 512 * 1024 * 1024
FILE_CHUNK = 256 * 1024

# Message types (header["type"])
HELLO, FRAME, INPUT, CLIPBOARD, FILE_CHUNK_T, FILE_DONE = (
    "hello", "frame", "input", "clipboard", "file_chunk", "file_done")
PRIVACY, KILL, STATE, PING = "privacy", "kill", "state", "ping"


def encode_message(header: dict, payload: bytes = b"") -> bytes:
    head = json.dumps({**header, "v": VERSION}, separators=(",", ":")).encode()
    return len(head).to_bytes(4, "big") + head + payload


def decode_message(data: bytes) -> tuple[dict, bytes]:
    if len(data) < 4:
        raise ValueError("message too short")
    head_len = int.from_bytes(data[:4], "big")
    if head_len > 1_000_000 or 4 + head_len > len(data):
        raise ValueError("bad header length")
    header = json.loads(data[4:4 + head_len])
    if not isinstance(header, dict) or "type" not in header:
        raise ValueError("header missing type")
    return header, data[4 + head_len:]


# ---------------------------------------------------------------- pairing --
def generate_device_id() -> str:
    """e.g. GX6-4F8K-29QD -- short enough to read over the phone."""
    alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"  # no look-alikes
    part = lambda: "".join(secrets.choice(alphabet) for _ in range(4))
    return f"GX6-{part()}-{part()}"


def generate_pairing_code() -> str:
    return f"{secrets.randbelow(1_000_000):06d}"


def hash_pairing_code(device_id: str, code: str) -> str:
    """The relay only ever stores this hash, never the code itself."""
    return hashlib.sha256(f"{device_id}:{code}".encode()).hexdigest()


# ------------------------------------------------------------------ input --
# Browser KeyboardEvent.code -> Linux evdev key code (input-event-codes.h)
KEY_CODES = {
    "Escape": 1, "Digit1": 2, "Digit2": 3, "Digit3": 4, "Digit4": 5,
    "Digit5": 6, "Digit6": 7, "Digit7": 8, "Digit8": 9, "Digit9": 10,
    "Digit0": 11, "Minus": 12, "Equal": 13, "Backspace": 14, "Tab": 15,
    "KeyQ": 16, "KeyW": 17, "KeyE": 18, "KeyR": 19, "KeyT": 20, "KeyY": 21,
    "KeyU": 22, "KeyI": 23, "KeyO": 24, "KeyP": 25, "BracketLeft": 26,
    "BracketRight": 27, "Enter": 28, "ControlLeft": 29, "KeyA": 30,
    "KeyS": 31, "KeyD": 32, "KeyF": 33, "KeyG": 34, "KeyH": 35, "KeyJ": 36,
    "KeyK": 37, "KeyL": 38, "Semicolon": 39, "Quote": 40, "Backquote": 41,
    "ShiftLeft": 42, "Backslash": 43, "KeyZ": 44, "KeyX": 45, "KeyC": 46,
    "KeyV": 47, "KeyB": 48, "KeyN": 49, "KeyM": 50, "Comma": 51,
    "Period": 52, "Slash": 53, "ShiftRight": 54, "AltLeft": 56,
    "Space": 57, "CapsLock": 58, "F1": 59, "F2": 60, "F3": 61, "F4": 62,
    "F5": 63, "F6": 64, "F7": 65, "F8": 66, "F9": 67, "F10": 68,
    "F11": 87, "F12": 88, "ControlRight": 97, "AltRight": 100,
    "Home": 102, "ArrowUp": 103, "PageUp": 104, "ArrowLeft": 105,
    "ArrowRight": 106, "End": 107, "ArrowDown": 108, "PageDown": 109,
    "Insert": 110, "Delete": 111, "MetaLeft": 125, "MetaRight": 126,
}
# Browser code -> xdotool keysym (fallback input path)
XDOTOOL_KEYS = {
    "Enter": "Return", "Escape": "Escape", "Backspace": "BackSpace",
    "Tab": "Tab", "Space": "space", "ArrowUp": "Up", "ArrowDown": "Down",
    "ArrowLeft": "Left", "ArrowRight": "Right", "Delete": "Delete",
    "Home": "Home", "End": "End", "PageUp": "Prior", "PageDown": "Next",
    "ShiftLeft": "Shift_L", "ShiftRight": "Shift_R",
    "ControlLeft": "Control_L", "ControlRight": "Control_R",
    "AltLeft": "Alt_L", "AltRight": "Alt_R", "MetaLeft": "Super_L",
    "Minus": "minus", "Equal": "equal", "Comma": "comma", "Period": "period",
    "Slash": "slash", "Semicolon": "semicolon", "Quote": "apostrophe",
    "BracketLeft": "bracketleft", "BracketRight": "bracketright",
    "Backslash": "backslash", "Backquote": "grave",
}
BUTTONS = {"left": 0x110, "right": 0x111, "middle": 0x112}  # BTN_LEFT etc.


def _clamp01(v) -> float:
    return max(0.0, min(1.0, float(v)))


def validate_input(event) -> dict:
    """Validate + normalise one input event. Raises ValueError if malformed.

    Coordinates are normalised 0..1 so any controller screen size maps onto
    any host resolution.  Touch events are mapped to mouse events here.
    """
    if not isinstance(event, dict):
        raise ValueError("input event must be an object")
    kind = event.get("kind")

    if kind == "touch":  # touch -> mouse mapping
        phase = event.get("phase")
        if phase not in ("start", "move", "end"):
            raise ValueError("bad touch phase")
        x, y = _clamp01(event["x"]), _clamp01(event["y"])
        if phase == "move":
            return {"kind": "mouse_move", "x": x, "y": y}
        return {"kind": "mouse_button", "button": "left",
                "down": phase == "start", "x": x, "y": y}

    if kind == "mouse_move":
        return {"kind": kind, "x": _clamp01(event["x"]), "y": _clamp01(event["y"])}
    if kind == "mouse_button":
        if event.get("button") not in BUTTONS:
            raise ValueError("bad mouse button")
        out = {"kind": kind, "button": event["button"],
               "down": bool(event.get("down"))}
        if "x" in event and "y" in event:
            out["x"], out["y"] = _clamp01(event["x"]), _clamp01(event["y"])
        return out
    if kind == "wheel":
        return {"kind": kind,
                "dx": max(-10, min(10, int(event.get("dx", 0)))),
                "dy": max(-10, min(10, int(event.get("dy", 0))))}
    if kind == "key":
        code = str(event.get("code", ""))
        if code not in KEY_CODES and not code.startswith("F"):
            raise ValueError(f"unknown key code {code!r}")
        return {"kind": kind, "code": code,
                "evdev": KEY_CODES.get(code),
                "down": bool(event.get("down")),
                "text": str(event.get("text", ""))[:8]}
    if kind == "text":
        text = str(event.get("text", ""))
        if len(text) > 4096:
            raise ValueError("text input too long")
        return {"kind": kind, "text": text}
    raise ValueError(f"unknown input kind {kind!r}")


def xdotool_key(code: str, text: str = "") -> str | None:
    if code in XDOTOOL_KEYS:
        return XDOTOOL_KEYS[code]
    if code.startswith("Key") and len(code) == 4:
        return code[3].lower()
    if code.startswith("Digit") and len(code) == 6:
        return code[5]
    if code.startswith("F") and code[1:].isdigit():
        return code
    return text if len(text) == 1 else None


# -------------------------------------------------------------- clipboard --
def validate_clipboard(header: dict) -> str:
    text = header.get("text", "")
    if not isinstance(text, str) or len(text) > MAX_CLIPBOARD:
        raise ValueError("clipboard text missing or too large")
    return text


# ------------------------------------------------------------------ files --
def safe_filename(name: str) -> str:
    base = os.path.basename(str(name)).strip()
    base = "".join(c for c in base if c not in '<>:"/\\|?*\x00')
    return base or "received-file"


def chunk_file(name: str, data: bytes, chunk_size: int = FILE_CHUNK):
    """Yield (header, payload) messages for one file transfer."""
    if len(data) > MAX_FILE:
        raise ValueError("file too large")
    transfer_id = secrets.token_hex(8)
    digest = hashlib.sha256(data).hexdigest()
    total = max(1, (len(data) + chunk_size - 1) // chunk_size)
    for i in range(total):
        yield ({"type": FILE_CHUNK_T, "transfer_id": transfer_id,
                "name": safe_filename(name), "index": i, "total": total,
                "size": len(data), "sha256": digest},
               data[i * chunk_size:(i + 1) * chunk_size])


class FileAssembler:
    """Reassembles chunked file transfers and verifies SHA-256."""

    def __init__(self):
        self._transfers: dict[str, dict] = {}

    def add(self, header: dict, payload: bytes):
        """Returns (name, bytes) when a transfer completes, else None."""
        tid = str(header.get("transfer_id", ""))
        total, index = int(header["total"]), int(header["index"])
        size = int(header["size"])
        if not tid or total < 1 or total > 100000 or not (0 <= index < total):
            raise ValueError("bad file chunk header")
        if size > MAX_FILE:
            raise ValueError("file too large")
        t = self._transfers.setdefault(tid, {
            "name": safe_filename(header.get("name", "file")),
            "total": total, "size": size,
            "sha256": str(header.get("sha256", "")), "parts": {}})
        if t["total"] != total or t["sha256"] != str(header.get("sha256", "")):
            raise ValueError("inconsistent file chunk headers")
        t["parts"][index] = payload
        if len(t["parts"]) < total:
            return None
        data = b"".join(t["parts"][i] for i in range(total))
        del self._transfers[tid]
        if len(data) != size:
            raise ValueError("file size mismatch")
        if hashlib.sha256(data).hexdigest() != t["sha256"]:
            raise ValueError("file SHA-256 mismatch -- transfer corrupted")
        return t["name"], data


def now_iso() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%S%z", time.localtime())


def connect_deep_link(device_id: str, relay_url: str) -> str:
    """gx6remote://connect deep link (Android app). Deliberately does NOT
    include the pairing code: a link/QR can be forwarded or photographed,
    so the 6-digit code is still typed by the human. Put this link in a QR
    code with any QR generator to scan-to-fill relay + device."""
    return ("gx6remote://connect?device=" + quote(device_id, safe="")
            + "&relay=" + quote(relay_url, safe=""))
