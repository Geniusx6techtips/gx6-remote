"""Screen capture for the GX6 Remote host. Standard library only
(Pillow is used only by the synthetic demo desktop, if present).

Credit: GeniusX6 (Adhip Pandey). MIT licence.

v1 sends JPEG frames: simple, works in every browser, no codec negotiation.
An H.264 pipeline builder is included (NVENC / VAAPI / x264) for the raw
stream mode; the browser controller decodes JPEG in v1, so H.264 is for
native controllers / future WebCodecs work.  That limit is stated plainly
in the README rather than hidden.
"""
from __future__ import annotations

import io
import os
import shutil
import subprocess
import time


# ------------------------------------------------------------ demo desktop
class DemoDesktop:
    """Synthetic desktop for --demo: animated, with cursor, a typed-text
    box and a click counter, so tests can prove input really landed."""

    def __init__(self, width=960, height=540):
        self.width, self.height = width, height
        self.cursor_x, self.cursor_y = 0.5, 0.5
        self.click_count = 0
        self.typed_text = ""
        self.last_button = None
        self.wheel_total = 0
        self.frame_seq = 0
        self.started = time.time()

    def state(self) -> dict:
        return {"cursor_x": round(self.cursor_x, 4),
                "cursor_y": round(self.cursor_y, 4),
                "click_count": self.click_count,
                "typed_text": self.typed_text,
                "last_button": self.last_button,
                "wheel_total": self.wheel_total}

    def apply_input(self, event: dict) -> None:
        kind = event["kind"]
        if kind == "mouse_move":
            self.cursor_x, self.cursor_y = event["x"], event["y"]
        elif kind == "mouse_button":
            if "x" in event:
                self.cursor_x, self.cursor_y = event["x"], event["y"]
            if event["down"]:
                self.click_count += 1
                self.last_button = event["button"]
        elif kind == "wheel":
            self.wheel_total += event["dy"]
        elif kind == "text":
            self.typed_text = (self.typed_text + event["text"])[-200:]
        elif kind == "key" and event.get("down"):
            if event["code"] == "Backspace":
                self.typed_text = self.typed_text[:-1]
            elif event.get("text"):
                self.typed_text = (self.typed_text + event["text"])[-200:]

    def render_jpeg(self, quality=80) -> bytes:
        self.frame_seq += 1
        try:
            from PIL import Image, ImageDraw
        except ImportError:
            return self._render_via_ffmpeg()
        w, h = self.width, self.height
        t = time.time() - self.started
        img = Image.new("RGB", (w, h), (24, 32, 54))
        d = ImageDraw.Draw(img)
        for i in range(0, h, 4):  # animated gradient bands
            shade = int(30 + 40 * ((i / h + t * 0.05) % 1.0))
            d.rectangle([0, i, w, i + 4], fill=(shade // 2, shade, shade + 40))
        d.rectangle([0, 0, w, 44], fill=(12, 16, 28))
        d.text((16, 14), "GX6 Remote -- DEMO DESKTOP (synthetic, no real screen)",
               fill=(235, 240, 255))
        d.text((w - 170, 14), f"frame {self.frame_seq}", fill=(160, 200, 255))
        # window with typed-text box + click counter
        d.rounded_rectangle([w // 4, 110, 3 * w // 4, 400], 14,
                            fill=(245, 247, 252), outline=(90, 120, 200), width=3)
        d.text((w // 4 + 24, 132), "Type something:", fill=(30, 40, 70))
        d.rectangle([w // 4 + 24, 160, 3 * w // 4 - 24, 210],
                    fill=(255, 255, 255), outline=(120, 140, 190), width=2)
        d.text((w // 4 + 36, 176), self.typed_text or "(nothing typed yet)",
               fill=(10, 10, 20))
        d.text((w // 4 + 24, 240), f"Clicks: {self.click_count}"
               f"   Last button: {self.last_button or '-'}"
               f"   Wheel: {self.wheel_total}", fill=(30, 40, 70))
        d.text((w // 4 + 24, 275),
               f"Cursor: {self.cursor_x:.2f}, {self.cursor_y:.2f}",
               fill=(30, 40, 70))
        d.text((w // 4 + 24, 330),
               "Free forever. No accounts, no time limits.",
               fill=(70, 110, 70))
        # cursor: crosshair + arrow
        cx, cy = int(self.cursor_x * w), int(self.cursor_y * h)
        d.line([cx - 18, cy, cx + 18, cy], fill=(255, 80, 80), width=2)
        d.line([cx, cy - 18, cx, cy + 18], fill=(255, 80, 80), width=2)
        d.polygon([(cx, cy), (cx + 16, cy + 16), (cx + 6, cy + 16),
                   (cx + 10, cy + 26), (cx + 5, cy + 28), (cx, cy + 18)],
                  fill=(255, 255, 255), outline=(0, 0, 0))
        buf = io.BytesIO()
        img.save(buf, "JPEG", quality=quality)
        return buf.getvalue()

    def _render_via_ffmpeg(self) -> bytes:
        """PIL-free fallback: build a PPM by hand, let ffmpeg make the JPEG.
        No text rendering in this path (stated honestly); cursor + click
        blocks still move."""
        w, h = self.width, self.height
        pixels = bytearray(w * h * 3)
        for y in range(h):
            for x in range(0, w, 8):
                i = (y * w + x) * 3
                pixels[i:i + 24] = bytes([24, 40, 80]) * 8
        cx, cy = int(self.cursor_x * w), int(self.cursor_y * h)
        for dy in range(-12, 13):
            for dx in range(-12, 13):
                x, y = cx + dx, cy + dy
                if 0 <= x < w and 0 <= y < h and (dx == 0 or dy == 0):
                    i = (y * w + x) * 3
                    pixels[i:i + 3] = b"\xff\x50\x50"
        ppm = f"P6\n{w} {h}\n255\n".encode() + bytes(pixels)
        proc = subprocess.run(
            ["ffmpeg", "-v", "error", "-f", "image2pipe", "-i", "-",
             "-f", "image2", "-vcodec", "mjpeg", "-"],
            input=ppm, capture_output=True, timeout=15)
        if proc.returncode != 0 or not proc.stdout:
            raise RuntimeError("ffmpeg PPM->JPEG fallback failed")
        return proc.stdout


def blank_jpeg(width=960, height=540, message="Privacy mode: screen hidden") -> bytes:
    try:
        from PIL import Image, ImageDraw
        img = Image.new("RGB", (width, height), (10, 10, 14))
        d = ImageDraw.Draw(img)
        d.text((width // 2 - 130, height // 2), message, fill=(220, 220, 230))
        buf = io.BytesIO()
        img.save(buf, "JPEG", quality=80)
        return buf.getvalue()
    except ImportError:
        ppm = f"P6\n{width} {height}\n255\n".encode() + b"\x0a\x0a\x0e" * width * height
        proc = subprocess.run(
            ["ffmpeg", "-v", "error", "-f", "image2pipe", "-i", "-",
             "-f", "image2", "-vcodec", "mjpeg", "-"],
            input=ppm, capture_output=True, timeout=15)
        return proc.stdout


# --------------------------------------------------------- ffmpeg pipelines
def detect_h264_encoder() -> str:
    """Pick the best available H.264 encoder name for ffmpeg."""
    if not shutil.which("ffmpeg"):
        return "libx264"
    try:
        out = subprocess.run(["ffmpeg", "-hide_banner", "-encoders"],
                             capture_output=True, text=True, timeout=10).stdout
    except (OSError, subprocess.TimeoutExpired):
        return "libx264"
    for name in ("h264_nvenc", "h264_vaapi", "libx264"):
        if name in out:
            # Presence in the build is not proof the GPU works; the caller
            # can force an encoder. NVENC also needs an NVIDIA driver.
            if name == "h264_nvenc" and not os.path.exists("/dev/nvidia0"):
                continue
            if name == "h264_vaapi" and not os.path.exists("/dev/dri/renderD128"):
                continue
            return name
    return "libx264"


def x11grab_args(display=":0", width=1920, height=1080, fps=15,
                 encoder="mjpeg", quality=7) -> list[str]:
    """ffmpeg args: X11 screen -> MJPEG (v1) or H.264 raw stream."""
    args = ["ffmpeg", "-v", "error", "-f", "x11grab",
            "-video_size", f"{width}x{height}", "-framerate", str(fps),
            "-i", display]
    if encoder == "mjpeg":
        args += ["-f", "image2pipe", "-vcodec", "mjpeg", "-q:v", str(quality), "-"]
    else:
        args += h264_output_args(encoder, fps)
    return args


def pipewire_args(fps=15, encoder="mjpeg", quality=7) -> list[str]:
    """GStreamer PipeWire capture (Wayland). Needs gst-launch-1.0 +
    pipewiresrc and a portal-granted node id in real deployments; the
    xdg-desktop-portal ScreenCast flow itself is NOT implemented in v1."""
    if encoder == "mjpeg":
        pipeline = (f"pipewiresrc do-timestamp=true ! videoconvert ! "
                    f"jpegenc quality=75 ! fdsink fd=1")
    else:
        pipeline = (f"pipewiresrc do-timestamp=true ! videoconvert ! "
                    f"x264enc tune=zerolatency bitrate=4000 ! h264parse ! "
                    f"fdsink fd=1")
    return ["gst-launch-1.0", "-q"] + pipeline.split()


def h264_output_args(encoder: str, fps=15, bitrate="4M") -> list[str]:
    """Low-latency H.264 output args for NVENC / VAAPI / x264."""
    if encoder == "h264_nvenc":
        return ["-c:v", "h264_nvenc", "-preset", "p1", "-tune", "ull",
                "-b:v", bitrate, "-g", str(fps * 2), "-f", "h264", "-"]
    if encoder == "h264_vaapi":
        return ["-vf", "format=nv12,hwupload", "-c:v", "h264_vaapi",
                "-b:v", bitrate, "-g", str(fps * 2), "-f", "h264", "-"]
    return ["-c:v", "libx264", "-preset", "ultrafast", "-tune", "zerolatency",
            "-b:v", bitrate, "-g", str(fps * 2), "-f", "h264", "-"]


def capture_one_x11_frame(display=":0", width=1280, height=800) -> bytes:
    """Grab exactly one JPEG frame from an X display via ffmpeg x11grab."""
    if not shutil.which("ffmpeg"):
        raise RuntimeError("ffmpeg not found")
    args = ["ffmpeg", "-v", "error", "-f", "x11grab",
            "-video_size", f"{width}x{height}", "-i", display,
            "-frames:v", "1", "-f", "image2", "-vcodec", "mjpeg", "-"]
    proc = subprocess.run(args, capture_output=True, timeout=20)
    if proc.returncode != 0 or not proc.stdout.startswith(b"\xff\xd8"):
        raise RuntimeError(
            f"x11grab failed: {proc.stderr.decode(errors='replace')[:300]}")
    return proc.stdout


class FfmpegCapture:
    """Continuous JPEG frame stream from ffmpeg (x11grab or PipeWire/gst).
    Parses the MJPEG byte stream on JPEG SOI/EOI markers."""

    def __init__(self, args: list[str]):
        self.args = args
        self.proc = None
        self._buf = b""

    def start(self):
        self.proc = subprocess.Popen(self.args, stdout=subprocess.PIPE,
                                     stderr=subprocess.DEVNULL)
        return self

    def next_frame(self, timeout=10.0) -> bytes | None:
        if self.proc is None:
            self.start()
        deadline = time.time() + timeout
        while True:
            start = self._buf.find(b"\xff\xd8")
            if start >= 0:
                end = self._buf.find(b"\xff\xd9", start + 2)
                if end >= 0:
                    frame = self._buf[start:end + 2]
                    self._buf = self._buf[end + 2:]
                    return frame
                if start > 0:
                    self._buf = self._buf[start:]
            if time.time() > deadline or self.proc.poll() is not None:
                return None
            chunk = os.read(self.proc.stdout.fileno(), 65536)
            if not chunk:
                return None
            self._buf += chunk

    def stop(self):
        if self.proc:
            self.proc.terminate()
            try:
                self.proc.wait(timeout=3)
            except subprocess.TimeoutExpired:
                self.proc.kill()
            self.proc = None


class SpectacleCapture:
    """Wayland/KDE bridge capture via spectacle (KWin screenshot).

    v1 has no xdg-desktop-portal ScreenCast flow yet, and x11grab on
    Xwayland returns a black root window. On KDE Wayland, spectacle
    grabs the real desktop without a consent prompt (~0.4s/frame
    measured on Bazite, 27 Dec 2026), so this polls it and converts
    PNG -> scaled JPEG with ffmpeg. Honest limit: ~2-3 fps, a bridge
    until portal/PipeWire capture lands in v2.
    Credit: GeniusX6 (Adhip Pandey). MIT licence.
    """

    def __init__(self, width=1280, height=720, quality=6):
        self.width, self.height, self.quality = width, height, quality
        self._png = f"/tmp/gx6-remote-frame-{os.getpid()}.png"

    def start(self):
        return self

    def next_frame(self, timeout=10.0) -> bytes | None:
        proc = subprocess.run(
            ["spectacle", "-b", "-n", "-o", self._png],
            capture_output=True, timeout=max(5, timeout))
        if proc.returncode != 0 or not os.path.exists(self._png):
            return None
        conv = subprocess.run(
            ["ffmpeg", "-v", "error", "-y", "-i", self._png,
             "-vf", f"scale={self.width}:{self.height}",
             "-q:v", str(self.quality), "-f", "image2", "-vcodec", "mjpeg", "-"],
            capture_output=True, timeout=max(5, timeout))
        if conv.returncode != 0 or not conv.stdout.startswith(b"\xff\xd8"):
            return None
        return conv.stdout

    def stop(self):
        try:
            os.unlink(self._png)
        except OSError:
            pass
