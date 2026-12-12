"""Passport reader pedestal: graphite plinth, brushed-steel cabinet, scanner deck, tilted recessed display with
camera and indicator, service panel. The live display content is drawn by the client renderer on the glass."""
import math

from .model import Model
from .sheet import Sheet, shade, screw

# Display geometry shared with the renderer (docs/architecture/visual-runtime-contract.md)
TILT = -22.5
PIVOT = (8, 15, 9)
GLASS = {"x0": 2.3, "x1": 13.7, "y0": 16.3, "y1": 22.8, "z": 9.1}


def paint(seed=23):
    s = Sheet("reader", seed)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("lens", 12, 0, 3, 1.3)
    s.region("panel", 0, 5, 8, 6.5)
    s.region("pad", 8, 5, 8, 5.7)
    s.region("lens_side", 8, 11, 3, 1.3)
    s.region("glass", 0, 11.5, 8, 4.5)
    s.region("vent", 8, 12.5, 5, 2)
    s.fill_noise("steel", (172, 177, 184), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    d = s.draw()

    # service panel ---------------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("panel")
    s.fill_noise("panel", (150, 155, 162), jitter=2, streak=3)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(78, 82, 88, 255))
    d.rectangle([x0 + 1, y0 + 1, x1 - 2, y1 - 2], outline=(196, 201, 207, 255))
    for cx, cy in ((x0 + 6, y0 + 6), (x1 - 7, y0 + 6), (x0 + 6, y1 - 7), (x1 - 7, y1 - 7)):
        screw(d, cx, cy, 3, (128, 132, 138, 255))
    for i in range(5):  # vent slits
        yy = y0 + 12 + i * 4
        d.rectangle([x0 + 14, yy, x1 - 15, yy + 1], fill=(40, 43, 48, 255))
        d.line([x0 + 14, yy + 2, x1 - 15, yy + 2], fill=(204, 208, 214, 255))
    d.ellipse([x1 - 24, y1 - 24, x1 - 11, y1 - 11], fill=(96, 100, 106, 255), outline=(60, 64, 70, 255))  # lock
    d.ellipse([x1 - 21, y1 - 21, x1 - 14, y1 - 14], fill=(28, 30, 34, 255))
    d.line([x1 - 17, y1 - 20, x1 - 17, y1 - 15], fill=(150, 154, 160, 255))
    d.rectangle([x0 + 12, y1 - 20, x0 + 30, y1 - 12], fill=(210, 213, 218, 255), outline=(110, 114, 120, 255))  # label plate
    for k in range(3):
        d.line([x0 + 14, y1 - 18 + k * 3, x0 + 28 - k * 4, y1 - 18 + k * 3], fill=(120, 124, 130, 255))

    # scanner pad ----------------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("pad")
    s.fill_noise("pad", (30, 33, 38), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 76, 84, 255))
    d.rectangle([x0 + 2, y0 + 2, x1 - 3, y1 - 3], outline=(38, 96, 112, 255))
    cx, cy = x0 + 14, (y0 + y1) // 2 + 3
    for r, a in ((7, 255), (13, 210), (19, 160)):  # contactless waves
        d.arc([cx - r, cy - r, cx + r, cy + r], -50, 50, fill=(70, 190, 215, a), width=2)
    d.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(70, 190, 215, 255))
    # passport glyph, right of the waves
    px0, py0 = cx + 30, cy - 14
    d.rectangle([px0, py0, px0 + 17, py0 + 24], outline=(190, 200, 208, 255), width=2)
    d.ellipse([px0 + 4, py0 + 5, px0 + 13, py0 + 14], outline=(190, 200, 208, 255))
    d.line([px0 + 4, py0 + 18, px0 + 13, py0 + 18], fill=(190, 200, 208, 255))
    # tiny corner ticks to read as a target area
    for (ax, ay, dx, dy) in ((x0 + 6, y0 + 6, 1, 1), (x1 - 7, y0 + 6, -1, 1), (x0 + 6, y1 - 7, 1, -1), (x1 - 7, y1 - 7, -1, -1)):
        d.line([ax, ay, ax + 8 * dx, ay], fill=(150, 160, 168, 255))
        d.line([ax, ay, ax, ay + 8 * dy], fill=(150, 160, 168, 255))

    # display glass: near-black blue with a faint diagonal reflection ------------------------------------
    x0, y0, x1, y1 = s.box("glass")
    px = s.img.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            lum = 10 + (y - y0) // 6
            diag = ((x - x0) - 2 * (y - y0)) % 90
            if diag < 6:
                lum += 9
            elif diag < 10:
                lum += 4
            px[x, y] = (lum - 2, lum, lum + 8, 255)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(2, 3, 5, 255))

    # camera lens: black housing, ringed glass, blue-violet coating, specular glint ------------------------
    for name in ("lens", "lens_side"):
        x0, y0, x1, y1 = s.box(name)
        d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(14, 15, 18, 255))
        if name == "lens":
            cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
            d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=(40, 44, 52, 255))
            d.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(8, 14, 36, 255))
            d.ellipse([cx - 1, cy - 2, cx + 1, cy], fill=(70, 110, 190, 255))
            d.point([cx - 2, cy - 2], fill=(235, 240, 255, 255))
        else:
            d.line([x0, y0, x1 - 1, y0], fill=(46, 50, 58, 255))

    # vent grille for the head top -------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("vent")
    s.fill_noise("vent", (44, 47, 52), jitter=1)
    for k in range(0, x1 - x0 - 4, 5):
        d.rectangle([x0 + 3 + k, y0 + 3, x0 + 4 + k, y1 - 4], fill=(10, 11, 13, 255))
    return s


