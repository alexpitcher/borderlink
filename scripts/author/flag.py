"""Decorative flag equipment: a freestanding flagstaff and a wall bracket. Only the metalwork is modelled here; the cloth is drawn live
by RenderDecorFlag from the governing country's Flag definition (the same pattern data the screens use), so one pair of models serves
every country, preset or custom. Units 1/16 block, authored for FACING=NORTH (the cloth is seen from the north)."""
from .model import Model
from .sheet import Sheet

# Cloth geometry shared with the renderer (client/FlagGeometry.java; AssetValidationTest checks it against the models)
POLE = {"cloth_x0": 9.5, "cloth_x1": 32.0, "cloth_y0": 13.6, "cloth_y1": 28.6, "z": 8.0}   # 22.5 x 15 px = 3:2, flying to the east of the pole (model elements may not pass x=32)
WALL = {"cloth_x0": 1.0, "cloth_x1": 15.0, "cloth_y0": 3.2, "cloth_y1": 12.6, "z": 2.4}   # 14 x 9.4 px against the wall (wall on the south side)


def paint(seed=71):
    s = Sheet("flag", seed, size=64)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("cap_top", 9, 0, 3, 3)
    s.region("gold", 12, 0, 2, 2)  # brushed champagne finial (restrained accent, neutral for every country)
    s.fill_noise("steel", (172, 177, 184), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("cap_top", (150, 155, 162), jitter=2, streak=4)
    s.fill_noise("gold", (196, 180, 140), jitter=2, streak=3)
    return s


def model():
    s = paint()
    m = Model("flag", s)
    m.options["note"] = "Flagstaff and wall bracket for decorative national flags; the cloth is drawn from the country's Flag by RenderDecorFlag."
    # freestanding flagstaff: weighted base, tapered pole, halyard cleat, top finial, flying-rod for the cloth
    m.box("pole/base", (4.4, 0.0, 4.4), (11.6, 1.2, 11.6), "graphite", {"up": "cap_top"})
    m.box("pole/collar", (6.4, 1.2, 6.4), (9.6, 2.2, 9.6), "steel")
    m.box("pole/shaft_low", (7.1, 2.2, 7.1), (8.9, 14.0, 8.9), "steel")
    m.box("pole/shaft_high", (7.4, 14.0, 7.4), (8.6, 30.0, 8.6), "steel")            # a flagstaff nearly two blocks tall: cloth well above head height
    m.box("pole/cleat", (8.6, 5.0, 7.7), (9.4, 5.6, 8.3), "graphite")
    m.box("pole/finial", (7.0, 30.0, 7.0), (9.0, 31.2, 9.0), "gold")
    m.box("pole/rod_top", (8.6, 28.0, 7.7), (32.0, 28.8, 8.3), "steel")
    m.box("pole/rod_foot", (8.6, 13.2, 7.7), (9.6, 13.8, 8.3), "steel")
    # taller flagstaff (right-click height, issue #30): the same pole as a stack of blocks. The base keeps its cleat and shaft; a middle
    # piece is a plain shaft; the top piece carries the finial, the flying rod and (drawn live) the cloth. Hidden joints emit no faces.
    m.box("seg_base/shaft_up", (7.4, 14.0, 7.4), (8.6, 16.0, 8.6), "steel", {"up": None})
    m.box("seg_mid/shaft", (7.4, 0.0, 7.4), (8.6, 16.0, 8.6), "steel", {"up": None, "down": None})
    m.box("seg_top/shaft", (7.4, 0.0, 7.4), (8.6, 30.0, 8.6), "steel", {"down": None})
    m.box("seg_top/finial", (7.0, 30.0, 7.0), (9.0, 31.2, 9.0), "gold")
    m.box("seg_top/rod_top", (8.6, 28.0, 7.7), (32.0, 28.8, 8.3), "steel")
    m.box("seg_top/rod_foot", (8.6, 13.2, 7.7), (9.6, 13.8, 8.3), "steel")
    # wall bracket: a plate on the wall (south side), two stand-offs and a hanging rod with end caps
    m.box("wall/plate", (1.0, 11.8, 0.0), (15.0, 13.6, 1.0), "graphite")
    m.box("wall/arm_l", (2.0, 12.2, 1.0), (3.0, 13.2, 2.8), "steel")
    m.box("wall/arm_r", (13.0, 12.2, 1.0), (14.0, 13.2, 2.8), "steel")
    m.box("wall/rod", (0.4, 12.2, 2.0), (15.6, 13.2, 2.8), "steel")
    m.box("wall/cap_l", (0.2, 12.0, 1.8), (0.9, 13.4, 3.0), "gold")
    m.box("wall/cap_r", (15.1, 12.0, 1.8), (15.8, 13.4, 3.0), "gold")
    gui = {"rotation": [20, 205, 0], "translation": [0, -1, 0], "scale": [0.7, 0.7, 0.7]}
    disp = {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    m.options["outputs"] = {"flag_pole": {"include": ["pole/*"], "display": disp}, "flag_pole_base": {"include": ["pole/base", "pole/collar", "pole/shaft_low", "pole/cleat", "seg_base/*"], "display": disp}, "flag_pole_mid": {"include": ["seg_mid/*"], "display": disp}, "flag_pole_top": {"include": ["seg_top/*"], "display": disp}, "flag_wall": {"include": ["wall/*"], "display": disp}}
    return m
