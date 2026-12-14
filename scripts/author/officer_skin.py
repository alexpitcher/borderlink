#!/usr/bin/env python3
"""Draws the immigration officer's skin: a 64x64 RGBA texture in the classic player-skin UV layout (4 px arms),
for a villager-proportioned humanoid, plus a villager nose box unwrapped at UV origin (24, 0).

Original, procedural and deterministic: no third-party or Mojang textures are used (see
docs/assets/immigration-officer-provenance.md). Regenerate with ``python3 scripts/author/officer_skin.py``.
"""
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "borderlink", "textures", "entity", "immigration_officer.png")

# palette (the teal matches the booth desk's accent)
SKIN, SKIN_HI, SKIN_LO, SKIN_DK = (170, 122, 84), (184, 136, 96), (150, 104, 71), (124, 82, 58)
HAIR, HAIR_HI = (34, 26, 22), (48, 38, 31)
BROW = (40, 29, 24)
EYE_WHITE, IRIS = (238, 238, 232), (70, 50, 38)
NAVY, NAVY_HI, NAVY_LO = (28, 40, 72), (40, 56, 96), (20, 29, 54)
BAND = (74, 98, 146)
BLACK, BLACK_HI = (14, 15, 18), (38, 40, 46)
TEAL, TEAL_LO = (70, 190, 215), (36, 120, 140)
GOLD, GOLD_LO = (222, 184, 78), (160, 124, 40)
WHITE, WHITE_LO = (232, 234, 238), (196, 202, 210)
TIE, TIE_HI = (22, 24, 30), (52, 56, 66)
TROUSER, TROUSER_HI = (34, 37, 46), (46, 50, 62)
GLOVE, GLOVE_LO = (226, 228, 232), (190, 194, 202)

rng = random.Random(20260)


class Canvas:
    def __init__(self):
        self.img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        self.px = self.img.load()

    def fill(self, x, y, w, h, c, jitter=0):
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                j = rng.randint(-jitter, jitter) if jitter else 0
                self.px[xx, yy] = tuple(max(0, min(255, v + j)) for v in c[:3]) + (255,)


class Face:
    """A rectangular face of the sheet; coordinates are face-local (0,0 = its top-left texel)."""

    def __init__(self, cv, x, y, w, h):
        self.cv, self.x, self.y, self.w, self.h = cv, x, y, w, h

    def fill(self, c, jitter=0):
        self.cv.fill(self.x, self.y, self.w, self.h, c, jitter)

    def rect(self, x, y, w, h, c):
        self.cv.fill(self.x + x, self.y + y, w, h, c)

    def dot(self, x, y, c):
        self.cv.fill(self.x + x, self.y + y, 1, 1, c)


def box(cv, x, y, w, h, d):
    """The six faces of a w x h x d box unwrapped with UV origin (x, y), in the standard Minecraft cross layout."""
    return {
        "top": Face(cv, x + d, y, w, d), "bottom": Face(cv, x + d + w, y, w, d),
        "right": Face(cv, x, y + d, d, h), "front": Face(cv, x + d, y + d, w, h),
        "left": Face(cv, x + d + w, y + d, d, h), "back": Face(cv, x + 2 * d + w, y + d, w, h),
    }


