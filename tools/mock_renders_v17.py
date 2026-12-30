#!/usr/bin/env python3
"""Reach GX6 v1.7 mock renders (not device screenshots).
Drawn from the GX design tokens in ui/DesignTokens.kt, both themes.
Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence."""
from PIL import Image, ImageDraw, ImageFont
import pathlib, textwrap

ROOT = pathlib.Path.home() / "workspace/gx6-remote"
OUT = ROOT / "screenshots-v1.7"; OUT.mkdir(exist_ok=True)
ICON = Image.open(ROOT / "assets/icon.png").convert("RGBA")
FB = "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf"
FR = "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"
FM = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
def f(sz, bold=False, mono=False):
    return ImageFont.truetype(FM if mono else (FB if bold else FR), sz)

DARK = dict(bg=(11,11,13), surface=(22,24,29), elev=(30,33,40), border=(42,46,55),
            text=(245,247,250), text2=(184,190,201), muted=(154,163,178),
            red=(227,27,35), red_t=(240,74,82), green=(47,169,124),
            green_t=(62,207,151), green_d=(30,122,85),
            tip=(18,36,28), tip_t=(217,245,231), danger=(255,107,107), err=(42,18,21), err_t=(255,215,215))
LIGHT = dict(bg=(244,245,247), surface=(255,255,255), elev=(238,240,243),
             border=(216,220,227), text=(20,22,26), text2=(62,70,84),
             muted=(90,99,115), red=(227,27,35), red_t=(200,16,46),
             green=(30,122,85), green_t=(20,108,67), green_d=(20,108,67),
             tip=(230,244,234), tip_t=(15,61,46), danger=(180,35,24), err=(253,236,234), err_t=(122,31,26))

def rr(d, box, r, fill=None, outline=None, w=2):
    d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=w)
def wrap(d, text, font, x, y, maxw, fill, lh=1.35):
    for para in text.split("\n"):
        line = ""
        for word in para.split():
            t = (line + " " + word).strip()
            if d.textlength(t, font=font) > maxw and line:
                d.text((x, y), line, font=font, fill=fill); y += font.size * lh; line = word
            else: line = t
        if line: d.text((x, y), line, font=font, fill=fill); y += font.size * lh
    return y
def btn(d, box, text, fill, fg, outline=None, sz=30):
    rr(d, box, 28, fill, outline)
    tw = d.textlength(text, font=f(sz, True))
    d.text(((box[0]+box[2]-tw)/2, (box[1]+box[3]-sz)/2 - 2), text, font=f(sz, True), fill=fg)

