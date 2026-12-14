"""Shared painting for the airport-style passport-control booth: polished steel, frosted lit glass, clear glass, black sign band with a
cyan pictogram, and a tiny 5x7 pixel font (original, drawn here). Neutral palette: steel greys, white, black and one cyan accent.
"""
import math

ACCENT = (88, 214, 232, 255)   # the e-gate's cyan status line
BLACK = (12, 12, 14, 255)
WHITE = (244, 246, 248, 255)


def _clamp(v):
    return max(0, min(255, int(round(v))))


def steel(s, name, base=184, streak=3, jitter=2, top=16, bottom=-20, spec=True):
    """Polished/brushed steel: horizontal brushing, a vertical reflective gradient and one soft specular band."""
    x0, y0, x1, y1 = s.box(name)
    px = s.img.load()
    h = max(1, y1 - y0 - 1)
    rows = [s.rng.randint(-streak, streak) if streak else 0 for _ in range(y1 - y0)]
    for y in range(y0, y1):
        t = (y - y0) / h
        g = top + (bottom - top) * t
        sp = 14 if spec and 0.2 < t < 0.3 else (6 if spec and 0.3 <= t < 0.36 else 0)
        for x in range(x0, x1):
            v = base + g + rows[y - y0] + (s.rng.randint(-jitter, jitter) if jitter else 0) + sp
            px[x, y] = (_clamp(v - 3), _clamp(v), _clamp(v + 5), 255)


def frost(s, name, base=236, glow=12, edge=-10):
    """Frosted white glass lit from within: soft light grey, brighter in the middle, with a faint vertical gradient and fine grain."""
    x0, y0, x1, y1 = s.box(name)
    px = s.img.load()
    w, h = max(1, x1 - x0 - 1), max(1, y1 - y0 - 1)
    for y in range(y0, y1):
        ty = (y - y0) / h
        for x in range(x0, x1):
            tx = (x - x0) / w
            v = base + glow * math.sin(math.pi * tx) * 0.6 + glow * 0.8 * math.sin(math.pi * ty) + (edge if ty > 0.9 else 0) + s.rng.randint(-1, 1)
            px[x, y] = (_clamp(v - 3), _clamp(v - 1), _clamp(v + 2), 255)


def clear_glass(s, name):
    """Very transparent glass with a faint cool tint and two soft diagonal glints."""
    x0, y0, x1, y1 = s.box(name)
    px = s.img.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            diag = ((x - x0) + (y - y0) * 2) % 26
            glint = 5 <= diag < 7 or 14 <= diag < 15
            px[x, y] = (232, 244, 250, 96) if glint else (196, 222, 234, 38)


def pictogram(d, x, y, size):
    """A cyan square with a black stylised officer-at-window: head and shoulders behind a counter, a passport on it."""
    u = size / 16.0
    p = lambda a, b: (x + round(a * u), y + round(b * u))
    d.rectangle([x, y, x + size - 1, y + size - 1], fill=ACCENT)
    d.ellipse([*p(5.5, 2.5), *p(10.5, 7.5)], fill=BLACK)                       # head
    d.pieslice([*p(3, 7.5), *p(13, 17)], 180, 360, fill=BLACK)                 # shoulders
    d.rectangle([*p(1.5, 10.5), *p(14.5, 12)], fill=ACCENT)                    # window gap (counter edge)
    d.rectangle([*p(1.5, 11.5), *p(14.5, 13)], fill=BLACK)                     # counter
    d.rectangle([*p(9, 9.5), *p(12.5, 11.5)], fill=ACCENT)                     # passport on the counter
    d.rectangle([*p(9, 9.5), *p(12.5, 11.5)], outline=BLACK)


# --- a 5x7 pixel font for the sign (only the letters used) ----------------------------------------------------------------
FONT = {
    "A": [".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"],
    "C": [".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."],
    "D": ["####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."],
    "E": ["#####", "#....", "#....", "####.", "#....", "#....", "#####"],
    "L": ["#....", "#....", "#....", "#....", "#....", "#....", "#####"],
    "N": ["#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"],
    "O": [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."],
    "P": ["####.", "#...#", "#...#", "####.", "#....", "#....", "#...."],
    "R": ["####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"],
    "S": [".####", "#....", "#....", ".###.", "....#", "....#", "####."],
    "T": ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."],
    " ": ["...", ".", ".", ".", ".", ".", "."],
}


def text_width(text, scale, gap=1):
    return sum((len(FONT[c][0]) * scale) + gap for c in text) - gap


def text(d, x, y, s, scale, fill, gap=1):
    """Draw ``s`` with its top-left at (x, y); each font pixel is ``scale`` x ``scale``."""
    cx = x
    for c in s:
        rows = FONT[c]
        for ry, row in enumerate(rows):
            for rx, ch in enumerate(row):
                if ch == "#":
                    d.rectangle([cx + rx * scale, y + ry * scale, cx + rx * scale + scale - 1, y + ry * scale + scale - 1], fill=fill)
        cx += len(rows[0]) * scale + gap
    return cx
