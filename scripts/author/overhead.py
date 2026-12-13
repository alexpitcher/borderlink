"""Overhead checkpoint display: a hanging graphite housing with a recessed, dark display glass (the live content is drawn by the
client renderer, exactly like the reader's screen). Units 1/16 block, authored for FACING=NORTH: the screen is on the SOUTH face (opposite to the direction of travel)."""
from .model import Model
from .sheet import Sheet, screw

# Screen geometry shared with the renderer (client/OverheadGeometry.java; checked by AssetValidationTest)
GLASS = {"x0": 1.6, "x1": 14.4, "y0": 2.6, "y1": 11.4, "z": 10.1}


def paint(seed=61):
    s = Sheet("overhead", seed, size=128)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("cap_top", 12, 0, 3, 3)
    s.region("glass", 0, 5, 8, 4.5)
    s.region("vent", 8, 5, 5, 2)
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
    x0, y0, x1, y1 = s.box("vent")
    s.fill_noise("vent", (44, 47, 52), jitter=1)
    for k in range(0, x1 - x0 - 4, 5):
        d.rectangle([x0 + 3 + k, y0 + 3, x0 + 4 + k, y1 - 4], fill=(10, 11, 13, 255))
    return s


def model():
    s = paint()
    m = Model("overhead", s)
    m.options["note"] = "Overhead checkpoint display; the display content is drawn by RenderCheckpointDisplay onto head/glass."
    # hanger rods and ceiling plate (hang under a ceiling block)
    m.box("hang/canopy", (0.0, 15.0, 3.6), (16.0, 16, 11.4), "graphite")   # full-width ceiling rail: reads as fixed to the soffit
    m.box("hang/plate", (1.6, 14.4, 5.0), (14.4, 15.0, 10.4), "steel")
    m.box("hang/rod_l", (3.6, 13.0, 6.9), (4.6, 14.4, 7.9), "steel")
    m.box("hang/rod_r", (11.4, 13.0, 6.9), (12.4, 14.4, 7.9), "steel")
    # housing (screen on the SOUTH face, like the reader: the display faces the lane's approach, opposite to the direction of travel)
    m.box("head/shell", (0.5, 1.0, 4.8), (15.5, 13.0, 10.0), "graphite", {"up": "vent"})
    m.box("head/rear_panel", (1.5, 2.0, 4.65), (14.5, 12.0, 4.8), "steel")
    m.box("head/bezel_bottom", (0.5, 1.0, 10.0), (15.5, 2.6, 11.1), "graphite")
    m.box("head/bezel_top", (0.5, 11.4, 10.0), (15.5, 13.0, 11.1), "graphite")
    m.box("head/bezel_left", (0.5, 2.6, 10.0), (1.6, 11.4, 11.1), "graphite")
    m.box("head/bezel_right", (14.4, 2.6, 10.0), (15.5, 11.4, 11.1), "graphite")
    g = GLASS
    m.box("head/glass", (g["x0"], g["y0"], 10.0), (g["x1"], g["y1"], g["z"]), "glass",
          {"south": "glass", "north": None, "east": None, "west": None, "up": None, "down": None})
    m.box("head/steel_lip", (0.3, 0.5, 4.6), (15.7, 1.0, 11.2), "steel", {"up": "cap_top"})
    m.box("head/foot_l", (2.0, 0.2, 6.0), (4.0, 0.5, 9.0), "rubber")
    m.box("head/foot_r", (12.0, 0.2, 6.0), (14.0, 0.5, 9.0), "rubber")
    gui = {"rotation": [20, 205, 0], "translation": [0, -1, 0], "scale": [0.7, 0.7, 0.7]}
    m.options["outputs"] = {
        "checkpoint_display": {"include": ["hang/*", "head/*"],
                               "display": {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]},
                                           "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}},
    }
    return m
