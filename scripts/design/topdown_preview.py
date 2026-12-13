#!/usr/bin/env python3
"""Top-down geometry preview of one placed e-gate assembly (lane travelling EAST), drawn from the SHIPPED block models (not a mock-up):
door piers (gate_booth), side walls (egate_wall_*), the booth console (gate_reader_booth_left) rotated exactly as the blockstates rotate them.
Annotates the lane, the closed barriers, the passenger and where the scanner's screen faces. Pillow only; run from the repository root."""
import json, os, sys
from PIL import Image, ImageDraw, ImageFont

RES = "src/main/resources/assets/borderlink/models/block/"
S = 56          # px per block
def load(n): return json.load(open(RES + n + ".json"))["elements"]

def rot(x, z, k):               # k quarter turns clockwise (viewed from above) about the cell centre, units 1/16
    for _ in range(k % 4): x, z = 16 - z, x
    return x, z

def rects(model, k, cx, cz):    # world rectangles (blocks) of every element of a model placed at cell (cx, cz)
    out = []
    for e in load(model):
        (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
        a, b = rot(x0, z0, k), rot(x1, z1, k)
        out.append((cx + min(a[0], b[0]) / 16, cz + min(a[1], b[1]) / 16, cx + max(a[0], b[0]) / 16, cz + max(a[1], b[1]) / 16, y1, e["name"]))
    return out

def main(out):
    X0, Z0, W, H = 9.0, 41.0, 7.0, 5.0            # world window (blocks): x 9..16, z 41..46
    im = Image.new("RGB", (int(W * S) + 260, int(H * S) + 150), (24, 26, 30))
    d = ImageDraw.Draw(im)
    f = ImageFont.load_default()
    def px(x, z): return ((x - X0) * S + 10, (z - Z0) * S + 60)
    def box(r, col, outline=None):
        a, b = px(r[0], r[1]), px(r[2], r[3]); d.rectangle([a[0], a[1], b[0], b[1]], fill=col, outline=outline)
    # cell grid + chamber
    for cx in range(10, 14):
        for cz in range(42, 45):
            a, b = px(cx, cz), px(cx + 1, cz + 1); d.rectangle([a[0], a[1], b[0], b[1]], outline=(48, 52, 58))
    box((11, 43, 13, 44), (34, 40, 48))
    d.text(px(11.2, 43.05), "CHAMBER", fill=(120, 140, 160), font=f)
    items = []
    EAST_DOOR, EAST_WALL, EAST_READER = 1, 3, 1          # blockstate y 90 / 270 / 90
    for cx in (10, 13): items += rects("gate_booth", EAST_DOOR, cx, 43)
    for row in range(10, 14):
        for cz, side in ((42, "left"), (44, "right")):
            if cz == 44 and row == 13: continue
            part = "entry" if row == 10 else "exit" if (row == 13 and cz == 42) or (row == 12 and cz == 44) else "mid"
            items += rects(f"egate_wall_{part}_{side}", EAST_WALL, row, cz)
    reader = rects("gate_reader_booth_left", EAST_READER, 13, 44)
    for r in sorted(items + reader, key=lambda r: r[4]):
        col = (150, 156, 164) if r[4] > 6 else (70, 76, 84)
        if r[5].startswith(("pier", "wall", "console", "head", "deck", "body", "back", "plinth", "base")) or True:
            if "glass" in r[5] and "head" not in r[5]: col = (120, 190, 205)
            if r[5].startswith(("head", "deck")): col = (60, 150, 175) if "glass" in r[5] or "pad" in r[5] else (34, 36, 40)
            box(r, col, (20, 22, 26))
    # closed barriers (leaf line z=8 of each door cell)
    for cx in (10, 13): box((cx + 0.125, 43 + 0.47, cx + 0.875, 43 + 0.53), (120, 200, 230)) if False else None
    for cx in (10, 13):
        a, b = px(cx + 0.47, 43.1), px(cx + 0.53, 43.9); d.rectangle([a[0], a[1], b[0], b[1]], fill=(120, 200, 230))
    d.text(px(10.0, 41.8), "ENTRY barrier (closed)", fill=(120, 200, 230), font=f)
    d.text(px(12.55, 41.55), "EXIT barrier (closed)", fill=(120, 200, 230), font=f)
    # passenger standing before the exit barrier
    c = px(12.5, 43.5); d.ellipse([c[0] - 10, c[1] - 10, c[0] + 10, c[1] + 10], fill=(110, 150, 200))
    d.text((c[0] - 24, c[1] + 12), "passenger", fill=(190, 200, 220), font=f)
    # scanner screen plane: S-frame glass x 2.3..13.7 at z 9 -> cell (15.1 - z, x) -> east travel rotation
    def cell_to_world(x, z): wx, wz = rot(x, z, 1); return 13 + wx / 16, 44 + wz / 16
    g0, g1 = cell_to_world(15.1 - 9.0, 2.3), cell_to_world(15.1 - 9.0, 13.7)
    a, b = px(*g0), px(*g1); d.line([a, b], fill=(255, 220, 90), width=4)
    mid = cell_to_world(6.1, 8.0); m = px(*mid)
    d.text((m[0] + 6, m[1] - 4), "scanner screen", fill=(255, 220, 90), font=f)
    ax = px(13.5, 44.0); d.line([ax, (ax[0], ax[1] - 34)], fill=(255, 220, 90), width=2); d.polygon([(ax[0], ax[1] - 40), (ax[0] - 5, ax[1] - 30), (ax[0] + 5, ax[1] - 30)], fill=(255, 220, 90))
    d.text((px(13.0, 45.2)[0], px(13.0, 45.2)[1]), "(scanner column sits in the exit-barrier row,\n beside the exit pier: edge-on from the chamber)", fill=(230, 160, 160), font=f)
    d.text((10, 8), "CURRENT geometry (booth + scanner as pushed), top-down, travel EAST ->", fill=(235, 235, 235), font=f)
    d.text((10, 24), "from the shipped models; tilted head approximated by its un-tilted footprint", fill=(150, 156, 164), font=f)
    d.text((10, 40), "light = tall housings/walls, blue = glass, yellow = scanner screen plane and facing", fill=(150, 156, 164), font=f)
    im = im.resize((im.width * 2, im.height * 2), Image.NEAREST)
    im.save(out)

if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "topdown_preview.png")
