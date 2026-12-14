"""Security sounder: a compact industrial rectangular sounder, wall mounted (units 1/16 block, authored for FACING=NORTH).

FACING=NORTH means the speaker grille faces north (towards z=0) and the unit is mounted on a wall at its SOUTH side (z=16).
Housing x 3..13, y 4..12, z 12..16 on a backplate x 2..14, y 3..13, z 15.2..16; the dark speaker grille is recessed 0.6 into the north face
(opening x 4.5..11.5, y 5.5..10.5, grille surface at z 12.6) and drawn as five real horizontal slats; one 1 x 1 unit status LED
(static dim green, painted into the texture) sits at x 11..12, y 10.8..11.8 on the north face.

Regenerate just this model:  python3 scripts/author/security_sounder.py   (needs Pillow; from the repo root)
"""
import os
import sys

if __package__ in (None, ""):
    sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    from author.model import Model
    from author.sheet import Sheet
else:
    from .model import Model
    from .sheet import Sheet

GRILLE = {"x0": 4.5, "x1": 11.5, "y0": 5.5, "y1": 10.5, "z": 12.6}
LED = {"x0": 11.0, "x1": 12.0, "y0": 10.8, "y1": 11.8}


def paint(seed=72):
    s = Sheet("security_sounder", seed, size=128)
    s.region("steel", 0, 0, 10, 8)
    s.region("graphite", 0, 8, 10, 4)
    s.region("graphite_light", 0, 12, 7, 2)
    s.region("cavity", 10, 0, 6, 4)
    s.region("led", 10, 4, 1, 1)
    s.fill_noise("steel", (205, 208, 212), jitter=2, streak=1)
    s.gradient("steel", 4, -6)
    s.fill_noise("graphite", (48, 51, 56), jitter=2, streak=1)
    s.fill_noise("graphite_light", (70, 74, 80), jitter=2, streak=1)
    s.fill_noise("cavity", (14, 15, 17), jitter=1)
    x0, y0, x1, y1 = s.box("led")
    px = s.img.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            edge = x in (x0, x1 - 1) or y in (y0, y1 - 1)
            px[x, y] = (18, 44, 26, 255) if edge else (38, 128, 62, 255)
    return s


def _only(**faces):
    out = {f: None for f in ("north", "east", "south", "west", "up", "down")}
    out.update(faces)
    return out


def model():
    s = paint()
    m = Model("security_sounder", s)
    m.options["note"] = "Security sounder: wall mounted, grille on the north face (FACING=NORTH), mounted at z=16; the status LED is static, painted dim green."
    m.box("mount/plate", (2, 3, 15.2), (14, 13, 16), "graphite", _only(north="graphite", east="graphite", west="graphite", up="graphite", down="graphite"))
    # grey housing behind a 0.5 charcoal front bezel, both a four-piece frame around the opening
    frame = (("top", (3, 10.5), (13, 12)), ("bottom", (3, 4), (13, 5.5)), ("left", (3, 5.5), (4.5, 10.5)), ("right", (11.5, 5.5), (13, 10.5)))
    for name, f, t in frame:
        outer = {k: None for k in ("north", "east", "south", "west", "up", "down")}
        inner_dir = {"top": "down", "bottom": "up", "left": "east", "right": "west"}[name]
        outer_dirs = {"top": ("up", "east", "west"), "bottom": ("down", "east", "west"), "left": ("west",), "right": ("east",)}[name]
        for d in outer_dirs:
            outer[d] = "steel"
        outer[inner_dir] = "graphite"
        m.box(f"body/{name}", (f[0], f[1], 12.5), (t[0], t[1], 15.2), "steel", outer)
        bez = {k: None for k in outer}
        bez["north"] = "graphite"
        for d in outer_dirs:
            bez[d] = "graphite"
        bez[inner_dir] = "graphite"
        m.box(f"bezel/{name}", (f[0], f[1], 12.0), (t[0], t[1], 12.5), "graphite", bez)
    m.box("grille/back", (GRILLE["x0"], GRILLE["y0"], 13.0), (GRILLE["x1"], GRILLE["y1"], 15.2), "cavity", _only(north="cavity"))
    for k in range(5):
        y0 = 5.75 + k
        m.box(f"grille/slat{k}", (GRILLE["x0"], y0, GRILLE["z"]), (GRILLE["x1"], y0 + 0.5, 13.0), "graphite_light",
              _only(north="graphite_light", up="graphite_light", down="graphite"))
    m.box("led/lamp", (LED["x0"], LED["y0"], 11.85), (LED["x1"], LED["y1"], 12.0), "led",
          _only(north="led", up="graphite", down="graphite", east="graphite", west="graphite"))

    gui = {"rotation": [30, 225, 0], "translation": [0, -1, 0], "scale": [0.85, 0.85, 0.85]}
    disp = {"gui": gui, "ground": {"translation": [0, 1, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 180, 0], "scale": [0.8, 0.8, 0.8]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    m.options["outputs"] = {"security_sounder": {"include": ["mount/*", "body/*", "bezel/*", "grille/*", "led/*"], "display": disp}}
    return m


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    model().write_bbmodel(os.path.join(root, "assets-src", "blockbench", "security_sounder.bbmodel"), "security_sounder")
    print("wrote assets-src/blockbench/security_sounder.bbmodel")
