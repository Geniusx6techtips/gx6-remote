"""WebSocket framing + protocol/input mapping tests.
Credit: GeniusX6 (Adhip Pandey). MIT licence."""
import os
import socket
import sys
import threading
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from gx6remote import protocol as proto  # noqa: E402
from gx6remote import ws as wsmod  # noqa: E402


class TestWSFraming(unittest.TestCase):
    def test_accept_key_rfc6455(self):
        self.assertEqual(wsmod.accept_key("dGhlIHNhbXBsZSBub25jZQ=="),
                         "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=")

    def test_frame_lengths(self):
        for n in (0, 5, 125, 126, 1000, 70000):
            frame = wsmod.encode_frame(wsmod.OP_BINARY, b"x" * n)
            fin, opcode, masked, length, header_len = \
                wsmod.decode_frame_header(frame)
            self.assertTrue(fin)
            self.assertEqual((opcode, masked, length),
                             (wsmod.OP_BINARY, False, n))
            self.assertEqual(len(frame), header_len + n)

    def test_masked_roundtrip_over_socketpair(self):
        a, b = socket.socketpair()
        client = wsmod.WSConnection(a, is_client=True)
        server = wsmod.WSConnection(b, is_client=False)
        client.send_text("hello gx6")
        self.assertEqual(server.recv_message(timeout=2),
                         (wsmod.OP_TEXT, b"hello gx6"))
        server.send_binary(b"\x00\x01\x02" * 5000)
        opcode, payload = client.recv_message(timeout=2)
        self.assertEqual(payload, b"\x00\x01\x02" * 5000)

    def test_fragmentation_and_ping_pong(self):
        a, b = socket.socketpair()
        client = wsmod.WSConnection(a, is_client=True)
        server = wsmod.WSConnection(b, is_client=False)
        # Fragmented text: "hel" + "lo"
        a.sendall(wsmod.encode_frame(wsmod.OP_TEXT, b"hel", mask=True, fin=False))
        a.sendall(wsmod.encode_frame(wsmod.OP_CONT, b"lo", mask=True, fin=True))
        self.assertEqual(server.recv_message(timeout=2), (wsmod.OP_TEXT, b"hello"))
        # Ping from server is answered by client's recv loop with pong.
        server.send_ping(b"pingdata")
        client.send_text("after ping")  # forces client to process? no: server side
        # Read raw frame on server socket: should be pong then text, in order
        # only if client read the ping. Drive client recv in a thread.
        got = []
        t = threading.Thread(
            target=lambda: got.append(client.recv_message(timeout=2)), daemon=True)
        # The text was already queued; client will pong then block. Send another.
        t.start()
        server.send_text("second")
        t.join(timeout=3)
        self.assertEqual(got[0], (wsmod.OP_TEXT, b"second"))
        # Now server reads: text "after ping" and pong (order may vary by race
        # of the two sends, but both must arrive).
        seen = set()
        for _ in range(2):
            _fin, opcode, payload = server._read_frame()
            seen.add((opcode, payload))
        self.assertIn((wsmod.OP_TEXT, b"after ping"), seen)
        self.assertIn((wsmod.OP_PONG, b"pingdata"), seen)

    def test_close_raises(self):
        a, b = socket.socketpair()
        client = wsmod.WSConnection(a, is_client=True)
        server = wsmod.WSConnection(b, is_client=False)
        client.close()
        with self.assertRaises(wsmod.WSClosed):
            server.recv_message(timeout=2)


class TestProtocol(unittest.TestCase):
    def test_message_roundtrip(self):
        data = proto.encode_message({"type": "frame", "seq": 3}, b"\xff\xd8jpeg")
        header, payload = proto.decode_message(data)
        self.assertEqual(header["seq"], 3)
        self.assertEqual(payload, b"\xff\xd8jpeg")

    def test_input_validation_and_clamping(self):
        ev = proto.validate_input({"kind": "mouse_move", "x": 1.7, "y": -0.2})
        self.assertEqual((ev["x"], ev["y"]), (1.0, 0.0))
        with self.assertRaises(ValueError):
            proto.validate_input({"kind": "mouse_button", "button": "side",
                                  "down": True})
        with self.assertRaises(ValueError):
            proto.validate_input({"kind": "key", "code": "Nope", "down": True})
        with self.assertRaises(ValueError):
            proto.validate_input({"kind": "exec", "cmd": "rm -rf /"})

    def test_touch_maps_to_mouse(self):
        start = proto.validate_input(
            {"kind": "touch", "phase": "start", "x": 0.25, "y": 0.75})
        self.assertEqual(start, {"kind": "mouse_button", "button": "left",
                                 "down": True, "x": 0.25, "y": 0.75})
        move = proto.validate_input(
            {"kind": "touch", "phase": "move", "x": 0.3, "y": 0.7})
        self.assertEqual(move["kind"], "mouse_move")
        end = proto.validate_input(
            {"kind": "touch", "phase": "end", "x": 0.3, "y": 0.7})
        self.assertFalse(end["down"])

    def test_key_mapping(self):
        ev = proto.validate_input({"kind": "key", "code": "KeyA", "down": True,
                                   "text": "a"})
        self.assertEqual(ev["evdev"], 30)
        self.assertEqual(proto.xdotool_key("Enter"), "Return")
        self.assertEqual(proto.xdotool_key("KeyA"), "a")
        self.assertEqual(proto.xdotool_key("Digit7"), "7")

    def test_file_chunking_and_hash(self):
        data = os.urandom(600_000)
        assembler = proto.FileAssembler()
        result = None
        for header, chunk in proto.chunk_file("../evil/name.bin", data,
                                              chunk_size=100_000):
            self.assertEqual(header["name"], "name.bin")  # path stripped
            result = assembler.add(header, chunk) or result
        self.assertEqual(result, ("name.bin", data))

    def test_file_corruption_detected(self):
        assembler = proto.FileAssembler()
        chunks = list(proto.chunk_file("a.bin", b"hello world", chunk_size=4))
        header, chunk = chunks[-1]
        with self.assertRaises(ValueError):
            for h, c in chunks[:-1]:
                assembler.add(h, c)
            assembler.add(header, b"XXXX")

    def test_pairing_helpers(self):
        code = proto.generate_pairing_code()
        self.assertEqual(len(code), 6)
        self.assertTrue(code.isdigit())
        self.assertNotEqual(proto.hash_pairing_code("GX6-AAAA-BBBB", code),
                            proto.hash_pairing_code("GX6-CCCC-DDDD", code))
        self.assertTrue(proto.generate_device_id().startswith("GX6-"))


if __name__ == "__main__":
    unittest.main()
