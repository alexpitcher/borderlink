#!/usr/bin/env python3
"""Draws a SIMULATED preview of the board draw calls recorded by test_board.js --dump (Pillow, repository font; JCM's real font and
renderer are not used). For layout review only; it is not an in-game screenshot.
Usage: preview.py dump.json out.png key [key ...]"""
import json, sys, glob, os
from PIL import Image, ImageDraw, ImageFont

dump = json.load(open(sys.argv[1])); keys = sys.argv[3:]; K = 8
fonts = glob.glob(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "borderlink", "font", "*.ttf"))
FONT = fonts[0] if fonts else "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
# Barlow has no Cyrillic: Russian text is drawn with the repository's PT Sans instead (JCM itself uses Minecraft's font).
CYRILLIC = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets-src", "fonts", "PTSans-Bold.ttf")
panels = []
for key in keys:
    b = dump[key]; W, H = int(b["W"] * K), int(b["H"] * K); im = Image.new("RGB", (W, H), (0, 0, 0)); d = ImageDraw.Draw(im)
    for c in b["calls"]:
        col = (c["colour"] >> 16 & 255, c["colour"] >> 8 & 255, c["colour"] & 255)
        if c["kind"] == "rect":
            d.rectangle([c["x"] * K, c["y"] * K, (c["x"] + c["w"]) * K, (c["y"] + c["h"]) * K], fill=col)
        else:
            s = str(c["text"]).split("|")[0]; th = 9 * c["scale"] * K; tw = c["w"] * c["scale"] * K
            face = CYRILLIC if any("\u0400" <= ch <= "\u04FF" for ch in s) and os.path.exists(CYRILLIC) else FONT
            f = ImageFont.truetype(face, max(6, int(th * 0.85))); bb = d.textbbox((0, 0), s, font=f); sw = max(1, bb[2] - bb[0])
            t = Image.new("RGBA", (sw + 4, int(th) + 8), (0, 0, 0, 0)); ImageDraw.Draw(t).text((2, 0), s, font=f, fill=col + (255,))
            t = t.resize((int(min(sw + 4, tw)), t.height))
            x = c["x"] * K - (t.width if c["align"] == "r" else t.width / 2 if c["align"] == "c" else 0)
            im.paste(t, (int(x), int(c["y"] * K)), t)
    panels.append(im)
Wt = max(p.width for p in panels); Ht = sum(p.height + 12 for p in panels)
out = Image.new("RGB", (Wt, Ht), (60, 60, 60)); y = 0
for p in panels: out.paste(p, (0, y)); y += p.height + 12
out.save(sys.argv[2]); print(sys.argv[2], out.size)