def model():
    s = paint()
    m = Model("reader", s)
    R = ("x", TILT, PIVOT)

    # plinth
    m.box("plinth/rubber_foot", (1.5, 0, 2.5), (14.5, 1, 13.5), "rubber")
    m.box("plinth/base", (2, 1, 3), (14, 4, 13), "graphite")
    m.box("plinth/chamfer", (2.5, 4, 3.5), (13.5, 4.7, 12.5), "graphite")
    # cabinet
    m.box("cabinet/body", (3, 4.7, 4), (13, 14, 12), "steel")
    m.box("cabinet/trim_l", (3, 4.7, 12), (4, 14, 12.5), "graphite")
    m.box("cabinet/trim_r", (12, 4.7, 12), (13, 14, 12.5), "graphite")
    m.box("cabinet/panel", (4, 6.5, 12), (12, 13, 12.3), "panel", {"north": None, "east": None, "west": None, "up": None, "down": None, "south": "panel"})
    m.box("cabinet/panel_top_rail", (4, 13, 12), (12, 13.5, 12.3), "graphite")
    # scanner deck
    m.box("deck/slab", (2.5, 14, 3.5), (13.5, 15, 14.5), "graphite")
    m.box("deck/lip", (2.5, 14.4, 14.5), (13.5, 15, 14.7), "steel")
    m.box("deck/pad", (4, 15, 9.8), (12, 15.15, 14.1), "graphite", {"up": "pad"})
    # head (tilted)
    m.box("head/shell", (1, 15, 4), (15, 24.5, 9), "graphite", {"up": "vent"}, rot=R)
    m.box("head/side_l", (0.7, 15.8, 4.6), (1, 23.7, 8.8), "steel", rot=R)
    m.box("head/side_r", (15, 15.8, 4.6), (15.3, 23.7, 8.8), "steel", rot=R)
    m.box("head/bezel_bottom", (1, 15, 9), (15, 16.3, 9.5), "graphite", rot=R)
    m.box("head/bezel_top", (1, 22.8, 9), (15, 24.5, 9.5), "graphite", rot=R)
    m.box("head/bezel_left", (1, 16.3, 9), (2.3, 22.8, 9.5), "graphite", rot=R)
    m.box("head/bezel_right", (13.7, 16.3, 9), (15, 22.8, 9.5), "graphite", rot=R)
    g = GLASS
    m.box("head/glass", (g["x0"], g["y0"], 9), (g["x1"], g["y1"], g["z"]), "glass",
          {"south": "glass", "north": None, "east": None, "west": None, "up": None, "down": None}, rot=R)
    m.box("head/lens_housing", (6.4, 23.0, 9.5), (9.6, 24.3, 10.1), "graphite", {"south": "lens", "up": "steel"}, rot=R)
    m.box("head/status_window", (11.0, 23.45, 9.5), (13.2, 23.95, 9.7), "graphite", rot=R)

    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.5, 0.5, 0.5]}
    m.options["outputs"] = {
        "gate_reader": {"include": ["plinth/*", "cabinet/*", "deck/*", "head/*"],
                        "display": {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
                                    "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}},
    }
    return m
