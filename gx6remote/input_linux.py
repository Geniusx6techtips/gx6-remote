"""Linux input injection for the GX6 Remote host. Standard library only.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

Backends, best first:
  1. /dev/uinput  -- kernel virtual mouse+keyboard (works on X11 & Wayland,
                     needs write permission, usually via the `input` group
                     or a udev rule).  NOT tested where the device is absent.
  2. xdotool      -- X11 only.
  3. X11 ctypes   -- XWarpPointer for moves (clicks via XTest if present).
  4. Demo sink    -- records/applies to the synthetic desktop; also the
                     safe fallback so a host never silently drops input.
"""
from __future__ import annotations

import ctypes
import fcntl
import os
import shutil
import struct
import subprocess

from .protocol import BUTTONS, xdotool_key

EV_SYN, EV_KEY, EV_REL, EV_ABS = 0x00, 0x01, 0x02, 0x03
REL_X, REL_Y, REL_WHEEL, REL_HWHEEL = 0x00, 0x01, 0x08, 0x06
ABS_X, ABS_Y = 0x00, 0x01
SYN_REPORT = 0
ABS_MAX = 32767

# uinput ioctls (linux/uinput.h)
def _iow(nr, size):
    return (1 << 30) | (size << 16) | (ord("U") << 8) | nr

UI_SET_EVBIT = _iow(100, 4)
UI_SET_KEYBIT = _iow(101, 4)
UI_SET_RELBIT = _iow(102, 4)
UI_SET_ABSBIT = _iow(103, 4)
UI_DEV_CREATE = (0 << 30) | (ord("U") << 8) | 1
UI_DEV_DESTROY = (0 << 30) | (ord("U") << 8) | 2


class DemoSink:
    """Virtual sink: applies input to a DemoDesktop (or just records it)."""
    name = "demo"

    def __init__(self, desktop=None):
        self.desktop = desktop
        self.events = []

    def apply(self, event: dict) -> None:
        self.events.append(event)
        if self.desktop is not None:
            self.desktop.apply_input(event)

    def close(self):
        pass


# char -> (evdev code, needs shift), US layout. Live typing from phones
# arrives as text events; uinput has no "type string", so map per char.
def _build_text_key_map():
    m = {}
    rows = [("1234567890", 2), ("qwertyuiop", 16), ("asdfghjkl", 30),
            ("zxcvbnm", 44)]
    for chars, first in rows:
        for i, ch in enumerate(chars):
            m[ch] = (first + i, False)
            if ch.isalpha():
                m[ch.upper()] = (first + i, True)
    shifted_digits = "!@#$%^&*()"
    for i, ch in enumerate(shifted_digits):
        m[ch] = (2 + i, True)
    plain = {" ": 57, "-": 12, "=": 13, "[": 26, "]": 27, ";": 39,
             "'": 40, "`": 41, "\\": 43, ",": 51, ".": 52, "/": 53,
             "\n": 28, "\r": 28, "\t": 15, "\x08": 14}
    shifted = {"_": 12, "+": 13, "{": 26, "}": 27, ":": 39, '"': 40,
               "~": 41, "|": 43, "<": 51, ">": 52, "?": 53}
    m.update({c: (code, False) for c, code in plain.items()})
    m.update({c: (code, True) for c, code in shifted.items()})
    return m


TEXT_KEY_MAP = _build_text_key_map()


