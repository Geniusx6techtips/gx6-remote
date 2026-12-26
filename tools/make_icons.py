#!/usr/bin/env python3
"""GeniusX6 brand-family app icons — vector-style PIL drawing.

Family system (sampled from the GeniusX6 avatar):
near-black field, red G / green X, and the logo's diagonal slash as the
shared motif. Each app gets one bold, distinct glyph readable at 48px:
  GX6 Remote    display + cursor
  WatchTower    eye on a crenellated tower
  GX6 Turbo     speed bolt + streaks
  GX6 Assistant chat bubble + spark
Copyright (c) 2026 GeniusX6 (Adhip Pandey).
"""
import math, os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SS = 4                      # supersample factor
U = 1000                    # unit canvas
W = os.environ.get("GX_WORKSPACE", os.path.abspath(
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")))

BLACK  = (11, 11, 13, 255)
DEEP   = (5, 5, 7, 255)
SURF   = (30, 33, 40, 255)
EDGE   = (58, 64, 78, 255)
WHITE  = (245, 247, 250, 255)
RED    = (227, 27, 35, 255)
RED_B  = (240, 74, 82, 255)
GREEN  = (47, 169, 124, 255)
GREEN_B= (62, 207, 151, 255)

def lerp(a, b, t): return tuple(int(a[i] + (b[i]-a[i])*t) for i in range(4))

def grad(size, c1, c2, diagonal=True):
    """Diagonal (or vertical) linear gradient RGBA image."""
    small = Image.new("RGBA", (256, 256))
    px = small.load()
    for y in range(256):
        for x in range(256):
            t = (x + y) / 510 if diagonal else y / 255
            px[x, y] = lerp(c1, c2, t)
    return small.resize((size, size), Image.BILINEAR)

def masked(shape_img, mask):
    out = Image.new("RGBA", shape_img.size, (0, 0, 0, 0))
    out.paste(shape_img, (0, 0), mask)
    return out

def poly_mask(size, pts):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).polygon([(x*size/U, y*size/U) for x, y in pts], fill=255)
    return m

def rrect_mask(size, box, r):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle(
        [box[0]*size/U, box[1]*size/U, box[2]*size/U, box[3]*size/U],
        radius=r*size/U, fill=255)
    return m

def glow(base, layer, blur=26, alpha=150):
    g = layer.filter(ImageFilter.GaussianBlur(blur*SS))
    g.putalpha(g.split()[3].point(lambda a: a*alpha//255))
    base.alpha_composite(g)

# ---------------------------------------------------------------- background
def background(accent):
    """Full-bleed adaptive background: near-black diagonal gradient,
    the GX slash sweeping the corner, faint accent halo top-left."""
    S = U*SS
    img = grad(S, (38, 40, 48, 255), DEEP)
    d = ImageDraw.Draw(img, "RGBA")
    # halo
    halo = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    hd = ImageDraw.Draw(halo)
    hd.ellipse([-350*SS, -420*SS, 520*SS, 450*SS], fill=accent[:3] + (70,))
    img.alpha_composite(halo.filter(ImageFilter.GaussianBlur(120*SS)))
    # GX diagonal slash, bottom-right, red->green along its length
    slash = [(1010, 560), (1010, 1010), (560, 1010)]
    sl = masked(grad(S, RED, GREEN), poly_mask(S, slash))
    sl.putalpha(sl.split()[3].point(lambda a: a*46//255))
    img.alpha_composite(sl)
    d = ImageDraw.Draw(img, "RGBA")
    # crisp slash edge line
    d.line([(1010*SS, 560*SS), (560*SS, 1010*SS)], fill=accent[:3] + (90,),
           width=7*SS)
    # fine top sheen
    sheen = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(sheen).polygon(
        [(0, 0), (S, 0), (S, 300*SS), (0, 560*SS)], fill=(255, 255, 255, 14))
    img.alpha_composite(sheen)
    return img

# ------------------------------------------------------------------- glyphs
# Glyphs draw inside roughly 170..830 of the unit canvas so the adaptive
# safe zone (centre 66/108) keeps them intact; legacy icons scale up a touch.

def glyph_remote():
    S = U*SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    # monitor body
    box = (185, 215, 815, 665)
    scr = masked(grad(S, (24, 27, 34, 255), (10, 11, 14, 255)),
                 rrect_mask(S, box, 56))
    glow(img, scr, 20, 120)
    img.alpha_composite(scr)
    d = ImageDraw.Draw(img, "RGBA")
    d.rounded_rectangle([c*SS for c in box], radius=56*SS,
                        outline=WHITE, width=34*SS)
    # GX slash inside the screen: red upper segment, green lower (logo split)
    d.polygon([(x*SS, y*SS) for x, y in
               [(585, 300), (640, 300), (548, 440), (493, 440)]], fill=RED_B)
    d.polygon([(x*SS, y*SS) for x, y in
               [(540, 452), (485, 452), (400, 580), (455, 580)]], fill=GREEN_B)
    # stand
    d.line([(500*SS, 682*SS), (500*SS, 745*SS)], fill=WHITE, width=34*SS)
    d.line([(355*SS, 762*SS), (645*SS, 762*SS)], fill=WHITE, width=34*SS)
    # cursor arrow overlapping bottom-right, green with black keyline
    cur = [(600, 545), (600, 835), (685, 752), (740, 870), (805, 840),
           (752, 725), (862, 725)]
    glow(img, masked(Image.new("RGBA", (S, S), GREEN_B), poly_mask(S, cur)),
         18, 130)
    d = ImageDraw.Draw(img, "RGBA")
    d.polygon([(x*SS, y*SS) for x, y in cur], fill=GREEN_B,
              outline=DEEP, width=26*SS)
    # click ripple at cursor tip
    for r, a in ((58, 200), (98, 110)):
        d.arc([(600-r)*SS, (545-r)*SS, (600+r)*SS, (545+r)*SS],
              start=300, end=95, fill=RED_B[:3] + (a,), width=20*SS)
    return img

def glyph_watchtower():
    S = U*SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    # tower body: tapered, slate gradient
    tower = [(330, 400), (670, 400), (725, 845), (275, 845)]
    body = masked(grad(S, (74, 82, 100, 255), (30, 34, 44, 255)),
                  poly_mask(S, tower))
    glow(img, body, 20, 110)
    img.alpha_composite(body)
    d = ImageDraw.Draw(img, "RGBA")
    d.polygon([(x*SS, y*SS) for x, y in tower], outline=EDGE, width=16*SS)
    # crenellations (battlements)
    for x0 in (300, 445, 590):
        d.rounded_rectangle([x0*SS, 340*SS, (x0+110)*SS, 450*SS],
                            radius=18*SS, fill=(74, 82, 100, 255),
                            outline=EDGE, width=14*SS)
    d.rectangle([300*SS, 415*SS, 700*SS, 460*SS], fill=(62, 70, 86, 255))
    # brick courses
    for y, x0, x1 in ((600, 312, 688), (715, 295, 705)):
        d.line([(x0*SS, y*SS), (x1*SS, y*SS)], fill=(0, 0, 0, 90), width=12*SS)
    # arched door, green lit
    d.rounded_rectangle([448*SS, 680*SS, 552*SS, 845*SS], radius=52*SS,
                        fill=GREEN)
    d.rounded_rectangle([448*SS, 680*SS, 552*SS, 845*SS], radius=52*SS,
                        outline=DEEP, width=14*SS)
    # the eye, watching from the tower top
    eye = []
    for i in range(61):                      # almond via two arcs
        t = i/60
        eye.append((255 + 490*t, 262 - 112*math.sin(math.pi*t)))
    for i in range(60, -1, -1):
        t = i/60
        eye.append((255 + 490*t, 262 + 112*math.sin(math.pi*t)))
    glow(img, masked(Image.new("RGBA", (S, S), RED_B), poly_mask(S, eye)),
         22, 120)
    d = ImageDraw.Draw(img, "RGBA")
    d.polygon([(x*SS, y*SS) for x, y in eye], fill=WHITE)
    iris = masked(grad(S, RED_B, RED, diagonal=False),
                  _ellipse_mask(S, (500, 262), 88))
    img.alpha_composite(iris)
    d = ImageDraw.Draw(img, "RGBA")
    d.ellipse([(500-42)*SS, (262-42)*SS, (500+42)*SS, (262+42)*SS], fill=DEEP)
    d.ellipse([(500+18)*SS, (262-58)*SS, (500+52)*SS, (262-24)*SS],
              fill=GREEN_B)
    return img

def _ellipse_mask(size, centre, r):
    m = Image.new("L", (size, size), 0)
    cx, cy = centre
    ImageDraw.Draw(m).ellipse([(cx-r)*size/U, (cy-r)*size/U,
                               (cx+r)*size/U, (cy+r)*size/U], fill=255)
    return m

def glyph_turbo():
    S = U*SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    # speed streaks (red, left, tapering)
    for y, x1, wdt, col in ((330, 470, 46, RED), (475, 400, 46, RED_B),
                            (620, 470, 46, RED)):
        d.rounded_rectangle([165*SS, (y-wdt//2)*SS, x1*SS, (y+wdt//2)*SS],
                            radius=wdt//2*SS, fill=col)
    # bolt: green gradient, black keyline, leaning with the GX slash
    bolt = [(640, 130), (330, 560), (505, 560), (400, 880), (770, 420),
            (575, 420)]
    glow(img, masked(Image.new("RGBA", (S, S), GREEN_B), poly_mask(S, bolt)),
         24, 150)
    img.alpha_composite(masked(grad(S, GREEN_B, GREEN, diagonal=False),
                               poly_mask(S, bolt)))
    d = ImageDraw.Draw(img, "RGBA")
    d.line([(x*SS, y*SS) for x, y in bolt] + [(bolt[0][0]*SS, bolt[0][1]*SS)],
           fill=DEEP, width=22*SS, joint="curve")
    # white hot core slash down the bolt
    core = [(585, 265), (470, 500), (540, 500), (490, 700), (640, 455),
            (555, 455)]
    core_img = masked(Image.new("RGBA", (S, S), (255, 255, 255, 235)),
                      poly_mask(S, core))
    img.alpha_composite(core_img)
    return img

def glyph_assistant():
    S = U*SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    # chat bubble: dark glass, green keyline, tail bottom-left
    box = (195, 200, 815, 690)
    bubble = masked(grad(S, (34, 38, 48, 255), (14, 16, 20, 255)),
                    rrect_mask(S, box, 130))
    glow(img, bubble, 20, 120)
    img.alpha_composite(bubble)
    d = ImageDraw.Draw(img, "RGBA")
    tail = [(300, 660), (300, 845), (500, 672)]
    d.polygon([(x*SS, y*SS) for x, y in tail], fill=(18, 20, 26, 255))
    d.line([(300*SS, 845*SS), (500*SS, 672*SS)], fill=GREEN_B, width=30*SS)
    d.line([(300*SS, 660*SS), (300*SS, 845*SS)], fill=GREEN_B, width=30*SS)
    d.rounded_rectangle([c*SS for c in box], radius=130*SS,
                        outline=GREEN_B, width=32*SS)
    # cover the bubble's bottom edge where the tail joins
    d.rectangle([315*SS, 640*SS, 490*SS, 700*SS], fill=(17, 19, 24, 255))
    # 4-point spark (red) + typing dots
    cx, cy, R, r = 505, 415, 165, 42
    spark = []
    for i in range(8):
        ang = math.pi/2 + i*math.pi/4
        rad = R if i % 2 == 0 else r
        spark.append((cx + rad*math.cos(ang), cy - rad*math.sin(ang)))
    glow(img, masked(Image.new("RGBA", (S, S), RED_B), poly_mask(S, spark)),
         20, 150)
    img.alpha_composite(masked(grad(S, RED_B, RED, diagonal=False),
                               poly_mask(S, spark)))
    d = ImageDraw.Draw(img, "RGBA")
    for i, dx in enumerate((-95, 0, 95)):
        col = (WHITE, GREEN_B, WHITE)[i]
        d.ellipse([(cx+dx-30)*SS, 585*SS, (cx+dx+30)*SS, 645*SS], fill=col)
    # small green spark satellite
    cx2, cy2, R2, r2 = 705, 285, 62, 16
    sp2 = []
    for i in range(8):
        ang = math.pi/2 + i*math.pi/4
        rad = R2 if i % 2 == 0 else r2
        sp2.append((cx2 + rad*math.cos(ang), cy2 - rad*math.sin(ang)))
    d.polygon([(x*SS, y*SS) for x, y in sp2], fill=GREEN_B)
    return img

APPS = {
    "remote":     ("GX6 Remote",    glyph_remote,     GREEN_B),
    "watchtower": ("WatchTower",    glyph_watchtower, RED_B),
    "turbo":      ("GX6 Turbo",     glyph_turbo,      GREEN_B),
    "assistant":  ("GX6 Assistant", glyph_assistant,  RED_B),
}

def down(img, size):
    return img.resize((size, size), Image.LANCZOS)

def squircle_mask(size):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size-1, size-1],
                                        radius=int(size*0.225), fill=255)
    return m

def circle_mask(size):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).ellipse([0, 0, size-1, size-1], fill=255)
    return m

def build(key):
    """Return dict of master layers at 1024 (downscaled from supersample)."""
    name, glyph_fn, accent = APPS[key]
    bg = background(accent)
    fg = glyph_fn()
    # legacy composite: glyph slightly larger than adaptive safe zone
    legacy_fg = fg.resize((int(U*SS*1.10),)*2, Image.LANCZOS)
    comp = bg.copy()
    off = (U*SS - legacy_fg.width)//2
    comp.alpha_composite(legacy_fg, (off, off))
    # hairline brand ring inside the squircle edge
    ring = Image.new("RGBA", (U*SS, U*SS), (0, 0, 0, 0))
    rd = ImageDraw.Draw(ring)
    rd.rounded_rectangle([14*SS, 14*SS, (U-14)*SS, (U-14)*SS],
                         radius=int(U*0.225)*SS, outline=(255, 255, 255, 42),
                         width=5*SS)
    comp.alpha_composite(ring)
    return {
        "background": down(bg, 1024),
        "foreground": down(fg, 1024),
        "icon":       masked(down(comp, 1024), squircle_mask(1024)),
        "round":      masked(down(comp, 1024), circle_mask(1024)),
    }

SIZES = [48, 72, 96, 128, 192, 256, 512, 1024]
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144,
             "xxxhdpi": 192}          # legacy launcher px
FG_DENSITIES = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324,
                "xxxhdpi": 432}       # adaptive layer px (108dp)

def save(img, path, size=None):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    (down(img, size) if size else img).save(path)
    return path

def android(layers, res_dir, written):
    for dens, px in DENSITIES.items():
        written.append(save(layers["icon"],
                            f"{res_dir}/mipmap-{dens}/ic_launcher.png", px))
        written.append(save(layers["round"],
                            f"{res_dir}/mipmap-{dens}/ic_launcher_round.png", px))
    for dens, px in FG_DENSITIES.items():
        written.append(save(layers["foreground"],
                            f"{res_dir}/mipmap-{dens}/ic_launcher_foreground.png", px))
        written.append(save(layers["background"],
                            f"{res_dir}/mipmap-{dens}/ic_launcher_background.png", px))
    # drawable copies for in-app / splash use
    written.append(save(layers["foreground"],
                        f"{res_dir}/drawable/ic_launcher_foreground.png", 512))
    written.append(save(layers["background"],
                        f"{res_dir}/drawable/ic_launcher_background.png", 512))
    written.append(save(layers["icon"],
                        f"{res_dir}/drawable/ic_launcher_512.png", 512))
    # adaptive-icon XML pointing at the new layers
    xml = ('<?xml version="1.0" encoding="utf-8"?>\n'
           '<!-- GeniusX6 brand icon. Copyright (c) 2026 GeniusX6 '
           '(Adhip Pandey). -->\n'
           '<adaptive-icon xmlns:android='
           '"http://schemas.android.com/apk/res/android">\n'
           '    <background android:drawable='
           '"@mipmap/ic_launcher_background"/>\n'
           '    <foreground android:drawable='
           '"@mipmap/ic_launcher_foreground"/>\n'
           '</adaptive-icon>\n')
    for f in ("ic_launcher.xml", "ic_launcher_round.xml"):
        p = f"{res_dir}/mipmap-anydpi-v26/{f}"
        os.makedirs(os.path.dirname(p), exist_ok=True)
        open(p, "w").write(xml)
        written.append(p)
    return layers

def asset_set(layers, assets_dir, written):
    written.append(save(layers["icon"], f"{assets_dir}/icon.png", 1024))
    for s in SIZES:
        written.append(save(layers["icon"],
                            f"{assets_dir}/icons/icon-{s}.png", s))
    written.append(save(layers["foreground"],
                        f"{assets_dir}/icons/icon-foreground-1024.png"))
    written.append(save(layers["background"],
                        f"{assets_dir}/icons/icon-background-1024.png"))
    written.append(save(layers["round"],
                        f"{assets_dir}/icons/icon-round-1024.png"))
    return layers

def sheet(all_layers, path):
    font_b = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
    font_r = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    keys = list(APPS)
    col_w, pad = 400, 60
    Wd = col_w*4 + pad*2
    Ht = 1420
    img = Image.new("RGB", (Wd, Ht), (16, 17, 20))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 800, Wd, Ht], fill=(238, 240, 243))   # light half
    d.text((pad, 48), "GeniusX6 — app icon family",
           font=ImageFont.truetype(font_b, 54), fill=WHITE[:3])
    d.text((pad, 122), "Near-black field · red G / green X · GX diagonal slash",
           font=ImageFont.truetype(font_r, 30), fill=(154, 163, 178))
    for i, key in enumerate(keys):
        x = pad + i*col_w
        icon = all_layers[key]["icon"]
        rnd = all_layers[key]["round"]
        for top, label_col in ((190, WHITE[:3]), (880, (20, 22, 26))):
            img.paste(down(icon, 280), (x+10, top), down(icon, 280))
            img.paste(down(rnd, 96), (x+300, top+184), down(rnd, 96))
            sx = x + 10
            for s in (72, 48, 32):
                img.paste(down(icon, s), (sx, top+330-s), down(icon, s))
                sx += s + 22
            d.text((x+10, top+352), APPS[key][0],
                   font=ImageFont.truetype(font_b, 34), fill=label_col)
        d.text((x+10, 600), "280 · round 96 · 72/48/32",
               font=ImageFont.truetype(font_r, 24), fill=(154, 163, 178))
    d.text((pad, Ht-64), "© 2026 GeniusX6 (Adhip Pandey)",
           font=ImageFont.truetype(font_b, 32), fill=(90, 96, 108))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    return path

if __name__ == "__main__":
    written, layers = [], {}
    for key, res, assets in (
            ("remote", f"{W}/gx6-remote/android/app/src/main/res",
             f"{W}/gx6-remote/assets"),
            ("watchtower", f"{W}/watch-tower/android/app/src/main/res",
             f"{W}/watch-tower/assets"),
            ("turbo", None, f"{W}/gx6-turbo/assets"),
            ("assistant", None, f"{W}/gx6-assistant/assets")):
        layers[key] = build(key)
        if res:
            android(layers[key], res, written)
        asset_set(layers[key], assets, written)
    written.append(sheet(layers, f"{W}/gx6-remote/demo/icon-sheet.png"))
    print("\n".join(sorted(set(written))))
    print(f"{len(set(written))} files")
