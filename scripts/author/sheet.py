"""Texture-sheet painting helpers for the BorderLink authoring tool (original, procedural, seeded).

A *sheet* is one square PNG covering 16x16 model units (so 8 texels per unit at 128 px). Named *regions* are
rectangles in model units; models reference regions rather than raw UVs, which keeps faces and pixels in step.
"""
import random

from PIL import Image, ImageDraw

SIZE = 128  # default; a sheet may use a larger power of two
TPU = SIZE // 16  # texels per model unit at the default size


class Sheet:
    def __init__(self, name, seed, size=SIZE):
        self.name = name
        self.size = size
        self.tpu = size // 16
        self.img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.regions = {}
        self.rng = random.Random(seed)

    # ---- layout -------------------------------------------------------------------------------------------
    def region(self, name, u, v, w, h):
        """Declare a region (model units). Regions must not overlap."""
        for other, (ou, ov, ow, oh) in self.regions.items():
            if u < ou + ow and ou < u + w and v < ov + oh and ov < v + h:
                raise ValueError(f"region {name} overlaps {other} on sheet {self.name}")
        if u < 0 or v < 0 or u + w > 16 or v + h > 16:
            raise ValueError(f"region {name} outside sheet {self.name}")
        self.regions[name] = (u, v, w, h)
        return self.box(name)

    def box(self, name):
        u, v, w, h = self.regions[name]
        t = self.tpu
        return (round(u * t), round(v * t), round((u + w) * t), round((v + h) * t))

    def draw(self):
        return ImageDraw.Draw(self.img)

    # ---- materials ----------------------------------------------------------------------------------------
    def fill_noise(self, name, base, jitter=2, streak=0, alpha=255, vertical=False):
        x0, y0, x1, y1 = self.box(name)
        px = self.img.load()
        lines = (x1 - x0) if vertical else (y1 - y0)
        streaks = [self.rng.randint(-streak, streak) if streak else 0 for _ in range(lines)]
        for y in range(y0, y1):
            for x in range(x0, x1):
                s = streaks[(x - x0) if vertical else (y - y0)]
                j = self.rng.randint(-jitter, jitter) if jitter else 0
                px[x, y] = tuple(max(0, min(255, c + s + j)) for c in base) + (alpha,)

    def gradient(self, name, top, bottom):
        """Multiply a vertical brightness gradient (top/bottom as +/- offsets) into an existing region."""
        x0, y0, x1, y1 = self.box(name)
        px = self.img.load()
        for y in range(y0, y1):
            t = (y - y0) / max(1, (y1 - y0 - 1))
            off = round(top + (bottom - top) * t)
            for x in range(x0, x1):
                r, g, b, a = px[x, y]
                px[x, y] = (max(0, min(255, r + off)), max(0, min(255, g + off)), max(0, min(255, b + off)), a)

    def tex(self, name, x, y):
        """Texel coordinates -> sheet coordinates for a region (region-local texels)."""
        x0, y0, _, _ = self.box(name)
        return x0 + x, y0 + y

    def save(self, path):
        self.img.save(path, optimize=False)


def shade(c, d):
    return tuple(max(0, min(255, v + d)) for v in c[:3]) + ((c[3],) if len(c) > 3 else ())


def screw(d, cx, cy, r=3, base=(120, 124, 130, 255)):
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=shade(base, -40), outline=shade(base, -70))
    d.ellipse([cx - r + 1, cy - r + 1, cx + r - 1, cy + r - 1], fill=base)
    d.line([cx - r + 2, cy + 1, cx + r - 2, cy - 1], fill=shade(base, -80), width=1)