def head(cv):
    f = box(cv, 0, 0, 8, 8, 8)
    for face in f.values():
        face.fill(SKIN)
    f["top"].fill(HAIR)
    f["top"].rect(3, 0, 2, 8, HAIR_HI)
    f["bottom"].fill(SKIN_LO)

    fr = f["front"]
    fr.rect(0, 0, 8, 2, HAIR)
    fr.rect(0, 2, 2, 1, HAIR)
    fr.rect(6, 2, 2, 1, HAIR)
    fr.rect(1, 3, 6, 1, BROW)               # one heavy villager brow
    fr.dot(0, 3, SKIN_LO)
    fr.dot(7, 3, SKIN_LO)
    for white, iris in ((1, 2), (6, 5)):    # whites outside, irises toward the nose
        fr.dot(white, 4, EYE_WHITE)
        fr.dot(iris, 4, IRIS)
    fr.rect(1, 5, 2, 1, SKIN_LO)            # eye bags: a tired adult
    fr.rect(5, 5, 2, 1, SKIN_LO)
    fr.rect(2, 7, 4, 1, SKIN_DK)            # mouth line under the nose
    fr.rect(0, 6, 1, 2, SKIN_LO)            # jaw shading
    fr.rect(7, 6, 1, 2, SKIN_LO)

    for name, mirror in (("right", False), ("left", True)):
        s = f[name]
        # columns are counted from the back of the head; the front edge is x=7 (right face) or x=0 (left face)
        def col(c):
            return 7 - c if mirror else c
        for y, hair_cols in ((0, 8), (1, 8), (2, 7), (3, 4), (4, 3), (5, 2)):
            for c in range(hair_cols):
                s.dot(col(c), y, HAIR if (c + y) % 5 else HAIR_HI)
        for c in (4, 5):                    # ear
            s.dot(col(c), 4, SKIN_LO)
            s.dot(col(c), 5, SKIN_LO)
        s.dot(col(5), 4, SKIN_DK)
        s.rect(0, 6, 8, 2, SKIN_LO)         # neck side
    b = f["back"]
    b.rect(0, 0, 8, 5, HAIR)
    b.rect(1, 5, 6, 1, HAIR)
    b.rect(0, 6, 8, 2, SKIN_LO)
    b.rect(3, 0, 2, 5, HAIR_HI)


def nose(cv):
    f = box(cv, 24, 0, 2, 4, 2)
    for face in f.values():
        face.fill(SKIN)
    f["top"].fill(SKIN_HI)
    f["bottom"].fill(SKIN_DK)               # underside is shaded
    for name in ("right", "left"):
        f[name].rect(0, 3, 2, 1, SKIN_LO)
    fr = f["front"]
    fr.rect(0, 0, 2, 1, SKIN_HI)
    fr.rect(0, 3, 2, 1, SKIN_DK)
    f["back"].fill(SKIN_LO)


def cap(cv):
    f = box(cv, 32, 0, 8, 8, 8)
    top = f["top"]
    top.fill(NAVY, 1)
    top.rect(1, 1, 6, 5, NAVY_HI)
    top.rect(2, 2, 4, 3, NAVY)
    top.rect(3, 3, 2, 1, NAVY_LO)
    top.rect(1, 6, 6, 1, BLACK_HI)          # the peak reaches over the front edge
    top.rect(0, 7, 8, 1, BLACK)
    for name in ("right", "left", "back", "front"):
        s = f[name]
        s.rect(0, 0, 8, 1, NAVY)
        s.rect(0, 1, 8, 1, BAND)            # lighter band
        s.rect(0, 2, 8, 1, NAVY_LO)
    fr = f["front"]
    fr.rect(0, 2, 8, 1, BLACK)              # black peak
    fr.rect(1, 2, 6, 1, BLACK_HI)
    fr.rect(3, 0, 2, 2, GOLD)               # badge: gold crest with a teal centre
    fr.dot(3, 0, GOLD_LO)
    fr.dot(3, 1, TEAL_LO)
    fr.dot(4, 1, TEAL)
    for name, edge in (("right", 7), ("left", 0)):
        f[name].dot(edge, 2, BLACK)         # peak wraps round the front edge
    # the underside of the hat layer stays transparent


