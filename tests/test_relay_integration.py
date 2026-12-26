"""Relay pairing/approval/rate-limit/audit + full loopback integration.
Credit: GeniusX6 (Adhip Pandey). MIT licence."""
import json
import os
import sys
import tempfile
import threading
import time
import unittest
import urllib.request

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from gx6remote import audit as auditmod  # noqa: E402
from gx6remote.client import ControllerClient  # noqa: E402
from gx6remote.host import HostAgent  # noqa: E402
from gx6remote.relay import Relay  # noqa: E402


class RelayFixture(unittest.TestCase):
    cooling_off = 0.0

    def setUp(self):
        self.tmp = tempfile.mkdtemp(prefix="gx6-test-")
        self.relay = Relay("127.0.0.1", 0,
                           audit_path=os.path.join(self.tmp, "relay.jsonl"),
                           cooling_off=self.cooling_off).start()
        self.url = f"ws://127.0.0.1:{self.relay.port}"
        self.hosts = []

    def tearDown(self):
        for host in self.hosts:
            host.stop()
        self.relay.stop()

    def start_host(self, **kwargs):
        kwargs.setdefault("relay_url", self.url)
        kwargs.setdefault("device_id", "GX6-TEST-0001")
        kwargs.setdefault("pairing_code", "123456")
        kwargs.setdefault("demo", True)
        kwargs.setdefault("fps", 20)
        kwargs.setdefault("audit_path", os.path.join(self.tmp, "host.jsonl"))
        kwargs.setdefault("inbox", os.path.join(self.tmp, "inbox"))
        kwargs.setdefault("paused_file", os.path.join(self.tmp, "PAUSED"))
        kwargs.setdefault("log", lambda *a: None)
        host = HostAgent(**kwargs)
        host.connect()
        thread = threading.Thread(target=host.run, daemon=True)
        thread.start()
        self.hosts.append(host)
        return host

    def controller(self, code="123456", **kwargs):
        return ControllerClient(self.url, "GX6-TEST-0001", code, **kwargs)


class TestPairingAndApproval(RelayFixture):
    def test_wrong_code_rejected(self):
        self.start_host(approve_all=True)
        with self.assertRaises(RuntimeError) as ctx:
            self.controller(code="999999").connect(timeout=5)
        self.assertIn("wrong pairing code", str(ctx.exception))

    def test_unknown_device_rejected(self):
        with self.assertRaises(RuntimeError):
            ControllerClient(self.url, "GX6-NOPE-0000", "123456").connect(timeout=5)

    def test_rate_limit_lockout(self):
        self.start_host(approve_all=True)
        for _ in range(5):
            with self.assertRaises(RuntimeError):
                self.controller(code="000000").connect(timeout=5)
        # Even the correct code is refused during lockout.
        with self.assertRaises(RuntimeError) as ctx:
            self.controller(code="123456").connect(timeout=5)
        self.assertIn("too many wrong codes", str(ctx.exception))

    def test_expired_code_rejected(self):
        host = self.start_host(approve_all=True, code_ttl=1)
        time.sleep(1.2)
        with self.assertRaises(RuntimeError) as ctx:
            self.controller().connect(timeout=5)
        self.assertIn("expired", str(ctx.exception))
        # Refreshing the code revives pairing.
        host.refresh_pairing_code("654321")
        client = self.controller(code="654321").connect(timeout=5)
        client.close()

    def test_host_rejection(self):
        self.start_host(approval_callback=lambda msg: False)
        with self.assertRaises(RuntimeError) as ctx:
            self.controller().connect(timeout=5)
        self.assertIn("did not approve", str(ctx.exception))

    def test_http_controller_and_status(self):
        with urllib.request.urlopen(
                f"http://127.0.0.1:{self.relay.port}/", timeout=5) as resp:
            body = resp.read().decode()
        self.assertIn("GX6 Remote", body)
        self.assertIn("anti-scam", body.lower())
        with urllib.request.urlopen(
                f"http://127.0.0.1:{self.relay.port}/status", timeout=5) as resp:
            status = json.loads(resp.read())
        self.assertTrue(status["free"])
        self.assertIsNone(status["limits"])


class TestCoolingOff(RelayFixture):
    cooling_off = 0.6

    def test_new_controller_waits_with_anti_scam_warning(self):
        self.start_host(approval_callback=lambda msg: True)
        client = self.controller()
        started = time.time()
        client.connect(timeout=10)
        elapsed = time.time() - started
        self.assertGreaterEqual(elapsed, 0.6)
        self.assertIsNotNone(client.waiting_message)
        self.assertIn("scam", client.waiting_message["anti_scam"].lower())
        client.close()