class UinputSink:
    name = "uinput"

    def __init__(self, width=1920, height=1080):
        self.width, self.height = width, height
        self.fd = os.open("/dev/uinput", os.O_WRONLY | os.O_NONBLOCK)
        for ev in (EV_KEY, EV_REL, EV_ABS, EV_SYN):
            fcntl.ioctl(self.fd, UI_SET_EVBIT, ev)
        for code in list(BUTTONS.values()) + list(range(1, 128)):
            fcntl.ioctl(self.fd, UI_SET_KEYBIT, code)
        for rel in (REL_WHEEL, REL_HWHEEL):
            fcntl.ioctl(self.fd, UI_SET_RELBIT, rel)
        for axis in (ABS_X, ABS_Y):
            fcntl.ioctl(self.fd, UI_SET_ABSBIT, axis)
        # struct uinput_user_dev: name[80], id(4x u16), ff_effects_max u32,
        # absmax[64] s32, absmin[64], absfuzz[64], absflat[64]
        absmax = [0] * 64
        absmax[ABS_X] = absmax[ABS_Y] = ABS_MAX
        dev = struct.pack("<80sHHHHI", b"GX6 Remote virtual input",
                          0x03, 0x1234, 0x5678, 1, 0)
        dev += struct.pack("<64i", *absmax)
        dev += struct.pack("<64i", *([0] * 64)) * 3
        os.write(self.fd, dev)
        fcntl.ioctl(self.fd, UI_DEV_CREATE)

    def _emit(self, ev_type, code, value):
        # struct input_event: timeval (2x long) + type u16 + code u16 + value s32
        os.write(self.fd, struct.pack("<qqHHi", 0, 0, ev_type, code, value))

    def _sync(self):
        self._emit(EV_SYN, SYN_REPORT, 0)

    def apply(self, event: dict) -> None:
        kind = event["kind"]
        if kind in ("mouse_move", "mouse_button") and "x" in event:
            self._emit(EV_ABS, ABS_X, int(event["x"] * ABS_MAX))
            self._emit(EV_ABS, ABS_Y, int(event["y"] * ABS_MAX))
            self._sync()
        if kind == "mouse_button":
            self._emit(EV_KEY, BUTTONS[event["button"]],
                       1 if event["down"] else 0)
            self._sync()
        elif kind == "wheel":
            if event["dy"]:
                self._emit(EV_REL, REL_WHEEL, -event["dy"])
            if event["dx"]:
                self._emit(EV_REL, REL_HWHEEL, event["dx"])
            self._sync()
        elif kind == "key" and event.get("evdev"):
            self._emit(EV_KEY, event["evdev"], 1 if event["down"] else 0)
            self._sync()
        elif kind == "text":
            self._type_text(event.get("text", ""))

    def _tap(self, code, shift=False):
        if shift:
            self._emit(EV_KEY, 42, 1)  # KEY_LEFTSHIFT
        self._emit(EV_KEY, code, 1); self._sync()
        self._emit(EV_KEY, code, 0); self._sync()
        if shift:
            self._emit(EV_KEY, 42, 0); self._sync()

    def _type_text(self, text):
        """Type live phone-keyboard text via the US layout evdev map.

        Characters outside the map (most non-Latin scripts, emoji) are
        skipped rather than mistyped; clipboard send covers those.
        """
        for ch in text:
            mapped = TEXT_KEY_MAP.get(ch)
            if mapped is not None:
                self._tap(*mapped)

    def close(self):
        try:
            fcntl.ioctl(self.fd, UI_DEV_DESTROY)
        except OSError:
            pass
        os.close(self.fd)


class XdotoolSink:
    name = "xdotool"

    def __init__(self, width=1920, height=1080, display=None):
        self.width, self.height = width, height
        self.env = {**os.environ}
        if display:
            self.env["DISPLAY"] = display

    def _run(self, *args):
        subprocess.run(["xdotool", *args], env=self.env,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                       timeout=5)

    def apply(self, event: dict) -> None:
        kind = event["kind"]
        if kind in ("mouse_move", "mouse_button") and "x" in event:
            self._run("mousemove", str(int(event["x"] * self.width)),
                      str(int(event["y"] * self.height)))
        if kind == "mouse_button":
            button = {"left": "1", "middle": "2", "right": "3"}[event["button"]]
            self._run("mousedown" if event["down"] else "mouseup", button)
        elif kind == "wheel" and event["dy"]:
            self._run("click", "--repeat", str(abs(event["dy"])),
                      "5" if event["dy"] > 0 else "4")
        elif kind == "key":
            key = xdotool_key(event["code"], event.get("text", ""))
            if key:
                self._run("keydown" if event["down"] else "keyup", key)
        elif kind == "text" and event["text"]:
            self._run("type", "--delay", "0", event["text"])

    def close(self):
        pass


