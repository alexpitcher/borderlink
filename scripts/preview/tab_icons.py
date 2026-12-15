#!/usr/bin/env python3
"""Preview the booklet's side-tab icons (client/pass/TabIcons.java) the way the screen draws them: the tab's own size, fill and ink.

    python3 scripts/preview/tab_icons.py [--out build/preview/tab_icons.png] [--scale 8]

It parses the bitmaps out of TabIcons.java, so what you see is what the game draws. Needs pillow.
"""
import argparse
import re
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/io/github/alexpitcher/borderlink/client/pass/TabIcons.java"
ORDER = ["identity", "visas", "travel", "stats", "settings"]
NAMES = {"identity": "Identity", "visas": "Visas", "travel": "Travel", "stats": "Stats", "settings": "Settings"}

COVER = (184, 218, 98)      # the green cover used in the showcase screenshots
PAPER = (242, 234, 214)
INK = (70, 52, 38)
EDGE = (110, 140, 50)


def load():
    text = SRC.read_text()
    block = text[text.index("ICONS-BEGIN"):text.index("ICONS-END")]
    out = {}
    for m in re.finditer(r'"(\w+)",\s*new String\[\] \{(.*?)\}\)?[,;]', block, re.S):
        out[m.group(1)] = re.findall(r'"([.#]+)"', m.group(2))
    return out


def mix(a, b, t):
    return tuple(round(a[i] * (1 - t) + b[i] * t) for i in range(3))


def draw_tab(d, x, y, scale, icons, name, selected):
    w, h = (24, 36) if selected else (20, 36)
    fill = PAPER if selected else mix(COVER, (255, 255, 255), 0.15)
    d.rectangle([x, y, x + w * scale - 1, y + h * scale - 1], fill=fill, outline=EDGE, width=scale)
    rows = icons[name]
    ix = x + ((w - 14) // 2) * scale
    iy = y + 11 * scale
    for r, row in enumerate(rows):
        for c, ch in enumerate(row):
            if ch == "#":
                d.rectangle([ix + c * scale, iy + r * scale, ix + (c + 1) * scale - 1, iy + (r + 1) * scale - 1], fill=INK)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=str(ROOT / "build/preview/tab_icons.png"))
    ap.add_argument("--scale", type=int, default=8)
    a = ap.parse_args()
    icons = load()
    for n in ORDER:
        assert n in icons and len(icons[n]) == 14 and all(len(r) == 14 for r in icons[n]), f"{n} must be 14 x 14"
    s = a.scale
    pad = 16
    # one sheet: the five tabs stacked as in the booklet (one selected), and a row of 1x actual-size tabs beside it
    W = pad * 3 + 24 * s + 5 * 26 * 2 + 40
    H = pad * 2 + 5 * 40 * s
    img = Image.new("RGB", (max(W, 640), H), (34, 40, 36))
    d = ImageDraw.Draw(img)
    y = pad
    for i, n in enumerate(ORDER):
        draw_tab(d, pad, y, s, icons, n, i == 2)
        d.text((pad + 28 * s, y + 14 * s), NAMES[n], fill=(230, 230, 230))
        y += 40 * s
    # actual size (x2 for the eye): selected tab each
    x = pad * 2 + 90 + 24 * s
    for n in ORDER:
        draw_tab(d, x, pad, 2, icons, n, False)
        draw_tab(d, x, pad + 90, 2, icons, n, True)
        x += 24 * 2 + 6
    d.text((pad * 2 + 90 + 24 * s, pad + 76), "unselected, 2x", fill=(200, 200, 200))
    d.text((pad * 2 + 90 + 24 * s, pad + 90 + 76), "selected, 2x", fill=(200, 200, 200))
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    img.save(a.out)
    print(a.out)


if __name__ == "__main__":
    main()
