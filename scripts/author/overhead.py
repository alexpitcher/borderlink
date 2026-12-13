"""Overhead checkpoint display: a hanging graphite housing with a recessed, dark display glass (the live content is drawn by the
client renderer, exactly like the reader's screen). Units 1/16 block, authored for FACING=NORTH: the screen is on the SOUTH face (opposite to the direction of travel)."""
from .model import Model
from .sheet import Sheet, screw

# Screen geometry shared with the renderer (client/OverheadGeometry.java; checked by AssetValidationTest)
GLASS = {"x0": -6.4, "x1": 22.4, "y0": 3.0, "y1": 12.8, "z": 9.05}   # 28.8 x 9.8 inside a 30 x 11 shell: two blocks less a 1-unit gap each side, so signs at a two-block pitch never touch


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
    # Concept A (owner-selected): a flat graphite body 30 x 11 x 1.7 (two blocks wide less a 1-unit gap each side), a narrow steel bezel,
    # an aluminium top rail and two thin stainless rods up to the ceiling (a half-block-ish drop inside the anchor block; the body's
    # underside is 2.2 units above the block floor so a 2-block-high lane clearance is kept).
    m.box("head/shell", (-7.0, 2.4, 7.3), (23.0, 13.4, 9.0), "graphite", {"up": "graphite"})
    g = GLASS
    m.box("head/glass", (g["x0"], g["y0"], 8.95), (g["x1"], g["y1"], g["z"]), "glass",
          {"south": "glass", "north": None, "east": None, "west": None, "up": None, "down": None})
    m.box("head/bezel_bottom", (-7.0, 2.4, 9.0), (23.0, 3.0, 9.15), "steel")
    m.box("head/bezel_top", (-7.0, 12.8, 9.0), (23.0, 13.4, 9.15), "steel")
    m.box("head/bezel_left", (-7.0, 3.0, 9.0), (-6.4, 12.8, 9.15), "steel")
    m.box("head/bezel_right", (22.4, 3.0, 9.0), (23.0, 12.8, 9.15), "steel")
    m.box("head/underlip", (-6.8, 2.2, 7.5), (22.8, 2.4, 8.8), "steel")
    m.box("hang/rail", (-7.0, 13.4, 7.7), (23.0, 14.0, 8.6), "steel")
    m.box("hang/rod_l", (3.6, 14.0, 7.9), (4.4, 16.0, 8.4), "steel")
    m.box("hang/rod_r", (11.6, 14.0, 7.9), (12.4, 16.0, 8.4), "steel")
    gui = {"rotation": [20, 205, 0], "translation": [0, -1, 0], "scale": [0.7, 0.7, 0.7]}
    m.options["outputs"] = {
        "checkpoint_display": {"include": ["hang/*", "head/*"],
                               "display": {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]},
                                           "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}},
    }
    return m