class X11WarpSink:
    """ctypes libX11: pointer warp always; click/key via libXtst if present."""
    name = "x11-ctypes"

    def __init__(self, width=1920, height=1080, display=None):
        self.width, self.height = width, height
        self.x11 = ctypes.CDLL("libX11.so.6")
        self.x11.XOpenDisplay.restype = ctypes.c_void_p
        self.display = self.x11.XOpenDisplay(
            display.encode() if display else None)
        if not self.display:
            raise RuntimeError("cannot open X display")
        self.root = self.x11.XDefaultRootWindow(ctypes.c_void_p(self.display))
        try:
            self.xtst = ctypes.CDLL("libXtst.so.6")
        except OSError:
            self.xtst = None

    def apply(self, event: dict) -> None:
        kind = event["kind"]
        if kind in ("mouse_move", "mouse_button") and "x" in event:
            self.x11.XWarpPointer(
                ctypes.c_void_p(self.display), 0, ctypes.c_ulong(self.root),
                0, 0, 0, 0, int(event["x"] * self.width),
                int(event["y"] * self.height))
            self.x11.XFlush(ctypes.c_void_p(self.display))
        if kind == "mouse_button" and self.xtst:
            button = {"left": 1, "middle": 2, "right": 3}[event["button"]]
            self.xtst.XTestFakeButtonEvent(
                ctypes.c_void_p(self.display), button,
                1 if event["down"] else 0, 0)
            self.x11.XFlush(ctypes.c_void_p(self.display))

    def close(self):
        self.x11.XCloseDisplay(ctypes.c_void_p(self.display))


def choose_sink(demo=False, desktop=None, width=1920, height=1080,
                display=None):
    """Return (sink, description). Never raises: falls back to demo sink."""
    if demo:
        return DemoSink(desktop), "demo virtual sink"
    if os.path.exists("/dev/uinput") and os.access("/dev/uinput", os.W_OK):
        try:
            return UinputSink(width, height), "/dev/uinput virtual device"
        except OSError as exc:
            note = f"uinput failed ({exc}); "
        else:
            note = ""
    else:
        note = "no writable /dev/uinput; "
    if shutil.which("xdotool"):
        return XdotoolSink(width, height, display), note + "xdotool (X11)"
    try:
        return X11WarpSink(width, height, display), note + "X11 ctypes warp"
    except Exception as exc:
        return DemoSink(desktop), note + f"no input backend ({exc}); recording only"


# ---------------------------------------------------------------- clipboard
class Clipboard:
    """xclip/xsel (X11) or wl-paste/wl-copy (Wayland) if present, else memory."""

    def __init__(self):
        self._memory = ""
        self.backend = ("wl" if shutil.which("wl-paste") else
                        "xclip" if shutil.which("xclip") else
                        "xsel" if shutil.which("xsel") else "memory")

    def get(self) -> str:
        cmds = {"wl": ["wl-paste", "--no-newline"],
                "xclip": ["xclip", "-selection", "clipboard", "-o"],
                "xsel": ["xsel", "--clipboard", "--output"]}
        if self.backend in cmds:
            try:
                out = subprocess.run(cmds[self.backend], capture_output=True,
                                     text=True, timeout=5)
                if out.returncode == 0:
                    return out.stdout
            except (OSError, subprocess.TimeoutExpired):
                pass
        return self._memory

    def set(self, text: str) -> None:
        self._memory = text
        cmds = {"wl": ["wl-copy"], "xclip": ["xclip", "-selection", "clipboard"],
                "xsel": ["xsel", "--clipboard", "--input"]}
        if self.backend in cmds:
            try:
                subprocess.run(cmds[self.backend], input=text.encode(),
                               timeout=5)
            except (OSError, subprocess.TimeoutExpired):
                pass
