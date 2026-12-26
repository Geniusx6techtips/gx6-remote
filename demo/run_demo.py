#!/usr/bin/env python3
"""GX6 Remote loopback demo: relay + demo host + Python controller.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

Pairs with a 6-digit code, auto-approves (--approve-all demo mode),
receives >=10 E2E-encrypted frames, sends mouse move + click + types
"GX6", then verifies from the host's own reported state that the cursor
moved, the click counted and the text landed.  Saves frame-before.jpg,
frame-after.jpg and demo-result.json next to this script.  Also grabs one
real X11 frame via ffmpeg x11grab under Xvfb when Xvfb is present
(labelled honestly: a blank Xvfb root window, proving the capture path,
not a real desktop).
"""
import json
import os
import shutil
import subprocess
import sys
import threading
import time

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from gx6remote.capture import capture_one_x11_frame  # noqa: E402
from gx6remote.client import ControllerClient  # noqa: E402
from gx6remote.host import HostAgent  # noqa: E402
from gx6remote.relay import Relay  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))


def x11grab_evidence(result: dict) -> None:
    if not shutil.which("Xvfb") or not shutil.which("ffmpeg"):
        result["x11grab"] = {"attempted": False,
                             "reason": "Xvfb or ffmpeg not present"}
        return
    display = ":99"
    xvfb = subprocess.Popen(
        ["Xvfb", display, "-screen", "0", "1280x800x24"],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        time.sleep(1.0)
        jpeg = capture_one_x11_frame(display, 1280, 800)
        path = os.path.join(HERE, "x11-frame.jpg")
        with open(path, "wb") as fh:
            fh.write(jpeg)
        result["x11grab"] = {
            "attempted": True, "ok": jpeg.startswith(b"\xff\xd8"),
            "bytes": len(jpeg), "file": "demo/x11-frame.jpg",
            "note": "Blank Xvfb root window via ffmpeg x11grab -- proves "
                    "the real X11 capture path, not a real desktop."}
    except Exception as exc:  # noqa: BLE001
        result["x11grab"] = {"attempted": True, "ok": False, "error": str(exc)}
    finally:
        xvfb.terminate()
        try:
            xvfb.wait(timeout=3)
        except subprocess.TimeoutExpired:
            xvfb.kill()


def main() -> int:
    result = {"demo": "gx6-remote loopback", "ok": False}
    relay = Relay("127.0.0.1", 0, cooling_off=0,
                  audit_path=os.path.join(HERE, "relay-audit.jsonl")).start()
    url = f"ws://127.0.0.1:{relay.port}"
    print(f"relay: {url}  (web controller at http://127.0.0.1:{relay.port}/)")
    host = HostAgent(relay_url=url, device_id="GX6-DEMO-0001",
                     pairing_code="123456", demo=True, approve_all=True,
                     fps=15, audit_path=os.path.join(HERE, "host-audit.jsonl"),
                     inbox=os.path.join(HERE, "inbox"),
                     paused_file=os.path.join(HERE, "PAUSED"))
    host.connect()
    thread = threading.Thread(target=host.run, daemon=True)
    thread.start()
    client = None
    try:
        client = ControllerClient(url, "GX6-DEMO-0001", "123456",
                                  controller_id="demo-controller").connect()
        print(f"paired + approved, session {client.session_id} (E2E encrypted)")

        frames = [client.recv_frame(timeout=10) for _ in range(10)]
        result["frames_received_before_input"] = len(frames)
        before_header, before_jpeg = frames[-1]
        with open(os.path.join(HERE, "frame-before.jpg"), "wb") as fh:
            fh.write(before_jpeg)
        result["state_before"] = before_header["demo_state"]
        print(f"received {len(frames)} frames; state before: "
              f"{result['state_before']}")

        client.send_input({"kind": "mouse_move", "x": 0.25, "y": 0.35})
        client.send_input({"kind": "mouse_button", "button": "left",
                           "down": True, "x": 0.25, "y": 0.35})
        client.send_input({"kind": "mouse_button", "button": "left",
                           "down": False, "x": 0.25, "y": 0.35})
        client.send_text("GX6")
        client.send_clipboard("GX6 clipboard demo")
        client.send_file("hello-from-controller.txt",
                         b"Sent E2E through the relay.\n" * 50)

        after_header = after_jpeg = None
        deadline = time.time() + 15
        extra = 0
        while time.time() < deadline:
            header, jpeg = client.recv_frame(timeout=10)
            extra += 1
            state = header["demo_state"]
            if (state["click_count"] >= 1 and "GX6" in state["typed_text"]
                    and abs(state["cursor_x"] - 0.25) < 0.01
                    and abs(state["cursor_y"] - 0.35) < 0.01):
                after_header, after_jpeg = header, jpeg
                break
        assert after_header is not None, "host state never showed the input"
        with open(os.path.join(HERE, "frame-after.jpg"), "wb") as fh:
            fh.write(after_jpeg)
        result["frames_received_after_input"] = extra
        result["state_after"] = after_header["demo_state"]
        result["frame_before_bytes"] = len(before_jpeg)
        result["frame_after_bytes"] = len(after_jpeg)
        print(f"state after: {result['state_after']}")

        deadline = time.time() + 10
        while time.time() < deadline and not host.files_received:
            time.sleep(0.05)
        result["file_received"] = bool(host.files_received)
        result["clipboard_received"] = host.clipboard.get()
        assert result["file_received"], "file did not arrive in host inbox"
        assert result["clipboard_received"] == "GX6 clipboard demo"

        x11grab_evidence(result)
        result["ok"] = True
        print("DEMO OK: pairing, approval, E2E frames, input, clipboard, "
              "file transfer all verified.")
    finally:
        if client:
            client.close()
        host.stop()
        relay.stop()
        with open(os.path.join(HERE, "demo-result.json"), "w") as fh:
            json.dump(result, fh, indent=2)
        print(f"wrote {os.path.join(HERE, 'demo-result.json')}")
    return 0 if result["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
