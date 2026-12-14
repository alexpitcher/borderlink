"""Border Operations Console design source. Operator looks north, coordinates in sixteenths."""
import json
import math
import sys
from pathlib import Path

from PIL import ImageFont

if not __package__:
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from author.model import Model
from author.sheet import Sheet

ROOT = Path(__file__).resolve().parents[2]
CELLS = {"dl": (0, 0, 0), "dc": (16, 0, 0), "dr": (32, 0, 0),
         "wl": (0, 0, 16), "ch": (16, 0, 16), "wr": (32, 0, 16),
         "ml": (0, 16, 0), "mc": (16, 16, 0), "mr": (32, 16, 0)}
EYE = (24, 21.6, 29.5)
TOP = 12.4
WIDTH, HEIGHT = 14.72, 9.2
EDGE, GLASS, BASE = .28, 3.7, 14.6
PITCH = WIDTH + 2*EDGE
CONTROLS = {"mute": (14.25, 13.5, 16.65, 15.9), "ack": (31.35, 13.5, 33.75, 15.9)}


def materials():
    s = Sheet("console", 78, size=512)
    d = s.draw()
    palette = {
        "alloy": (164, 176, 187), "rail": (88, 104, 119), "frame": (48, 61, 73),
        "deck": (37, 46, 55), "glass": (14, 23, 32), "trim": (20, 28, 35),
        "weave": (72, 85, 98), "padded": (47, 57, 68), "ice": (79, 192, 204),
    }
    for i, (name, color) in enumerate(palette.items()):
        x, y, r, b = s.region(name, i % 5 * 3, i // 5 * 2, 3, 2)
        s.fill_noise(name, color, jitter=1, streak=1 if name in ("alloy", "rail") else 0)
        if name not in ("glass", "ice"):
            s.gradient(name, 8, -9)
            d.line((x, y, r-1, y), tuple(v+15 for v in color))
        if name in ("weave", "padded"):
            for j in range(y+2, b, 3):
                d.line((x, j, r-1, j), tuple(v-4 for v in color))

    def label(x, y, text, size, color, align="lm"):
        f = ImageFont.truetype(str(ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"), size)
        d.text((x, y), text, font=f, fill=color, anchor=align)

    def brand(x, y, color):
        for offset in (0, 14):
            d.polygon([(x+offset, y-10), (x+offset+9, y-10), (x+offset+1, y+10), (x+offset-8, y+10)], color)
        label(x+30, y-1, "BorderLink", 25, color)

    for i, name in enumerate(("speaker", "system", "authority")):
        x, y, r, b = s.region(name, 0, 4+i, 16, 1)
        d.rectangle((x, y, r-1, b-1), "#24313c")
        if name == "speaker":
            for j in range(y+6, b-4, 5):
                for k in range(152, 360, 6):
                    d.ellipse((k, j, k+3, j+3), "#09111b")
        if name == "system":
            brand(178, y+16, "#d9e6ed")
        if name == "authority":
            label(256, y+15, "B O R D E R    /    O P S     01", 20, "#c7d4dc", "mm")

    s.region("keys", 0, 7, 9, 3)
    d.rectangle((0, 224, 287, 319), "#0c151b")
    for j, row in enumerate(("1234567890-=", "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")):
        for i, char in enumerate(row):
            x, y = 6 + j*6 + i*19, 228 + j*18
            d.rounded_rectangle((x, y, x+16, y+15), 2, "#455664")
            label(x+8, y+7, char, 11, "#d0e1ea", "mm")
        d.rounded_rectangle((x+19, y, 279, y+15), 2, "#344451")
    for x, r in ((6, 38), (41, 62), (65, 197), (200, 225), (228, 248), (251, 279)):
        d.rounded_rectangle((x, 300, r, 314), 2, "#42525e")
    for i, (name, color) in enumerate((("mute", "#77d6de"), ("ack", "#ffbd63"))):
        x, y, r, b = s.region(name, 9+i*2, 7, 2, 2)
        d.rectangle((x, y, r-1, b-1), "#111d25")
        d.rounded_rectangle((x+3, y+3, r-4, b-4), 7, outline=color, width=3)
        label(x+32, y+29, name.upper(), 21, color, "mm")
        d.rectangle((x+22, b-14, r-22, b-12), color)
    s.region("ball", 13, 7, 2, 2)
    d.rectangle((416, 224, 479, 287), "#17232b")
    d.ellipse((419, 227, 476, 284), "#0a131c", outline="#899ca8", width=2)
    for i in range(22):
        v = 50 + 6*i
        d.ellipse((426+i*.55, 234+i*.55, 469-i*1.45, 277-i*1.45), (v, v+10, v+18))
    s.region("spine", 0, 10, 8, 4)
    d.rectangle((0, 320, 255, 447), "#40505d")
    brand(52, 374, "#d9e4eb")
    label(128, 404, "B O R D E R    O P E R A T I O N S", 11, "#a6bfcc", "mm")
    s.region("rear", 8, 10, 8, 4)
    d.rectangle((256, 320, 511, 447), "#40505d")
    for i in range(34):
        x = 284+i*6
        d.line((x, 410, x-5, 426), "#1a2832", 3)
    s.region("service", 0, 14, 6, 2)
    d.rectangle((0, 448, 191, 511), "#303f4c")
    label(12, 469, "BL    /    C 01", 13, "#cbd6de")
    for i in range(12):
        d.line((102+6*i, 464, 102+6*i, 494), "#13222c", 3)
    d.line((12, 491, 36, 491), "#5ab3bf", 3)
    s.region("seam", 6, 14, 6, 2)
    d.rectangle((192, 448, 383, 511), "#364552")
    d.line((194, 453, 381, 453), "#61717d", 2)
    d.line((194, 506, 381, 506), "#212d36", 2)
    s.region("access", 12, 14, 4, 2)
    d.rectangle((384, 448, 511, 511), "#82919d")
    d.rectangle((388, 451, 507, 508), outline="#283946", width=2)
    d.line((391, 454, 504, 454), "#b6c2ce")
    d.rectangle((438, 456, 457, 458), "#344550")
    for x in range(405, 491, 5):
        d.line((x, 491, x-3, 500), "#2f414f", 2)
    return s


def model():
    m = Model("console", materials())

    def box(cell, name, a, b, mat, yaw=0, pivot=None, **faces):
        def local(p):
            return [round(t-o, 4) for t, o in zip(p, CELLS[cell])]
        rot = ("y", yaw, local(pivot)) if yaw else None
        m.box(cell+"/"+name, local(a), local(b), mat, faces=faces, rot=rot)

    for cell, x, r in (("dl", 0, 16), ("dc", 16, 32), ("dr", 32, 48)):
        box(cell, "rim", (x, 11, 1), (r, 11.6, 18), "alloy")
        box(cell, "surface", (x, 11.6, 1), (r, TOP, 18), "deck")
        box(cell, "rail", (x+.1, 9.55, 1.7), (r-.1, 11, 16.8), "frame")
    box("dc", "bridge", (10, 4, 2.5), (38, 9.55, 4.5), "frame", north="seam")
    for left, cell, wing in ((True, "dl", "wl"), (False, "dr", "wr")):
        def side(part, name, a, b, mat, turn=0, **faces):
            if not left:
                a, b = (48-b[0], a[1], a[2]), (48-a[0], b[1], b[2])
            box(part, name, a, b, mat, turn if left else -turn, (0 if left else 48, 0, 18), **faces)

        side(cell, "foot", (2, 0, 3), (10, 1.2, 16), "trim")
        side(cell, "support", (1, 1.2, 2), (11, 9.55, 17), "frame", north="service")
        outside = "west" if left else "east"
        side(cell, "cheek", (.55, 1.55, 2.3), (1, 10.2, 16.9), "alloy", **{outside: "access"})
        side(wing, "base", (2, 0, 18), (9.5, 1.15, 30.6), "trim", 22.5)
        side(wing, "pod", (.9, 1.15, 17.7), (10.4, 10.9, 31), "frame", 22.5)
        side(wing, "end", (1.3, 1.6, 31), (10, 10.25, 31.22), "rail", 22.5, south="seam")
        side(wing, "vent", (1.6, 3.1, 31.22), (9.7, 6.3, 31.32), "trim", 22.5, south="service")
        side(wing, "skin", (.45, 1.55, 18.2), (.9, 10.2, 30.8), "alloy", 22.5, **{outside: "access"})
        side(wing, "rim", (0, 10.9, 18), (11, 11.5, 32), "alloy", 22.5)
        side(wing, "return", (0, 11.5, 18), (11, TOP-.09, 32), "deck", 22.5)

    # The screen divisions hinge on the front edge, not the rear edge of the case.
    for i, (cell, strip, back) in enumerate((("ml", "speaker", "rear"), ("mc", "system", "spine"), ("mr", "authority", "rear"))):
        x = 24 + (i-1.5)*PITCH
        r = x + PITCH
        pivot = (r if i == 0 else x, 0, GLASS+.12)

        def panel(name, a, b, mat, **faces):
            box(cell, name, a, b, mat, (1-i)*22.5, pivot, **faces)

        panel("rail", (x, TOP, 2.3), (r, BASE-.45, 4.35), "rail", south=strip)
        panel("bezel", (x, BASE-.45, 2.58), (r, BASE+HEIGHT+EDGE, GLASS+.12), "trim")
        panel("edge", (x, BASE+HEIGHT+EDGE, 2.59), (r, BASE+HEIGHT+.44, GLASS+.08), "alloy")
        panel("back", (x+.16, BASE+.1, 2.34), (r-.16, BASE+HEIGHT-.25, 2.58), "frame", north=back)
        panel("glass", (x+EDGE, BASE, GLASS+.12), (r-EDGE, BASE+HEIGHT, GLASS+.18), "glass")
        if i != 1:
            end = x if i == 0 else r-.14
            end += -.08 if i == 0 else .08
            panel("cap", (end, BASE-.45, 2.51), (end+.14, BASE+HEIGHT+EDGE, GLASS+.19), "rail", up=None, down=None)

    box("dc", "inlay", (13.4, TOP, 11.4), (34.6, TOP+.12, 17), "trim")
    box("dc", "keys", (17.35, TOP+.12, 12.8), (27.5, TOP+.22, 16.55), "frame", up="keys")
    box("dc", "socket", (28.05, TOP+.12, 13.5), (30.45, TOP+.35, 15.9), "rail", up="ball")
    for key, (x, z, r, b) in CONTROLS.items():
        box("dc", key, (x, TOP+.12, z), (r, TOP+.44, b), "frame", up=key)
    for i in range(3):
        x = 27.8+i*.76
        box("dc", f"link_{i}", (x, 13.17, 4.35), (x+.44, 13.37, 4.44), "ice" if i != 2 else "rail")

    def seat(name, a, b, mat, yaw=0, pivot=None, **faces):
        box("ch", name, a, b, mat, yaw, pivot, **faces)

    for i, angle in enumerate((-45, 45)):
        seat(f"base_{i}", (17.5, .64, 28.2), (30.5, 1.15, 29.2), "rail", angle, (24, 0, 28.7))
    for x in (19.4, 28.6):
        for z in (24.1, 33.3):
            seat(f"wheel_{x}_{z}", (x-.62, 0, z-.62), (x+.62, .77, z+.62), "trim")
    seat("swivel", (23.1, 1.15, 27.8), (24.9, 5.7, 29.6), "alloy")
    seat("pan", (18.5, 5.7, 23.7), (29.5, 6.6, 34.2), "frame")
    seat("seat", (18.85, 6.6, 23.4), (29.15, 7.95, 33.9), "weave")
    seat("lumbar", (20.1, 8, 32.55), (27.9, 12, 34.55), "padded")
    seat("upper", (20.1, 12, 32.97), (27.9, 17.8, 34.55), "weave", south="seam")
    seat("spline", (23.25, 6.45, 34.05), (24.75, 18.95, 34.88), "rail")
    seat("headrest", (21.2, 18.6, 32.45), (26.8, 21.4, 34.57), "weave", south="seam")
    seat("neck", (21.55, 18.13, 32.15), (26.45, 19.15, 32.85), "padded")
    seat("arm_bridge", (17.49, 6.05, 28.6), (30.51, 6.55, 30.05), "rail")
    for sign, key in ((-1, "left"), (1, "right")):
        x, a = 24+sign*3.9, 24+sign*6.15
        seat(key+"_bolster", (min(x, x+sign*1.65), 8.1, 32.3), (max(x, x+sign*1.65), 15.95, 34.45),
             "padded", sign*22.5, (x, 0, 34.45))
        seat(key+"_shoulder", (min(x, x+sign*1.22), 15.95, 32.8), (max(x, x+sign*1.22), 17.35, 34.45),
             "weave", sign*22.5, (x, 0, 34.45))
        h = 24+sign*2.8
        seat(key+"_head", (min(h, h+sign*.78), 18.7, 32.45), (max(h, h+sign*.78), 21.05, 34.55),
             "padded", sign*22.5, (h, 0, 34.55))
        seat(key+"_thigh", (x+sign*.6-.75, 7.05, 24.2), (x+sign*.6+.75, 8.55, 32.98), "padded")
        seat(key+"_arm", (a-.36, 6.55, 28.6), (a+.36, 10.65, 30.05), "rail")
        seat(key+"_saddle", (a-.72, 10.4, 26.1), (a+.72, 10.85, 32), "rail")
        seat(key+"_rest", (a-.94, 10.85, 25.45), (a+.94, 11.72, 32.1), "weave")
    m.options["outputs"] = {"console_"+key: {"include": [key+"/*"], "emissive": ["dc/link_0", "dc/link_1"]} for key in CELLS}
    return m


def geometry(m):
    screens = {}
    for el in m.elements:
        if not el["name"].endswith("/glass"):
            continue
        cell = el["name"].split("/")[0]
        offset = CELLS[cell]
        _, angle, pivot = el["rot"] or ("y", 0, (0, 0, 0))
        c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
        x, z = el["from"][0]-pivot[0], el["to"][2]-pivot[2]+.06
        origin = [offset[0]+pivot[0]+x*c+z*s, offset[1]+el["to"][1], offset[2]+pivot[2]-x*s+z*c]
        screens[cell] = {"origin": [round(t, 5) for t in origin], "yaw": angle,
                         "u": [round(WIDTH*c, 5), 0, round(-WIDTH*s, 5)], "v": [0, -HEIGHT, 0]}
    return {"screens": screens, "pads": CONTROLS, "eye": EYE, "cells": CELLS}


if __name__ == "__main__":
    assembly = model()
    assembly.write_bbmodel(ROOT / "assets-src/blockbench/console.bbmodel", "console")
    target = ROOT / "assets-src/console-concepts/console_geometry.json"
    target.parent.mkdir(exist_ok=True)
    target.write_text(json.dumps(geometry(assembly), indent=2) + "\n")
    states = {f"facing={direction},part={part}": {"model": "borderlink:block/console_"+part, "y": i*90}
              for i, direction in enumerate(("north", "east", "south", "west")) for part in CELLS}
    (ROOT / "src/main/resources/assets/borderlink/blockstates/operations_console.json").write_text(
        json.dumps({"variants": states}, indent=2) + "\n")
