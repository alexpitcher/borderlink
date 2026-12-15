#!/usr/bin/env python3
"""Draws the inventory icon BorderLink supplies for Saro's Road Signs' `custom_sign` item (#27).

Saro's Road Signs 4.17 registers the `custom_sign` item without a model, so it draws as a missing-model cube in the inventory.
BorderLink's jar adds assets/saros_road_signs_mod/models/item/custom_sign.json pointing at this original 32x32 icon (a blank sign plate with a
pencil, in the size and flat style of Saro's own sign sprites). Nothing of Saro's is copied or changed.

  python3 scripts/addon_fixes/saro_custom_sign_icon.py      # writes src/main/resources/assets/borderlink/textures/item/saro_custom_sign.png
"""
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/borderlink/textures/item/saro_custom_sign.png"
PLATE_EDGE, PLATE, PENCIL, TIP, RUBBER = (0, 70, 160, 255), (255, 255, 255, 255), (235, 170, 40, 255), (30, 30, 30, 255), (220, 120, 120, 255)


def main():
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle((3, 5, 28, 26), fill=PLATE_EDGE)
    d.rectangle((5, 7, 26, 24), fill=PLATE)
    for i in range(10):
        d.rectangle((10 + i, 19 - i, 11 + i, 20 - i), fill=PENCIL)
    d.polygon([(8, 21), (10, 23), (8, 23)], fill=TIP)
    d.rectangle((19, 10, 22, 11), fill=RUBBER)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    im.save(OUT)
    print(f"wrote {OUT}")


if __name__ == "__main__":
    main()
