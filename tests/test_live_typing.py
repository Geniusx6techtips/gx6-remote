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

from gx6remote.input_linux import TEXT_KEY_MAP, UinputSink  # noqa: E402
from gx6remote.protocol import validate_input  # noqa: E402


class FakeUinput(UinputSink):
    """UinputSink without /dev/uinput: record emitted evdev events."""

    def __init__(self):
        self.events = []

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
        # Shift, H(35), i(23), Shift, !(2)
        self.assertEqual(downs, [42, 35, 23, 42, 2])

    def test_unmapped_chars_skipped_not_mistyped(self):
        sink = FakeUinput()
        sink.apply({"kind": "text", "text": "a😀b"})
        downs = [c for (t, c, v) in sink.events if t == 1 and v == 1]
        self.assertEqual(downs, [30, 48])  # a, b — emoji skipped


if __name__ == "__main__":
    unittest.main()
