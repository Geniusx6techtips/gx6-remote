"""Live phone-keyboard typing: host must turn text events into real keys.

Regression: UinputSink used to ignore kind="text", so Android live typing
(and the old type box) never reached a Wayland/uinput host.
Credit: GeniusX6 (Adhip Pandey). MIT licence.
"""
import os
import string
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from gx6remote.input_linux import (  # noqa: E402
    INTER_KEY_S, KEY_HOLD_S, SHIFT_SETTLE_S, TEXT_KEY_MAP, UinputSink)
from gx6remote.protocol import validate_input  # noqa: E402


class FakeUinput(UinputSink):
    """UinputSink without /dev/uinput: record emitted evdev events."""

    def __init__(self):
        import threading
        self.events = []
        self.sleeps = []
        self._lock = threading.Lock()
        self._sleep = self.sleeps.append
        self._key_down_at = {}
        self.caps_lock = False
        self._closed = False

    def _emit(self, ev_type, code, value):
        self.events.append((ev_type, code, value))

    def _sync(self):
        pass


class TestTextKeyMap(unittest.TestCase):
    def test_all_printable_ascii_mapped(self):
        for ch in string.printable.strip():
            if ch in "\x0b\x0c":
                continue
            self.assertIn(ch, TEXT_KEY_MAP, repr(ch))

    def test_shift_pairs(self):
        self.assertEqual(TEXT_KEY_MAP["a"], (30, False))
        self.assertEqual(TEXT_KEY_MAP["A"], (30, True))
        self.assertEqual(TEXT_KEY_MAP["1"], (2, False))
        self.assertEqual(TEXT_KEY_MAP["!"], (2, True))
        self.assertEqual(TEXT_KEY_MAP[" "], (57, False))
        self.assertEqual(TEXT_KEY_MAP["\n"], (28, False))


class TestUinputTyping(unittest.TestCase):
    def test_text_event_types_live(self):
        sink = FakeUinput()
        sink.apply(validate_input({"kind": "text", "text": "Hi!"}))
        downs = [c for (t, c, v) in sink.events if t == 1 and v == 1]
        # Shift held across H...! run? No: i is unshifted, so shift
        # toggles: Shift, H(35), i(23), Shift, !(2)
        self.assertEqual(downs, [42, 35, 23, 42, 2])
        # Human-like timing present: settle + hold + gap sleeps.
        self.assertIn(SHIFT_SETTLE_S, sink.sleeps)
        self.assertIn(KEY_HOLD_S, sink.sleeps)
        self.assertIn(INTER_KEY_S, sink.sleeps)

    def test_unmapped_chars_skipped_not_mistyped(self):
        sink = FakeUinput()
        sink.apply({"kind": "text", "text": "a😀b"})
        downs = [c for (t, c, v) in sink.events if t == 1 and v == 1]
        self.assertEqual(downs, [30, 48])  # a, b — emoji skipped


if __name__ == "__main__":
    unittest.main()


def decode(events, caps=False):
    """Simulate a US-layout compositor reading the evdev stream."""
    rev = {}
    for ch, (code, shift) in TEXT_KEY_MAP.items():
        rev.setdefault(code, {})[shift] = ch
    out, shift = [], False
    for ev_type, code, value in events:
        if ev_type != 1 or value != 1:
            if ev_type == 1 and code == 42:
                shift = bool(value)
            continue
        if code == 42:
            shift = True
            continue
        pair = rev.get(code, {})
        ch = pair.get(shift) or pair.get(False)
        if ch is not None and caps and ch.isalpha():
            ch = ch.swapcase()
        out.append(ch)
    return "".join(out)


class TestExactCharset(unittest.TestCase):
    def test_full_printable_ascii_roundtrip(self):
        text = "".join(chr(c) for c in range(32, 127))
        sink = FakeUinput()
        sink.apply({"kind": "text", "text": text})
        self.assertEqual(decode(sink.events), text)

    def test_password_like_string_roundtrip(self):
        text = "P@ssw0rd!#$%^&*()_+-=[]{};':" + chr(34) + ",./<>?`~|" + chr(92)
        sink = FakeUinput()
        sink.apply({"kind": "text", "text": text})
        self.assertEqual(decode(sink.events), text)

    def test_caps_lock_letters_still_exact(self):
        sink = FakeUinput()
        sink.caps_lock = True
        sink.apply({"kind": "text", "text": "AbC!d"})
        self.assertEqual(decode(sink.events, caps=True), "AbC!d")

    def test_shift_held_across_run(self):
        sink = FakeUinput()
        sink.apply({"kind": "text", "text": "ABC!@"})
        shift_downs = [1 for (t, c, v) in sink.events
                       if t == 1 and c == 42 and v == 1]
        self.assertEqual(len(shift_downs), 1)
