#!/usr/bin/env python3
"""Flat design mock-ups of three overhead lane-sign concepts (issue #9 design reset). NOT in-game renders:
they are original drawings (Pillow, Barlow SemiBold under SIL OFL; pictograms are simple geometry drawn here) pasted
into real in-game screenshots at the sign's actual on-screen size, so the viewing distance is honest.
Usage: overhead_concepts.py <screenshot_dir> <out_dir>"""
import sys, os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "../../assets-src/fonts/Barlow-SemiBold.ttf")
W, H = 1600, 580           # 32 x 11.6 model units at 50 px/unit
GREEN, AMBER, RED = (60, 214, 110), (255, 190, 50), (255, 90, 82)
NAVY, NAVY_DK, OFFWHITE = (23, 58, 99), (16, 40, 70), (245, 247, 250)

WORDS = {  # the public words the sign already has (no invented data)
    "en": {"open": "Open", "busy": "In use", "closed": "Closed", "emergency": "Emergency"},
    "fr": {"open": "Ouverte", "busy": "Occupée", "closed": "Fermée", "emergency": "Urgence"},
    "de": {"open": "Offen", "busy": "Besetzt", "closed": "Gesperrt", "emergency": "Notfall"},
}
STATE_COL = {"open": GREEN, "busy": AMBER, "closed": RED, "emergency": RED}
EXAMPLES = {"fr_en": ("fr", "en"), "de_en": ("de", "en"), "en_only": ("en", None)}

def font(sz): return ImageFont.truetype(FONT, sz)

def picto(d, state, cx, cy, s, fg):
    """Bold pictograms in a box of side s centred on (cx, cy)."""
    h = s / 2
    if state == "open":      # down arrow
        d.rectangle([cx - h * .22, cy - h * .8, cx + h * .22, cy + h * .1], fill=fg)
        d.polygon([(cx - h * .72, cy), (cx + h * .72, cy), (cx, cy + h * .8)], fill=fg)
    elif state == "busy":    # person
        d.ellipse([cx - h * .28, cy - h * .85, cx + h * .28, cy - h * .29], fill=fg)
        d.rounded_rectangle([cx - h * .5, cy - h * .15, cx + h * .5, cy + h * .85], radius=h * .3, fill=fg)
    elif state == "closed":  # cross
        w = int(h * .26)
        d.line([cx - h * .6, cy - h * .6, cx + h * .6, cy + h * .6], fill=fg, width=w)
        d.line([cx - h * .6, cy + h * .6, cx + h * .6, cy - h * .6], fill=fg, width=w)
    else:                    # warning triangle with exclamation
        d.polygon([(cx, cy - h * .85), (cx + h * .95, cy + h * .75), (cx - h * .95, cy + h * .75)], fill=fg)
        d.rectangle([cx - h * .09, cy - h * .3, cx + h * .09, cy + h * .25], fill=(0, 0, 0))
        d.ellipse([cx - h * .11, cy + h * .35, cx + h * .11, cy + h * .57], fill=(0, 0, 0))

def text_fit(d, xy, s, maxw, size, fill, anchor="lm"):
    f = font(size)
    while d.textlength(s, font=f) > maxw and size > 10:
        size -= 2; f = font(size)
    d.text(xy, s, font=f, fill=fill, anchor=anchor)

def lines(d, x, cy, maxw, primary, secondary, c1, c2, big, small):
    if secondary:
        text_fit(d, (x, cy - big * .38), primary, maxw, big, c1)
        text_fit(d, (x, cy + big * .62), secondary, maxw, small, c2)
    else:  # single-language: one larger line centred in the label area
        text_fit(d, (x, cy), primary, maxw, int(big * 1.15), c1)

def face_A(state, loc, sec):
    """Integrated lane indicator: navy panel, a dedicated square state cell, bilingual label area."""
    im = Image.new("RGB", (W, H), NAVY); d = ImageDraw.Draw(im)
    m = 36; cell = H - 2 * m
    d.rectangle([m, m, m + cell, H - m], fill=STATE_COL[state])
    picto(d, state, m + cell / 2, H / 2, cell * .66, (255, 255, 255) if state != "busy" else (30, 30, 30))
    x = m + cell + 70; mw = W - x - m - 20
    lines(d, x, H / 2, mw, WORDS[loc][state], WORDS[sec][state] if sec else None, (255, 255, 255), (184, 199, 217), 150, 84)
    return im

def face_B(state, loc, sec):
    """Restrained backlit wayfinding panel: off-white face, navy type, round state disc, hairline divider."""
    im = Image.new("RGB", (W, H), OFFWHITE); d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W - 1, H - 1], outline=NAVY, width=22)
    m = 70; r = (H - 2 * m) / 2
    d.ellipse([m, H / 2 - r, m + 2 * r, H / 2 + r], fill=STATE_COL[state])
    picto(d, state, m + r, H / 2, r * 1.15, (255, 255, 255) if state != "busy" else (30, 30, 30))
    x = m + 2 * r + 60; mw = W - x - m
    d.line([x - 30, H / 2 - r, x - 30, H / 2 + r], fill=(190, 200, 212), width=4)
    lines(d, x, H / 2, mw, WORDS[loc][state], WORDS[sec][state] if sec else None, NAVY_DK, (80, 100, 125), 150, 84)
    return im

