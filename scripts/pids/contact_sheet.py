#!/usr/bin/env python3
"""Cuts the passenger-display region out of the real-client cancellation-flow screenshots (TransitShowcase -Pcancelflow) and lays every board
(rows) against every page (columns) in one labelled image per stage of the flow.
Usage: contact_sheet.py <screenshots dir> <out dir>"""
import os, sys, glob
from PIL import Image, ImageDraw

src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
CROP = (556, 410, 846, 545)
STATES = [("0_before", "0 - before: boards as MTR reports them"), ("1_both_cancelled", "1 - two services cancelled in the dashboard"),
          ("2_second_reinstated", "2 - the second service reinstated"), ("3_after_departure", "3 - after MTR dropped the first cancelled service (departed)"),
          ("4_all_reinstated", "4 - everything reinstated")]
for tag, title in STATES:
    boards = sorted({os.path.basename(f).split("cx_%s_" % tag)[1].rsplit("_p", 1)[0] for f in glob.glob(os.path.join(src, "cx_%s_*_p0.png" % tag))})
    if not boards:
        continue
    w, h = CROP[2] - CROP[0], CROP[3] - CROP[1]
    sheet = Image.new("RGB", (110 + 4 * (w + 6), 30 + len(boards) * (h + 6)), (24, 24, 28))
    d = ImageDraw.Draw(sheet)
    d.text((6, 8), title, fill=(255, 255, 255))
    for r, b in enumerate(boards):
        d.text((6, 30 + r * (h + 6) + h // 2), b, fill=(200, 200, 200))
        for p in range(4):
            f = os.path.join(src, "cx_%s_%s_p%d.png" % (tag, b, p))
            if os.path.exists(f):
                sheet.paste(Image.open(f).convert("RGB").crop(CROP), (110 + p * (w + 6), 30 + r * (h + 6)))
    sheet.save(os.path.join(out, "boards-%s.png" % tag))
    print("wrote", tag, len(boards), "boards")