def connect(P, name, offline=False):
    dy = 140 if offline else 0
    W, H = 800, 1860 + dy
    im = Image.new("RGB", (W, H), P["bg"]); d = ImageDraw.Draw(im)
    icon = ICON.resize((190, 190)); im.paste(icon, ((W-190)//2, 70), icon)
    d.ellipse([W//2+52, 218, W//2+94, 260], fill=P["green_t"], outline=P["bg"], width=6)
    # top-right settings/help pills
    for i, glyph in enumerate(["?", "="]):
        x = W - 70 - i*110
        d.ellipse([x-42, 60, x+42, 144], fill=P["surface"], outline=P["border"], width=2)
        d.text((x-11, 84), glyph, font=f(38, True), fill=P["text2"])
    title = "Reach GX6"; tw = d.textlength(title, font=f(64, True)); x = (W-tw)/2
    d.text((x, 300), "G", font=f(64, True), fill=P["red_t"]); x += d.textlength("G", font=f(64, True))
    d.text((x, 300), "X", font=f(64, True), fill=P["green_t"]); x += d.textlength("X", font=f(64, True))
    d.text((x, 300), "6 Remote", font=f(64, True), fill=P["text"])
    chip = "COMPLETELY FREE · UNLIMITED · OPEN SOURCE"
    cw = d.textlength(chip, font=f(22, True)) + 48
    rr(d, [(W-cw)/2, 400, (W+cw)/2, 452], 26, P["surface"], P["border"])
    d.text(((W-cw)/2+24, 413), chip, font=f(22, True), fill=P["green_t"])
    sub = "No account. No tiers. No session limits.\nYour PC, from anywhere — end-to-end encrypted."
    for i, line in enumerate(sub.split("\n")):
        d.text(((W-d.textlength(line, font=f(27)))/2, 480+i*38), line, font=f(27), fill=P["text2"])
    # connect card
    rr(d, [40, 590, W-40, 1340 + dy], 36, P["surface"], P["border"])
    d.text((80, 630), "Connect to your PC", font=f(34, True), fill=P["text"])
    wrap(d, "Enter the relay, device ID and pairing code shown on the PC host.",
         f(26), 80, 682, W-160, P["text2"])
    y = 762
    for lab, val in [("Relay address", "ws://192.168.1.20:8765"),
                     ("Device ID", "GX6-7K2P-9QXM"), ("6-digit pairing code", "4 8 2 9 1 6")]:
        d.text((80, y), lab, font=f(24, True), fill=P["text2"]); y += 40
        rr(d, [80, y, W-80, y+84], 20, P["elev"], P["border"])
        d.text((112, y+24), val, font=f(29, mono=True), fill=P["text"]); y += 112
    if offline:
        rr(d, [80, y-6, W-80, y+96], 20, P["err"], P["red"])
        wrap(d, "You're offline. Connect to Wi-Fi or mobile data, then tap Connect.",
             f(25), 112, y+12, W-260, P["err_t"])
        d.text((W-140, y+22), "✕", font=f(30, True), fill=P["text2"]); y += 118
    btn(d, [80, y, W-80, y+96], "Connect", P["red"], (255,255,255), sz=34); y += 122
    # tip card
    rr(d, [40, 1380 + dy, W-40, 1670 + dy], 36, P["tip"], P["green"])
    d.text((80, 1416 + dy), "Tip: one-tap reconnect", font=f(30, True), fill=P["tip_t"])
    wrap(d, "After your first connection, your PC is saved under Recent devices — "
            "next time just tap Use and enter the fresh 6-digit code.",
         f(26), 80, 1466 + dy, W-160, P["tip_t"])
    btn(d, [W-540, 1582 + dy, W-290, 1654 + dy], "Show next time", None, P["tip_t"], sz=25)
    btn(d, [W-270, 1582 + dy, W-80, 1654 + dy], "Got it", P["green_d"], (255,255,255), sz=27)
    foot = "Created by GeniusX6 (Adhip Pandey)"
    d.text(((W-d.textlength(foot, font=f(24, True)))/2, 1720 + dy), foot, font=f(24, True), fill=P["text2"])
    foot2 = "Reach GX6 v1.7 · MIT licence"
    d.text(((W-d.textlength(foot2, font=f(23)))/2, 1764 + dy), foot2, font=f(23), fill=P["muted"])
    im.save(OUT / name); print(name)

def session(P, name):
    W, H = 800, 1400
    im = Image.new("RGB", (W, H), (6,6,7)); d = ImageDraw.Draw(im)
    # top glass bar
    d.rectangle([0, 0, W, 118], fill=P["surface"]); d.line([0, 118, W, 118], fill=P["border"], width=2)
    d.text((30, 30), "<", font=f(48, True), fill=P["text"])
    d.ellipse([112, 52, 132, 72], fill=P["green_t"])
    d.text((150, 26), "GX6-7K2P-9QXM", font=f(28, True, mono=True), fill=P["text"])
    d.text((150, 66), "E2E encrypted", font=f(23, True), fill=P["green_t"])
    for i, t in enumerate(["24 fps", "812 kbps"]):
        x = 470 + i*168
        rr(d, [x, 32, x+152, 86], 27, P["elev"], P["border"])
        d.text((x+22, 46), t, font=f(24, True), fill=P["green_t"] if i == 0 else P["text2"])
    # synthetic remote desktop (original shapes only)
    rr(d, [60, 200, W-60, 900], 24, (24,28,38), (58,64,77))
    d.rectangle([60, 200, W-60, 262], fill=(30,36,48))
    for i, c in enumerate([(227,27,35), (255,178,36), (62,207,151)]):
        d.ellipse([92+i*44, 218, 118+i*44, 244], fill=c)
    for i in range(5):
        rr(d, [110, 320+i*104, 110+420-(i%3)*90, 356+i*104], 10, (44,52,68))
    rr(d, [110, 840-40, 330, 872-40], 16, P["green_d"])
    d.text((140, 808), "Remote PC", font=f(26, True), fill=(255,255,255))
    # cursor ring
    cx, cy = 520, 560
    d.ellipse([cx-34, cy-34, cx+34, cy+34], outline=(255,255,255), width=9)
    d.ellipse([cx-34, cy-34, cx+34, cy+34], outline=(62,207,151), width=5)
    d.ellipse([cx-7, cy-7, cx+7, cy+7], fill=(227,27,35))
    # floating keyboard button
    d.ellipse([W-150, 800, W-44, 906], fill=P["red"])
    d.text((W-128, 836), "Keys", font=f(30, True), fill=(255,255,255))
    # session tip strip
    rr(d, [28, 936, W-28, 1168], 32, P["tip"], P["green"])
    d.text((64, 968), "Tip: touch modes", font=f(29, True), fill=P["tip_t"])
    wrap(d, "Direct taps where you touch. Trackpad moves the cursor, Scroll "
            "swipes the page — switch with the first button below.",
         f(25), 64, 1014, W-128, P["tip_t"])
    btn(d, [W-540, 1092, W-280, 1156], "Show next time", None, P["tip_t"], sz=24)
    btn(d, [W-262, 1092, W-64, 1156], "Got it", P["green_d"], (255,255,255), sz=26)
    # bottom tab bar
    d.rectangle([0, 1200, W, H], fill=P["surface"]); d.line([0, 1200, W, 1200], fill=P["border"], width=2)
    tabs = [("o", "Direct"), ("K", "Keys"), ("M", "Mouse"), ("R", "Rotate"),
            ("C", "Clip"), ("Q", "Quality"), ("!", "Kill"), ("x", "Exit")]
    tw = W // len(tabs)
    for i, (g, t) in enumerate(tabs):
        col = (255,107,107) if t == "Kill" and P is DARK else P["danger"] if t == "Kill" else P["text2"]
        d.text((i*tw + tw/2 - 16, 1236), g, font=f(38), fill=col)
        d.text((i*tw + (tw-d.textlength(t, font=f(22, True)))/2, 1306), t, font=f(22, True), fill=col)
    im.save(OUT / name); print(name)

def settings(P, name):
    W, H = 800, 1300
    im = Image.new("RGB", (W, H), P["bg"]); d = ImageDraw.Draw(im)
    rr(d, [36, 60, W-36, H-60], 44, P["surface"], P["border"])
    d.ellipse([76, 100, 160, 184], fill=P["elev"], outline=P["border"], width=2)
    d.text((104, 118), "=", font=f(44, True), fill=P["green_t"])
    d.text((188, 116), "Settings", font=f(40, True), fill=P["text"])
    d.text((76, 230), "Appearance", font=f(33, True), fill=P["text"])
    wrap(d, "System follows your phone's light/dark setting. The remote picture "
            "itself always stays on a dark background.", f(26), 76, 282, W-152, P["text2"])
    sel = "Light" if P is LIGHT else "Dark"
    for i, t in enumerate(["System", "Light", "Dark"]):
        x = 76 + i*222
        btn(d, [x, 420, x+204, 504], t,
            P["green_d"] if t == sel else P["elev"],
            (255,255,255) if t == sel else P["text"], P["border"], sz=29)
    d.text((76, 566), "Tips & help", font=f(33, True), fill=P["text"])
    rows = [("Show tips again", "Bring back the one-time tips"),
            ("Check for updates", "You have Reach GX6 v1.7"),
            ("What's new", "Changelog for this and recent versions"),
            ("About Reach GX6", "Version, credit, free-forever promise"),
            ("Open-source licences", "Kotlin stdlib (Apache-2.0), independence")]
    y = 632
    for t, s in rows:
        rr(d, [76, y, W-76, y+104], 28, P["elev"], P["border"])
        d.text((112, y+16), t, font=f(29, True), fill=P["text"])
        d.text((112, y+58), s, font=f(23), fill=P["muted"]); y += 122
    d.text((W-220, H-140), "Close", font=f(30, True), fill=P["green_t"])
    im.save(OUT / name); print(name)

def host_web(P, name):
    W, H = 1400, 1060
    im = Image.new("RGB", (W, H), P["bg"]); d = ImageDraw.Draw(im)
    d.text((70, 54), "G", font=f(52, True), fill=P["red_t"])
    d.text((112, 54), "X", font=f(52, True), fill=P["green_t"])
    d.text((154, 54), "6 Remote", font=f(52, True), fill=P["text"])
    btn(d, [W-420, 56, W-70, 124], "Appearance: System", None, P["text2"], sz=26)
    wrap(d, "Free forever. No accounts, no time limits, no paywalls. End-to-end "
            "encrypted — the relay only forwards ciphertext. By GeniusX6 (Adhip Pandey).",
         f(27), 70, 132, W-140, P["text2"])
    rr(d, [70, 232, W-70, 330], 28, P["err"], P["red"])
    wrap(d, "STOP — anti-scam warning. If someone told you to install Reach GX6 "
            "or read out a code, this is a scam. Hang up.",
         f(27, True), 104, 256, W-208, P["err_t"])
    rr(d, [70, 362, W-70, 560], 32, P["tip"], P["green"])
    d.text((104, 392), "Tip: keyboard & privacy", font=f(30, True), fill=P["tip_t"])
    wrap(d, "After connecting, turn Keyboard on and click the picture to type. "
            "Privacy blank hides the PC screen while you keep control.",
         f(26), 104, 440, W-208, P["tip_t"])
    btn(d, [W-580, 486, W-320, 550], "Show next time", None, P["tip_t"], sz=25)
    btn(d, [W-302, 486, W-104, 550], "Got it", P["green_d"], (255,255,255), sz=27)
    rr(d, [70, 592, W-70, H-50], 36, P["surface"], P["border"])
    d.text((110, 628), "Connect to your PC", font=f(34, True), fill=P["text"])
    y = 692
    for lab, val in [("Relay address", "ws://192.168.1.20:8765"),
                     ("Device ID", "GX6-7K2P-9QXM")]:
        d.text((110, y), lab, font=f(24, True), fill=P["text2"]); y += 38
        rr(d, [110, y, W-110, y+72], 20, P["elev"], P["border"])
        d.text((140, y+18), val, font=f(28, mono=True), fill=P["text"]); y += 96
    im.save(OUT / name); print(name)

connect(DARK, "01-connect-dark-mock.png")
connect(LIGHT, "02-connect-light-mock.png")
connect(LIGHT, "03-connect-light-offline-mock.png", offline=True)
session(DARK, "04-session-dark-mock.png")
session(LIGHT, "05-session-light-mock.png")
settings(LIGHT, "06-settings-light-mock.png")
settings(DARK, "07-settings-dark-mock.png")
host_web(LIGHT, "08-host-web-light-mock.png")
host_web(DARK, "09-host-web-dark-mock.png")
(OUT / "README.md").write_text(
    "# Reach GX6 v1.7 screenshots (mock renders)\n\n"
    "These are **mock renders**, not device screenshots: drawn with PIL from "
    "the GX design tokens (`android/.../ui/DesignTokens.kt`) to show the v1.7 "
    "light + dark polish — connect (dark/light/offline), session with tip, "
    "Settings, and the PC host web controller. Real device screenshots still "
    "need a phone/host run. Created by GeniusX6 (Adhip Pandey).\n")
print("done")
