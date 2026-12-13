"""Original 16x16 inventory icon for the checkpoint inspector: a magnifying lens over a lane plan. Hand-placed pixels; deterministic.

Run: python3 scripts/author/inspector_icon.py
"""
from pathlib import Path

from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/borderlink/textures/item/checkpoint_inspector.png"

NAVY = (23, 58, 99, 255)
GRID = (52, 96, 150, 255)
LINE = (214, 228, 240, 255)
RIM = (240, 190, 70, 255)
GLASS = (150, 210, 235, 255)
HANDLE = (120, 84, 52, 255)
EDGE = (9, 22, 42, 255)


def main():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(1, 15):
        for x in range(1, 15):
            px[x, y] = NAVY
    for i in range(1, 15):
        px[i, 1] = px[i, 14] = px[1, i] = px[14, i] = EDGE
    for y in (4, 8, 12):
        for x in range(2, 14):
            px[x, y] = GRID
    for x in (4, 8, 12):
        for y in range(2, 14):
            px[x, y] = GRID
    ring = [(5, 3), (6, 3), (7, 3), (8, 3), (4, 4), (9, 4), (3, 5), (10, 5), (3, 6), (10, 6), (3, 7), (10, 7), (4, 8), (9, 8), (5, 9), (6, 9), (7, 9), (8, 9)]
    for y in range(4, 9):
        for x in range(4, 10):
            px[x, y] = GLASS
    for x, y in ring:
        px[x, y] = RIM
    for x, y in ((5, 5), (6, 5), (6, 6)):           # a door line seen through the lens
        px[x, y] = LINE
    for x, y in ((10, 10), (11, 11), (12, 12), (13, 13)):   # the handle
        px[x, y] = HANDLE
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)


if __name__ == "__main__":
    main()
