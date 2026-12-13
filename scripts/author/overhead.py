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


SPANS = (1, 2, 3)   # columns the panel spans: 1 compact, 2 (default, the original sign) a single lane, 3 a wide lane (two doors and the reader)


def glass(span):
    """Glass rectangle for a panel spanning ``span`` blocks, centred on its anchor block (the 2-span values equal GLASS)."""
    half = 8 * span - 1.0 - 0.6
    return {"x0": 8 - half, "x1": 8 + half, "y0": GLASS["y0"], "y1": GLASS["y1"], "z": GLASS["z"]}


def _panel(m, span, prefix):
    h = 8 * span - 1.0                         # body half width: two blocks wide less a 1-unit gap each side for span 2
    x0, x1 = 8 - h, 8 + h
    g = glass(span)
    m.box(prefix + "head/shell", (x0, 2.4, 7.3), (x1, 13.4, 9.0), "graphite", {"up": "graphite"})
    m.box(prefix + "head/glass", (g["x0"], g["y0"], 8.95), (g["x1"], g["y1"], g["z"]), "glass",
          {"south": "glass", "north": None, "east": None, "west": None, "up": None, "down": None})
    m.box(prefix + "head/bezel_bottom", (x0, 2.4, 9.0), (x1, 3.0, 9.15), "steel")
    m.box(prefix + "head/bezel_top", (x0, 12.8, 9.0), (x1, 13.4, 9.15), "steel")
    m.box(prefix + "head/bezel_left", (x0, 3.0, 9.0), (g["x0"], 12.8, 9.15), "steel")
    m.box(prefix + "head/bezel_right", (g["x1"], 3.0, 9.0), (x1, 12.8, 9.15), "steel")
    m.box(prefix + "head/underlip", (x0 + 0.2, 2.2, 7.5), (x1 - 0.2, 2.4, 8.8), "steel")
    m.box(prefix + "hang/rail", (x0, 13.4, 7.7), (x1, 14.0, 8.6), "steel")
    m.box(prefix + "hang/rod_l", (3.6, 14.0, 7.9), (4.4, 16.0, 8.4), "steel")
    m.box(prefix + "hang/rod_r", (11.6, 14.0, 7.9), (12.4, 16.0, 8.4), "steel")


def model():
    s = paint()
    m = Model("overhead", s)
    m.options["note"] = "Overhead checkpoint display in three widths (1, 2, 3 columns); the display content is drawn by RenderCheckpointDisplay onto head/glass."
    # Concept A (owner-selected): a flat graphite body (two blocks wide less a 1-unit gap each side for the default width), a narrow steel
    # bezel, an aluminium top rail and two thin stainless rods up to the ceiling. The 1- and 3-column variants keep every proportion and
    # only change the width, so a sign can match the lane it serves (1 door + reader = 2 columns, 2 doors + reader = 3 columns).
    for span, prefix in ((1, "s1/"), (2, ""), (3, "s3/")):
        _panel(m, span, prefix)
    gui = {"rotation": [20, 205, 0], "translation": [0, -1, 0], "scale": [0.7, 0.7, 0.7]}
    disp = {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    m.options["outputs"] = {
        "checkpoint_display": {"include": ["hang/*", "head/*"], "display": disp},
        "checkpoint_display_1": {"include": ["s1/*"], "display": disp},
        "checkpoint_display_3": {"include": ["s3/*"], "display": disp},
    }
    return m
