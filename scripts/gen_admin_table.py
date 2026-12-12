#!/usr/bin/env python3
"""Generates the three 32x32 textures of the Country Administration Table (top = a tiny territory map, side = steel panel
with a map strip, bottom = plain steel). Original, deterministic (seeded), no external inputs. Needs Pillow.

    python3 scripts/gen_admin_table.py          # writes src/main/resources/assets/borderlink/textures/block/country_admin_*.png
"""
import os
import random
from PIL import Image

OUT = "src/main/resources/assets/borderlink/textures/block"
N = 32


def steel(img, seed, base=(92, 100, 110)):
    rnd = random.Random(seed)
    for y in range(N):
        for x in range(N):
            v = rnd.randint(-7, 7) + (3 if (x + y) % 7 == 0 else 0)
            img.putpixel((x, y), tuple(max(0, min(255, c + v)) for c in base) + (255,))


def bevel(img, light=(150, 160, 172), dark=(52, 58, 66)):
    for i in range(N):
        img.putpixel((i, 0), light + (255,)); img.putpixel((0, i), light + (255,))
        img.putpixel((i, N - 1), dark + (255,)); img.putpixel((N - 1, i), dark + (255,))


def rect(img, x1, y1, x2, y2, fill=None, edge=None):
    for y in range(y1, y2 + 1):
        for x in range(x1, x2 + 1):
            edge_px = x in (x1, x2) or y in (y1, y2)
            c = edge if edge_px and edge else fill
            if c:
                img.putpixel((x, y), c + (255,))


def top():
    img = Image.new("RGBA", (N, N))
    steel(img, 11)
    rect(img, 3, 3, N - 4, N - 4, fill=(16, 28, 44), edge=(30, 44, 64))
    for g in range(6, N - 4, 5):                       # grid
        for k in range(4, N - 4):
            img.putpixel((g, k), (30, 52, 80, 255)); img.putpixel((k, g), (30, 52, 80, 255))
    rect(img, 6, 6, 15, 14, fill=(36, 110, 150), edge=(120, 200, 235))      # three territories
    rect(img, 17, 11, 25, 19, fill=(150, 110, 40), edge=(240, 200, 100))
    rect(img, 8, 18, 14, 25, fill=(140, 50, 70), edge=(235, 120, 140))
    for p in [(20, 24), (21, 24), (22, 24), (21, 23), (21, 25)]:               # a cursor cross
        img.putpixel(p, (255, 255, 255, 255))
    bevel(img)
    return img


def side():
    img = Image.new("RGBA", (N, N))
    steel(img, 23)
    rect(img, 4, 9, N - 5, 22, fill=(16, 28, 44), edge=(30, 44, 64))
    rect(img, 7, 12, 14, 19, fill=(36, 110, 150), edge=(120, 200, 235))
    rect(img, 17, 14, 24, 19, fill=(150, 110, 40), edge=(240, 200, 100))
    for p in [(2, 2), (N - 3, 2), (2, N - 3), (N - 3, N - 3)]:                 # rivets
        img.putpixel(p, (170, 178, 188, 255)); img.putpixel((p[0] + 1, p[1] + 1), (50, 56, 64, 255))
    bevel(img)
    return img


def bottom():
    img = Image.new("RGBA", (N, N))
    steel(img, 37, base=(70, 76, 84))
    bevel(img, light=(110, 118, 128), dark=(40, 44, 52))
    return img


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for name, fn in (("top", top), ("side", side), ("bottom", bottom)):
        fn().save(os.path.join(OUT, f"country_admin_{name}.png"), optimize=False)
    print("ok")
