"""Security ceiling light: a slim rectangular terminal luminaire hung flush under the ceiling (units 1/16 block, authored for FACING=NORTH).

Housing x 1..15, z 4..12, y 14..16 (a charcoal mounting flange x 0.5..15.5, z 3.5..12.5 at y 15.6..16 against the ceiling).
The underside has a RECESSED diffuser window whose rectangle (DIFFUSER) is deliberately left EMPTY: the client block-entity renderer draws the
emissive white/red diffuser quad exactly on the plane y = 14.5 inside it. Around it the model has a charcoal rim (window sides visible from
y 14.0 to the plane) and above the plane a dark neutral cavity ceiling at y = 14.8, so an unlit fixture does not look hollow.
The ``security_ceiling_light_item`` output adds a frosted diffuser quad on that plane for the inventory icon only.

Regenerate just this model:  python3 scripts/author/security_light.py   (needs Pillow; from the repo root)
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

# Shared with the renderer: the diffuser quad lies on y = PLANE_Y inside this rectangle (x, z in model units).
PLANE_Y = 14.5
DIFFUSER = {"x0": 2.5, "x1": 13.5, "z0": 5.5, "z1": 10.5, "y": PLANE_Y}


def paint(seed=71):
    s = Sheet("security_ceiling_light", seed, size=128)
    s.region("steel", 0, 0, 14, 4)
    s.region("graphite", 0, 4, 14, 4)
    s.region("cavity", 0, 8, 8, 3)
    s.region("diffuser", 8, 8, 8, 3)
    s.region("clip", 0, 11, 2.5, 1)
    s.fill_noise("steel", (205, 208, 212), jitter=2, streak=1)
    s.gradient("steel", 4, -6)
    s.fill_noise("graphite", (48, 51, 56), jitter=2, streak=1)
    s.fill_noise("cavity", (22, 23, 26), jitter=1)
    s.fill_noise("diffuser", (226, 230, 234), jitter=2, streak=1)
    s.fill_noise("clip", (48, 51, 56), jitter=2)
    d = s.draw()
    x0, y0, x1, y1 = s.box("diffuser")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(188, 193, 199, 255))
    x0, y0, x1, y1 = s.box("clip")
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    d.ellipse([cx - 2, cy - 2, cx + 2, cy + 2], fill=(150, 154, 160, 255), outline=(26, 28, 31, 255))
    d.line([cx - 1, cy + 1, cx + 1, cy - 1], fill=(40, 42, 46, 255))
    return s


def _only(**faces):
    out = {f: None for f in ("north", "east", "south", "west", "up", "down")}
    out.update(faces)
    return out


def model():
    s = paint()
    m = Model("security_ceiling_light", s)
    m.options["note"] = ("Security ceiling light. The diffuser rectangle x 2.5..13.5, z 5.5..10.5 at y 14.5 is intentionally empty; "
                         "the block-entity renderer draws the emissive diffuser there. security_ceiling_light_item adds a static frosted quad for the item icon.")
    m.box("mount/flange", (0.5, 15.6, 3.5), (15.5, 16.0, 12.5), "graphite", _only(north="graphite", south="graphite", east="graphite", west="graphite", down="graphite"))
    m.box("body/upper", (1, 14.8, 4), (15, 15.6, 12), "steel", _only(north="steel", south="steel", east="steel", west="steel", down="cavity"))
    # lower ring around the window, in four strips (corners belong to the north/south strips)
    m.box("body/ring_n", (1, 14.0, 4), (15, 14.8, 5.0), "steel", _only(north="steel", east="steel", west="steel", down="steel"))
    m.box("body/ring_s", (1, 14.0, 11.0), (15, 14.8, 12), "steel", _only(south="steel", east="steel", west="steel", down="steel"))
    m.box("body/ring_w", (1, 14.0, 5.0), (2.0, 14.8, 11.0), "steel", _only(west="steel", down="steel"))
    m.box("body/ring_e", (14.0, 14.0, 5.0), (15, 14.8, 11.0), "steel", _only(east="steel", down="steel"))
    # charcoal 0.5 px lip around the window; its inner faces are the visible window sides
    m.box("rim/n", (2.0, 14.0, 5.0), (14.0, 14.8, 5.5), "graphite", _only(south="graphite", down="graphite"))
    m.box("rim/s", (2.0, 14.0, 10.5), (14.0, 14.8, 11.0), "graphite", _only(north="graphite", down="graphite"))
    m.box("rim/w", (2.0, 14.0, 5.5), (2.5, 14.8, 10.5), "graphite", _only(east="graphite", down="graphite"))
    m.box("rim/e", (13.5, 14.0, 5.5), (14.0, 14.8, 10.5), "graphite", _only(west="graphite", down="graphite"))
    # two clips on each long side (screw heads painted into the clip region)
    for side, z0, z1, face in (("n", 3.7, 4.0, "north"), ("s", 12.0, 12.3, "south")):
        for name, x0, x1 in (("a", 3.0, 5.5), ("b", 10.5, 13.0)):
            m.box(f"clip/{side}{name}", (x0, 14.9, z0), (x1, 15.5, z1), "graphite", _only(**{face: "clip", "up": "graphite", "down": "graphite", "east": "graphite", "west": "graphite"}), fit=(face,))
    m.box("item_only/diffuser", (DIFFUSER["x0"], PLANE_Y, DIFFUSER["z0"]), (DIFFUSER["x1"], PLANE_Y, DIFFUSER["z1"]), "diffuser", _only(down="diffuser"))

    gui = {"rotation": [-30, 225, 0], "translation": [0, -5.5, 0], "scale": [0.85, 0.85, 0.85]}
    disp = {"gui": gui, "ground": {"translation": [0, -4, 0], "scale": [0.55, 0.55, 0.55]},
            "fixed": {"rotation": [-30, 180, 0], "translation": [0, -5, 0], "scale": [0.75, 0.75, 0.75]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    body = ["mount/*", "body/*", "rim/*", "clip/*"]
    m.options["outputs"] = {
        "security_ceiling_light": {"include": body, "display": disp},
        "security_ceiling_light_item": {"include": body + ["item_only/*"], "display": disp},
    }
    return m


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    model().write_bbmodel(os.path.join(root, "assets-src", "blockbench", "security_ceiling_light.bbmodel"), "security_ceiling_light")
    print("wrote assets-src/blockbench/security_ceiling_light.bbmodel")
