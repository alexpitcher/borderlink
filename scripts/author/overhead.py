"""Overhead checkpoint display: a hanging graphite housing with a recessed, dark display glass (the live content is drawn by the
client renderer, exactly like the reader's screen). Units 1/16 block, authored for FACING=NORTH: the screen is on the SOUTH face (opposite to the direction of travel)."""
from .model import Model
from .sheet import Sheet, screw

# Screen geometry shared with the renderer (client/OverheadGeometry.java; checked by AssetValidationTest)
GLASS = {"x0": -7.4, "x1": 23.4, "y0": 4.1, "y1": 14.5, "z": 9.05}   # 22.8 x 8.4 (2.7:1): 1.5x the earlier width, extends 4 units beyond the block on both sides


def paint(seed=61):
    s = Sheet("overhead", seed, size=128)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("cap_top", 12, 0, 3, 3)
    s.region("glass", 0, 5, 8, 4.5)
    s.fill_noise("steel", (172, 177, 184), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    s.fill_noise("cap_top", (150, 155, 162), jitter=2, streak=4)
    d = s.draw()
    x0, y0, x1, y1 = s.box("glass")
    px = s.img.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            lum = 9 + (y - y0) // 7
            diag = ((x - x0) - 2 * (y - y0)) % 96
            if diag < 6:
                lum += 8
            elif diag < 10:
                lum += 3
            px[x, y] = (lum - 2, lum, lum + 7, 255)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(2, 3, 5, 255))
    return s


def model():
    s = paint()
    m = Model("overhead", s)
    m.options["note"] = "Overhead checkpoint display; the display content is drawn by RenderCheckpointDisplay onto head/glass."
    # slim landscape flat-panel sign: a shallow graphite shell (screen on the SOUTH face, like the reader), a narrow bezel and two
    # discreet ceiling brackets. Visible face 14.8 x 5.8 (about 2.6:1), housing 2 deep.
    m.box("head/shell", (-8.0, 3.6, 7.2), (24.0, 15.0, 9.0), "graphite", {"up": "graphite"})
    g = GLASS
    m.box("head/glass", (g["x0"], g["y0"], 8.95), (g["x1"], g["y1"], g["z"]), "glass",
          {"south": "glass", "north": None, "east": None, "west": None, "up": None, "down": None})
    m.box("head/bezel_bottom", (-8.0, 3.6, 9.0), (24.0, 4.1, 9.15), "graphite")
    m.box("head/bezel_top", (-8.0, 14.5, 9.0), (24.0, 15.0, 9.15), "graphite")
    m.box("head/bezel_left", (-8.0, 4.1, 9.0), (-7.4, 14.5, 9.15), "graphite")
    m.box("head/bezel_right", (23.4, 4.1, 9.0), (24.0, 14.5, 9.15), "graphite")
    m.box("head/underlip", (-7.6, 3.4, 7.4), (23.6, 3.6, 8.8), "steel")
    m.box("hang/bracket_l", (1.6, 15.0, 7.6), (3.6, 16.0, 8.6), "steel")
    m.box("hang/bracket_ll", (-5.4, 15.0, 7.6), (-3.4, 16.0, 8.6), "steel")
    m.box("hang/bracket_rr", (19.4, 15.0, 7.6), (21.4, 16.0, 8.6), "steel")
    m.box("hang/bracket_r", (12.4, 15.0, 7.6), (14.4, 16.0, 8.6), "steel")
    gui = {"rotation": [20, 205, 0], "translation": [0, -1, 0], "scale": [0.7, 0.7, 0.7]}
    m.options["outputs"] = {
        "checkpoint_display": {"include": ["hang/*", "head/*"],
                               "display": {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]},
                                           "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}},
    }
    return m
