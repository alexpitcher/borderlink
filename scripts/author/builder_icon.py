"""Original 16x16 inventory icon for the checkpoint builder: a blueprint card with a lane plan (two door lines, the reader, a travel arrow).

Hand-placed pixels only; nothing is copied. Run: python3 scripts/author/builder_icon.py  (writes the PNG; deterministic).
"""
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/borderlink/textures/item/checkpoint_builder.png"

NAVY = (23, 58, 99, 255)
DEEP = (15, 38, 70, 255)
GRID = (52, 96, 150, 255)
LINE = (214, 228, 240, 255)
STEEL = (170, 182, 196, 255)
GREEN = (74, 200, 120, 255)
AMBER = (240, 190, 70, 255)
EDGE = (9, 22, 42, 255)


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(1, 15):
        for x in range(1, 15):
            px[x, y] = NAVY
    for x in range(1, 15):
        px[x, 1] = px[x, 14] = EDGE
    for y in range(1, 15):
        px[1, y] = px[14, y] = EDGE
    for y in (4, 7, 10, 13):                       # blueprint grid
        for x in range(2, 14):
            px[x, y] = GRID
    for x in (4, 7, 10, 13):
        for y in range(2, 14):
            px[x, y] = GRID
    for y in (3, 11):                              # the two door lines
        for x in (6, 9):
            px[x, y] = LINE
            px[x, y + 1] = LINE
        px[7, y] = px[8, y] = STEEL
    px[11, 11] = px[11, 12] = AMBER                # the reader beside the exit line
    for y in range(5, 10):                         # travel arrow
        px[7, y] = GREEN
        px[8, y] = GREEN
    px[6, 8] = px[9, 8] = GREEN
    px[5, 9] = px[10, 9] = DEEP
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)


if __name__ == "__main__":
    main()