def torso(cv):
    f = box(cv, 16, 16, 8, 12, 4)
    for face in f.values():
        face.fill(NAVY, 2)
    f["top"].fill(NAVY_LO)
    f["top"].rect(2, 0, 4, 4, WHITE)
    f["bottom"].fill(NAVY_LO)

    fr = f["front"]
    # open V: shirt and tie show between the jacket flaps (the jacket overlay frames them)
    fr.rect(2, 0, 4, 4, WHITE)
    fr.rect(3, 4, 2, 2, WHITE)
    fr.dot(2, 0, WHITE_LO)
    fr.dot(5, 0, WHITE_LO)
    fr.rect(3, 1, 2, 5, TIE)                # dark tie
    fr.rect(3, 0, 2, 1, WHITE_LO)           # collar band
    for y in (1, 3, 5):
        fr.dot(3, y, TIE_HI)
    b = f["back"]
    b.rect(3, 0, 2, 12, NAVY_LO)            # centre back seam
    for name in ("right", "left"):
        f[name].rect(0, 0, 4, 1, NAVY_HI)

    j = box(cv, 16, 32, 8, 12, 4)           # jacket overlay
    jf = j["front"]
    jf.rect(0, 0, 2, 12, NAVY)              # flaps either side of the open V
    jf.rect(6, 0, 2, 12, NAVY)
    jf.rect(2, 6, 4, 6, NAVY)               # closed jacket below the V
    jf.rect(2, 6, 4, 1, NAVY_HI)
    jf.rect(0, 11, 8, 1, NAVY_LO)           # hem
    jf.rect(0, 10, 8, 1, BLACK)             # belt
    jf.rect(3, 10, 2, 1, GOLD)              # brass buckle
    for x in (1, 6):                        # brass buttons
        jf.dot(x, 7, GOLD)
        jf.dot(x, 8, GOLD_LO)
        jf.dot(x, 9, GOLD)
    # lanyard (teal) along the lapel edges, joined below the V and clipped to an id card on the chest
    jf.rect(1, 0, 1, 6, TEAL)
    jf.rect(6, 0, 1, 6, TEAL)
    jf.rect(1, 6, 6, 1, TEAL_LO)
    jf.rect(2, 7, 4, 3, WHITE)
    jf.rect(2, 7, 4, 1, TEAL)
    jf.rect(2, 8, 2, 1, SKIN_LO)            # photo
    jf.rect(4, 8, 2, 1, WHITE_LO)
    jf.rect(2, 9, 4, 1, WHITE_LO)
    jb = j["back"]
    jb.fill(NAVY)
    jb.rect(3, 0, 2, 12, NAVY_LO)
    jb.rect(0, 10, 8, 1, BLACK)
    jb.rect(0, 11, 8, 1, NAVY_LO)
    for name in ("right", "left"):
        j[name].fill(NAVY)
        j[name].rect(0, 10, 4, 1, BLACK)
        j[name].rect(0, 11, 4, 1, NAVY_LO)
    j["top"].fill(NAVY_HI)
    j["bottom"].fill(NAVY_LO)


def arm(cv, ox, oy, sleeve_x, sleeve_y, outer):
    """A 4x12x4 arm at UV (ox, oy) with its sleeve overlay at (sleeve_x, sleeve_y); ``outer`` is the face away from the torso."""
    f = box(cv, ox, oy, 4, 12, 4)
    for face in f.values():
        face.fill(NAVY, 2)
    for name in ("right", "front", "left", "back"):
        f[name].rect(0, 10, 4, 2, GLOVE)    # white gloves
        f[name].rect(0, 11, 4, 1, GLOVE_LO)
    f["top"].fill(NAVY_HI)
    f["bottom"].fill(GLOVE_LO)

    s = box(cv, sleeve_x, sleeve_y, 4, 12, 4)
    for name in ("right", "front", "left", "back"):
        face = s[name]
        face.rect(0, 0, 4, 10, NAVY)
        face.rect(0, 8, 4, 1, GOLD_LO)      # service stripe above the cuff
        face.rect(0, 9, 4, 1, NAVY_LO)
    # epaulette: gold board with a teal stripe, seen from above and on the outer side
    top = s["top"]
    top.fill(GOLD_LO)
    top.rect(1, 0, 2, 4, GOLD)
    top.rect(1, 1, 2, 2, TEAL)
    o = s[outer]
    o.rect(0, 0, 4, 1, GOLD)
    o.rect(0, 1, 4, 1, TEAL)
    o.rect(0, 2, 4, 1, GOLD_LO)
    for name in ("front", "back"):
        s[name].rect(0, 0, 4, 1, GOLD)
        s[name].rect(1, 1, 2, 1, TEAL)


