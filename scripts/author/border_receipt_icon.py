#!/usr/bin/env python3
"""Draws the 16x16 inventory icon of the Border receipt item (#137, option A of the approved design preview).

A paper slip with three lines of text and a round red stamp. Original art; the editable source of
src/main/resources/assets/borderlink/textures/item/border_receipt.png.

  python3 scripts/author/border_receipt_icon.py
"""
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/borderlink/textures/item/border_receipt.png"
PAPER, INK, STAMP, EDGE = (240, 232, 208, 255), (60, 52, 44, 255), (170, 40, 40, 255), (120, 108, 86, 255)


def main():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle((3, 1, 12, 14), fill=PAPER, outline=EDGE)
    d.line((5, 4, 10, 4), fill=INK)
    d.line((5, 6, 9, 6), fill=INK)
    d.line((5, 8, 8, 8), fill=INK)
    d.ellipse((7, 9, 12, 13), outline=STAMP)
    d.point((9, 11), fill=STAMP)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    im.save(OUT)
    print(f"wrote {OUT}")


if __name__ == "__main__":
    main()
