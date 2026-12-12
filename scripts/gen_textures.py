#!/usr/bin/env python3
"""Deterministic generator for BorderLink's prototype textures (16x16, original, procedural).

Output is byte-reproducible (fixed seed, no timestamps). Run from the repo root:  python3 scripts/gen_textures.py
Requires Pillow. These are placeholders for issue #3's polished assets; see docs/assets/register.md.
"""
import os
import random
from PIL import Image

OUT = "src/main/resources/assets/borderlink/textures"
rng = random.Random(1203)


def save(img, rel):
    path = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, optimize=False, pnginfo=None)


def metal(base, jitter=6):
    img = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            j = rng.randint(-jitter, jitter)
            img.putpixel((x, y), (base[0] + j, base[1] + j, base[2] + j, 255))
    for i in range(16):  # bevel
        for c in ((i, 0), (0, i)):
            r, g, b, a = img.getpixel(c)
            img.putpixel(c, (min(r + 25, 255), min(g + 25, 255), min(b + 25, 255), 255))
        for c in ((i, 15), (15, i)):
            r, g, b, a = img.getpixel(c)
            img.putpixel(c, (max(r - 25, 0), max(g - 25, 0), max(b - 25, 0), 255))
    return img


def screen(accent):
    img = metal((30, 34, 40), 2)
    for y in range(2, 14):
        for x in range(2, 14):
            img.putpixel((x, y), (12, 18, 30, 255))
    # chevron + text-bar glyphs: shape, not colour, carries meaning
    for i in range(5):
        img.putpixel((4 + i, 4 + i), accent + (255,))
        img.putpixel((4 + i, 11 - i), accent + (255,))
    for x in range(9, 13):
        img.putpixel((x, 7), (220, 220, 220, 255))
        img.putpixel((x, 9), (140, 140, 140, 255))
    return img


def glass():
    img = Image.new("RGBA", (16, 16), (150, 190, 210, 90))
    for i in range(16):
        for c in ((i, 0), (0, i), (i, 15), (15, i)):
            img.putpixel(c, (210, 225, 235, 200))
    for i in range(3, 10):  # reflection streak
        img.putpixel((i + 2, 16 - i - 3), (235, 245, 250, 150))
    return img


def passport():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y in range(1, 15):
        for x in range(3, 13):
            img.putpixel((x, y), (28, 52, 110, 255))
    for x in range(3, 13):
        img.putpixel((x, 1), (60, 90, 160, 255))
        img.putpixel((x, 14), (15, 30, 70, 255))
    for y in range(1, 15):
        img.putpixel((3, y), (15, 30, 70, 255))
    for (x, y) in [(7, 5), (8, 5), (6, 6), (9, 6), (6, 7), (9, 7), (7, 8), (8, 8)]:  # emblem ring
        img.putpixel((x, y), (220, 190, 80, 255))
    for x in range(5, 11):
        img.putpixel((x, 11), (220, 190, 80, 255))
    return img


save(metal((92, 100, 110)), "block/gate_frame.png")
save(glass(), "block/gate_glass.png")
save(metal((70, 76, 84)), "block/reader_side.png")
save(screen((90, 200, 130)), "block/reader_front.png")
save(metal((64, 70, 80)), "block/kiosk_side.png")
save(screen((90, 160, 230)), "block/kiosk_front.png")
save(passport(), "item/passport.png")
print("ok")
