"""Security beacon: a compact combined red-lens beacon over a speaker grille, wall mounted (units 1/16 block, authored for FACING=NORTH).

FACING=NORTH means the lens and grille face north (towards z=0) and the unit is mounted on a wall at its SOUTH side (z=16).
Housing x 4..12, y 3..13, z 11..15.2 on a charcoal backplate x 3..13, y 2..14, z 15.2..16.

The recessed LENS window rectangle (LENS) is deliberately left EMPTY: the client block-entity renderer draws the emissive red lens quad exactly on
the plane z = LENS["z"] inside it. Around it the model has a charcoal rim (window sides visible from z 11.0 to the plane) and behind the plane a dark
neutral cavity plate at z = 12.4, so an unlit beacon does not look hollow. The ``security_beacon_item`` output adds a static DARK red lens quad on
that plane for the inventory icon only.

The lower GRILLE opening (GRILLE) is recessed to z 11.6 and drawn as four real horizontal slats over a dark back plate. One 1 x 0.6 unit status LED
(static dim green, painted into the texture) sits on the band between the sections at x 10.4..11.4, y 7.7..8.3.

Regenerate just this model:  python3 scripts/author/security_beacon.py   (needs Pillow; from the repo root)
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

# Shared with the renderer: the lens quad lies on z = LENS["z"] inside x0..x1, y0..y1 (model units, FACING=NORTH).
LENS = {"x0": 5.0, "x1": 11.0, "y0": 8.5, "y1": 12.0, "z": 11.6}
GRILLE = {"x0": 5.0, "x1": 11.0, "y0": 4.0, "y1": 7.5, "z": 11.6}
LED = {"x0": 10.4, "x1": 11.4, "y0": 7.7, "y1": 8.3}
SLAT_YS = (4.25, 5.15, 6.05, 6.95)  # 0.5 high, 0.9 pitch
BACK_Z = 12.4  # dark cavity plates behind the lens and grille


def paint(seed=73):
    s = Sheet("security_beacon", seed, size=128)
    s.region("steel", 0, 0, 10, 10)
    s.region("graphite", 0, 10, 10, 4)
    s.region("graphite_light", 0, 14, 7, 2)
    s.region("cavity", 10, 0, 6, 4)
    s.region("led", 10, 4, 1, 1)
    s.region("lens_dark", 10, 5, 6, 4)
    s.fill_noise("steel", (205, 208, 212), jitter=2, streak=1)
    s.gradient("steel", 4, -6)
    s.fill_noise("graphite", (48, 51, 56), jitter=2, streak=1)
    s.fill_noise("graphite_light", (70, 74, 80), jitter=2, streak=1)
    s.fill_noise("cavity", (14, 15, 17), jitter=1)
    s.fill_noise("lens_dark", (96, 17, 20), jitter=2, streak=1)
    s.gradient("lens_dark", 10, -14)
    x0, y0, x1, y1 = s.box("lens_dark")
    d = s.draw()
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(62, 10, 12, 255))
    px = s.img.load()
    for x in range(x0 + 6, x0 + 20):  # a faint, static specular streak so the dark lens reads as glass
        for y in range(y0 + 4, y0 + 7):
            r, g, b, a = px[x, y]
            px[x, y] = (min(255, r + 26), min(255, g + 10), min(255, b + 10), a)
    x0, y0, x1, y1 = s.box("led")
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
    m = Model("security_beacon", s)
    m.options["note"] = ("Security beacon: wall mounted (FACING=NORTH, mounted at z=16). The lens rectangle x 5..11, y 8.5..12 at z 11.6 is intentionally empty; "
                         "the block-entity renderer draws the emissive red lens there. security_beacon_item adds a static dark red lens quad for the item icon. "
                         "The status LED is static, painted dim green.")
    m.box("mount/plate", (3, 2, 15.2), (13, 14, 16), "graphite", _only(north="graphite", east="graphite", west="graphite", up="graphite", down="graphite"))
    m.box("body/core", (4, 3, 12.6), (12, 13, 15.2), "steel", _only(north="steel", east="steel", west="steel", up="steel", down="steel"))
    m.box("body/lip", (3.8, 2.8, 14.8), (12.2, 13.2, 15.2), "graphite", _only(north="graphite", east="graphite", west="graphite", up="graphite", down="graphite"))

    # grey front plate (front face z 11.2), a frame of pieces around the lens rim and the grille opening; inner faces are charcoal reveals
    m.box("front/bottom", (4.25, 3.25, 11.2), (11.75, 4, 12.6), "steel", _only(north="steel", west="steel", east="steel", down="steel", up="graphite"))
    m.box("front/grille_l", (4.25, 4, 11.2), (5, 7.5, 12.6), "steel", _only(north="steel", west="steel", east="graphite"))
    m.box("front/grille_r", (11, 4, 11.2), (11.75, 7.5, 12.6), "steel", _only(north="steel", east="steel", west="graphite"))
    m.box("front/band", (4.25, 7.5, 11.2), (11.75, 8.3, 12.6), "steel", _only(north="steel", west="steel", east="steel", down="graphite"))
    m.box("front/lens_l", (4.25, 8.3, 11.2), (4.5, 12.75, 12.6), "steel", _only(north="steel", west="steel", up="steel"))
    m.box("front/lens_r", (11.5, 8.3, 11.2), (11.75, 12.75, 12.6), "steel", _only(north="steel", east="steel", up="steel"))
    m.box("front/lens_t", (4.5, 12.5, 11.2), (11.5, 12.75, 12.6), "steel", _only(north="steel", up="steel"))

    # charcoal lens rim (0.5 thick, 0.2 at the bottom to leave room for the LED), reaching the housing front at z 11; inner faces are the window sides
    m.box("rim/l", (4.5, 8.3, 11), (5, 12.5, 12.6), "graphite", _only(north="graphite", west="graphite", up="graphite", east="graphite"))
    m.box("rim/r", (11, 8.3, 11), (11.5, 12.5, 12.6), "graphite", _only(north="graphite", east="graphite", up="graphite", west="graphite"))
    m.box("rim/t", (5, 12, 11), (11, 12.5, 12.6), "graphite", _only(north="graphite", up="graphite", down="graphite"))
    m.box("rim/b", (5, 8.3, 11), (11, 8.5, 12.6), "graphite", _only(north="graphite", up="graphite"))
    # dark cavity plate behind the (empty) lens window
    m.box("lens/back", (LENS["x0"], LENS["y0"], BACK_Z), (LENS["x1"], LENS["y1"], 12.6), "cavity", _only(north="cavity"))

    # speaker grille: dark back plate with four slats in front of it
    m.box("grille/back", (GRILLE["x0"], GRILLE["y0"], BACK_Z), (GRILLE["x1"], GRILLE["y1"], 12.6), "cavity", _only(north="cavity"))
    for k, y0 in enumerate(SLAT_YS):
        m.box(f"grille/slat{k}", (GRILLE["x0"], y0, GRILLE["z"]), (GRILLE["x1"], y0 + 0.5, BACK_Z), "graphite_light",
              _only(north="graphite_light", up="graphite_light", down="graphite"))

    m.box("led/lamp", (LED["x0"], LED["y0"], 11.0), (LED["x1"], LED["y1"], 11.2), "led",
          _only(north="led", up="graphite", down="graphite", east="graphite", west="graphite"))
    m.box("item_only/lens", (LENS["x0"], LENS["y0"], LENS["z"]), (LENS["x1"], LENS["y1"], LENS["z"]), "lens_dark", _only(north="lens_dark"))

    gui = {"rotation": [30, 225, 0], "translation": [0, -1, 0], "scale": [0.85, 0.85, 0.85]}
    disp = {"gui": gui, "ground": {"translation": [0, 1, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 180, 0], "scale": [0.8, 0.8, 0.8]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    body = ["mount/*", "body/*", "front/*", "rim/*", "lens/*", "grille/*", "led/*"]
    m.options["outputs"] = {
        "security_beacon": {"include": body, "display": disp},
        "security_beacon_item": {"include": body + ["item_only/*"], "display": disp},
    }
    return m


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    model().write_bbmodel(os.path.join(root, "assets-src", "blockbench", "security_beacon.bbmodel"), "security_beacon")
    print("wrote assets-src/blockbench/security_beacon.bbmodel")