def face_C(state, loc, sec):
    """Modular charcoal panel: separate pictogram and text modules with a gap; amber secondary line (LED family)."""
    im = Image.new("RGB", (W, H), (12, 14, 16)); d = ImageDraw.Draw(im)
    g = 22; mod = H - 2 * g
    d.rectangle([g, g, g + mod, H - g], fill=(32, 36, 40))
    picto(d, state, g + mod / 2, H / 2, mod * .62, STATE_COL[state])
    x0 = g + mod + g
    d.rectangle([x0, g, W - g, H - g], fill=(32, 36, 40))
    d.rectangle([x0, g, x0 + 18, H - g], fill=STATE_COL[state])
    x = x0 + 70
    lines(d, x, H / 2, W - g - x - 40, WORDS[loc][state], WORDS[sec][state] if sec else None, (255, 255, 255), AMBER, 150, 84)
    return im

CONCEPTS = {"A_integrated_indicator": face_A, "B_wayfinding_lightbox": face_B, "C_modular_panel": face_C}
STATES = ["open", "busy", "closed", "emergency"]

def sheet(name, fn, out):
    pad = 24; tw, th = 800, 290
    rows = len(EXAMPLES)
    im = Image.new("RGB", (len(STATES) * (tw + pad) + pad, rows * (th + pad + 40) + pad), (120, 124, 130)); d = ImageDraw.Draw(im)
    for r, (ek, (loc, sec)) in enumerate(EXAMPLES.items()):
        d.text((pad, pad + r * (th + pad + 40)), f"{name}  -  {ek.replace('_', ' / ')}", font=font(26), fill=(255, 255, 255))
        for c, st in enumerate(STATES):
            f = fn(st, loc, sec).resize((tw, th), Image.LANCZOS)
            im.paste(f, (pad + c * (tw + pad), pad + 36 + r * (th + pad + 40)))
    im.save(os.path.join(out, f"faces_{name}.jpg"), quality=90)

BOX = {"3m": (640, 93, 848, 167), "6m": (640, 157, 770, 206), "10m": (640, 231, 722, 260)}

def approach(shots, name, fn, out):
    """Paste the concept (FR/EN open) at the real sign's on-screen box in the real 3/6/10 m screenshots."""
    tiles = []
    for d_, (x0, y0, x1, y1) in BOX.items():
        bg = Image.open(os.path.join(shots, f"r1_idle_{d_}.png")).convert("RGB")
        face = fn("open", "fr", "en").resize((x1 - x0, y1 - y0), Image.LANCZOS)
        bg.paste(face, (x0, y0))
        crop = (320, max(0, y0 - 90), 960, max(0, y0 - 90) + 360)
        tiles.append(bg.crop(crop))
    sheet_ = Image.new("RGB", (640 * 3 + 20, 360), (255, 0, 255))
    for i, t in enumerate(tiles): sheet_.paste(t, (i * 650, 0))
    sheet_.save(os.path.join(out, f"approach_{name}.jpg"), quality=90)

def mounts(out):
    """Side elevations (1 unit = 1/16 block = 14 px): ceiling at top. A: rods + flush body, B: recessed lightbox, C: beam + pendants."""
    S = 14; im = Image.new("RGB", (1500, 420), (235, 237, 240)); d = ImageDraw.Draw(im)
    def ceiling(x0):
        d.rectangle([x0, 0, x0 + 440, 40], fill=(90, 94, 100))
    for i, (title, x0) in enumerate([("A  rods + flush body", 20), ("B  recessed lightbox", 520), ("C  beam + pendant module", 1020)]):
        ceiling(x0); d.text((x0, 380), title, font=font(26), fill=(30, 30, 30))
        cx = x0 + 220
        if i == 0:   # two stainless rods, 1/2 block drop, 2-deep body with aluminium top rail
            for rx in (cx - 90, cx + 90): d.rectangle([rx - 3, 40, rx + 3, 40 + 8 * S], fill=(170, 175, 182))
            d.rectangle([cx - 110, 40 + 8 * S, cx + 110, 40 + 8 * S + 3 * S], fill=NAVY)
            d.rectangle([cx - 110, 40 + 8 * S - 6, cx + 110, 40 + 8 * S], fill=(170, 175, 182))
        elif i == 1: # recessed: 1 block-high frame sunk into a ceiling pocket, 1.5 deep face, chamfer
            d.rectangle([cx - 140, 40, cx + 140, 40 + 4 * S], fill=(60, 64, 70))
            d.polygon([(cx - 120, 40 + 4 * S), (cx + 120, 40 + 4 * S), (cx + 100, 40 + 12 * S), (cx - 100, 40 + 12 * S)], fill=OFFWHITE, outline=NAVY)
        else:        # continuous header beam with a short pendant
            d.rectangle([x0, 40, x0 + 440, 40 + 3 * S], fill=(60, 64, 70))
            d.rectangle([cx - 4, 40 + 3 * S, cx + 4, 40 + 6 * S], fill=(170, 175, 182))
            d.rectangle([cx - 110, 40 + 6 * S, cx + 110, 40 + 6 * S + 9 * S], fill=(32, 36, 40))
    im.save(os.path.join(out, "mounts_side_elevation.jpg"), quality=90)

if __name__ == "__main__":
    shots, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for n, fn in CONCEPTS.items():
        sheet(n, fn, out); approach(shots, n, fn, out)
    mounts(out)