class TestLoopbackSession(RelayFixture):
    def test_frames_input_clipboard_file_privacy_kill(self):
        host = self.start_host(approve_all=True)
        client = self.controller().connect(timeout=10)

        frames = [client.recv_frame(timeout=10) for _ in range(10)]
        for header, jpeg in frames:
            self.assertTrue(jpeg.startswith(b"\xff\xd8"))
            self.assertEqual(header["format"], "jpeg")

        client.send_input({"kind": "mouse_move", "x": 0.2, "y": 0.3})
        client.send_input({"kind": "mouse_button", "button": "left",
                           "down": True, "x": 0.2, "y": 0.3})
        client.send_input({"kind": "mouse_button", "button": "left",
                           "down": False, "x": 0.2, "y": 0.3})
        client.send_text("GX6")
        deadline = time.time() + 10
        state = None
        while time.time() < deadline:
            header, _ = client.recv_frame(timeout=10)
            state = header["demo_state"]
            if (state["click_count"] >= 1 and "GX6" in state["typed_text"]
                    and abs(state["cursor_x"] - 0.2) < 0.01):
                break
        self.assertGreaterEqual(state["click_count"], 1)
        self.assertIn("GX6", state["typed_text"])
        self.assertAlmostEqual(state["cursor_x"], 0.2, places=2)

        client.send_clipboard("clipboard hello")
        client.send_file("note.txt", b"file contents here" * 100)
        deadline = time.time() + 10
        while time.time() < deadline and not host.files_received:
            time.sleep(0.05)
        self.assertEqual(len(host.files_received), 1)
        with open(host.files_received[0], "rb") as fh:
            self.assertEqual(fh.read(), b"file contents here" * 100)
        self.assertEqual(host.clipboard.get(), "clipboard hello")

        client.set_privacy(True)
        deadline = time.time() + 10
        saw_privacy = False
        while time.time() < deadline and not saw_privacy:
            header, _ = client.recv_frame(timeout=10)
            saw_privacy = header.get("privacy") is True
        self.assertTrue(saw_privacy)
        client.set_privacy(False)

        client.kill()
        deadline = time.time() + 10
        while time.time() < deadline and host.session_active:
            time.sleep(0.05)
        self.assertFalse(host.session_active)
        client.close()

    def test_paused_kill_switch_file(self):
        host = self.start_host(approve_all=True)
        client = self.controller().connect(timeout=10)
        client.recv_frame(timeout=10)
        with open(host.paused_file, "w") as fh:
            fh.write("stop")
        deadline = time.time() + 10
        while time.time() < deadline and host.session_active:
            time.sleep(0.05)
        self.assertFalse(host.session_active)
        client.close()

    def test_paired_key_auto_approves_without_approve_all(self):
        client = self.controller()
        import base64
        paired = [base64.b64encode(client.public_key).decode()]
        self.start_host(approval_callback=lambda msg: False,
                        paired_pubkeys=paired)
        client.connect(timeout=10)  # callback would reject; pairing wins
        client.recv_frame(timeout=10)
        client.close()


class TestAuditChain(unittest.TestCase):
    def test_chain_and_tamper_detection(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "audit.jsonl")
            log = auditmod.AuditLog(path)
            log.log("session_request", device="GX6-TEST-0001")
            log.log("session_established", device="GX6-TEST-0001")
            log.log("session_closed", device="GX6-TEST-0001")
            ok, count, _ = auditmod.verify(path)
            self.assertTrue(ok)
            self.assertEqual(count, 3)
            # Tamper with the middle record: chain must break.
            lines = open(path).read().splitlines()
            record = json.loads(lines[1])
            record["device"] = "GX6-FAKE-9999"
            lines[1] = json.dumps(record)
            open(path, "w").write("\n".join(lines) + "\n")
            ok, _, message = auditmod.verify(path)
            self.assertFalse(ok)
            self.assertIn("record 2", message)

    def test_relay_audit_written(self):
        fixture = RelayFixture.__new__(RelayFixture)
        unittest.TestCase.__init__(fixture)
        fixture.setUp()
        try:
            fixture.start_host(approve_all=True)
            client = fixture.controller().connect(timeout=10)
            client.recv_frame(timeout=10)
            client.close()
            time.sleep(0.3)
            ok, count, _ = auditmod.verify(
                os.path.join(fixture.tmp, "relay.jsonl"))
            self.assertTrue(ok)
            self.assertGreaterEqual(count, 3)
        finally:
            fixture.tearDown()


if __name__ == "__main__":
    unittest.main()