def leg(cv, ox, oy, pant_x, pant_y):
    f = box(cv, ox, oy, 4, 12, 4)
    for face in f.values():
        face.fill(TROUSER, 2)
    for name in ("right", "front", "left", "back"):
        f[name].rect(0, 10, 4, 2, BLACK)    # black shoes
    f["bottom"].fill(BLACK_HI)
    f["front"].rect(0, 11, 4, 1, BLACK_HI)  # toe cap highlight
    p = box(cv, pant_x, pant_y, 4, 12, 4)
    for name in ("right", "front", "left", "back"):
        face = p[name]
        face.rect(0, 0, 4, 10, TROUSER_HI)
        face.rect(0, 0, 4, 1, BLACK)        # waistband
        face.rect(0, 9, 4, 1, TROUSER)      # cuff break over the shoe
    p["front"].rect(1, 1, 1, 8, TROUSER)    # pressed crease
    for name in ("right", "left"):
        p[name].rect(2, 1, 1, 8, NAVY_LO)   # side stripe


def build():
    cv = Canvas()
    head(cv)
    nose(cv)
    cap(cv)
    torso(cv)
    leg(cv, 0, 16, 0, 32)                  # right leg + pants
    leg(cv, 16, 48, 0, 48)                 # left leg + pants
    arm(cv, 40, 16, 40, 32, "right")       # right arm + sleeve
    arm(cv, 32, 48, 48, 48, "left")        # left arm + sleeve
    return cv.img


# The administrator-chosen appearances (BoothSettings.APPEARANCES): the same uniform, a different person. Index 0 is the original officer.
# Each is (skin, skin_hi, skin_lo, skin_dk, hair, hair_hi, brow, iris).
APPEARANCES = [
    None,
    ((228, 184, 150), (240, 198, 166), (206, 162, 128), (176, 132, 102), (156, 110, 60), (178, 130, 76), (120, 82, 44), (58, 96, 140)),
    ((112, 76, 52), (128, 88, 62), (94, 62, 42), (74, 48, 32), (22, 18, 16), (36, 30, 26), (18, 14, 12), (46, 30, 22)),
    ((214, 168, 128), (228, 184, 144), (192, 148, 110), (164, 120, 88), (120, 120, 124), (150, 150, 154), (96, 96, 100), (70, 90, 70)),
    ((196, 148, 108), (210, 162, 120), (176, 128, 92), (146, 102, 72), (96, 34, 26), (122, 48, 36), (70, 26, 20), (64, 46, 34)),
]


def variant(i):
    """Redraw with appearance i's palette (module globals are the palette the drawing functions use)."""
    g = globals()
    saved = {k: g[k] for k in ("SKIN", "SKIN_HI", "SKIN_LO", "SKIN_DK", "HAIR", "HAIR_HI", "BROW", "IRIS")}
    if APPEARANCES[i] is not None:
        for k, v in zip(saved, APPEARANCES[i]):
            g[k] = v
    global rng
    rng = random.Random(20260)
    try:
        return build()
    finally:
        g.update(saved)


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    for i in range(len(APPEARANCES)):
        img = variant(i)
        out = OUT if i == 0 else OUT.replace(".png", "_%d.png" % i)
        img.save(out, optimize=False)
        print("wrote", os.path.relpath(out, ROOT), img.size, img.mode)


if __name__ == "__main__":
    main()
