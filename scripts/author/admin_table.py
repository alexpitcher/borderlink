"""Country Administration table: a steel console with a lit territory-map deck and a rack of status lights.

Same materials and construction language as the gate, reader and kiosk (brushed steel over graphite, rubber feet, screws),
so the whole checkpoint family reads as one product line. The map on the deck is language-neutral: three territories in
different colours, a coordinate grid, a rail line and a cursor. No text.
"""
from .model import Model
from .sheet import Sheet, shade, screw


def paint(seed=53):
    s = Sheet("admin_table", seed)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("map", 0, 5, 8, 8)
    s.region("panel", 8, 5, 8, 3)
    s.region("vent", 8, 8, 4, 3)
    s.region("lights", 8, 11, 8, 2.5)
    s.fill_noise("steel", (170, 175, 182), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    d = s.draw()

    # --- the map deck (64 x 64 texels) ---------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("map")
    s.fill_noise("map", (10, 17, 28), jitter=1)
    for g in range(x0 + 8, x1, 8):
        d.line([g, y0, g, y1 - 1], fill=(24, 44, 68, 255))
    for g in range(y0 + 8, y1, 8):
        d.line([x0, g, x1 - 1, g], fill=(24, 44, 68, 255))
    def territory(ax, ay, bx, by, fill, edge):
        d.rectangle([x0 + ax, y0 + ay, x0 + bx, y0 + by], fill=fill, outline=edge)
    territory(6, 6, 30, 28, (28, 92, 130, 255), (120, 200, 235, 255))
    territory(34, 18, 56, 40, (126, 92, 34, 255), (240, 200, 100, 255))
    territory(10, 34, 26, 56, (116, 42, 60, 255), (235, 120, 140, 255))
    # a railway running across all three, with two stops
    d.line([x0 + 4, y0 + 46, x0 + 22, y0 + 46, x0 + 34, y0 + 30, x0 + 60, y0 + 30], fill=(229, 72, 77, 255), width=2)
    for sx, sy in ((x0 + 22, y0 + 46), (x0 + 46, y0 + 30)):
        d.ellipse([sx - 3, sy - 3, sx + 3, sy + 3], fill=(250, 250, 250, 255), outline=(30, 30, 30, 255))
    # cursor cross
    cx, cy = x0 + 44, y0 + 50
    d.line([cx - 4, cy, cx + 4, cy], fill=(255, 255, 255, 255))
    d.line([cx, cy - 4, cx, cy + 4], fill=(255, 255, 255, 255))
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 190, 215, 255))

    # --- front panel: recessed, with a row of buttons ----------------------------------------------------
    x0, y0, x1, y1 = s.box("panel")
    s.fill_noise("panel", (150, 155, 162), jitter=2, streak=3)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(78, 82, 88, 255))
    d.rectangle([x0 + 1, y0 + 1, x1 - 2, y1 - 2], outline=(196, 201, 207, 255))
    d.rectangle([x0 + 8, y0 + 6, x1 - 9, y1 - 7], fill=(24, 27, 32, 255), outline=(64, 68, 74, 255))
    for k in range(6):
        bx = x0 + 14 + k * 14
        d.rounded_rectangle([bx, y0 + 10, bx + 8, y0 + 18], radius=2, fill=(54, 60, 68, 255), outline=(110, 118, 128, 255))
        d.point([bx + 4, y0 + 14], fill=(70, 235, 120, 255) if k in (0, 1, 3) else (255, 190, 70, 255))
    for cx, cy in ((x0 + 5, y0 + 5), (x1 - 6, y0 + 5), (x0 + 5, y1 - 6), (x1 - 6, y1 - 6)):
        screw(d, cx, cy, 2, (128, 132, 138, 255))

    # --- side vents ---------------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("vent")
    s.fill_noise("vent", (88, 92, 98), jitter=2, streak=2)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(52, 55, 60, 255))
    for k in range(6):
        yy = y0 + 3 + k * 4
        d.rectangle([x0 + 3, yy, x1 - 4, yy + 1], fill=(14, 15, 18, 255))
        d.line([x0 + 3, yy + 2, x1 - 4, yy + 2], fill=(150, 156, 164, 255))

    # --- rack status lights --------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("lights")
    s.fill_noise("lights", (30, 33, 38), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 74, 82, 255))
    colours = [(70, 235, 120), (70, 235, 120), (255, 190, 70), (70, 190, 215), (70, 235, 120), (229, 72, 77)]
    for k, c in enumerate(colours):
        lx = x0 + 6 + k * 10
        d.rectangle([lx, y0 + 5, lx + 5, y0 + 10], fill=shade(c, -110) + (255,), outline=(8, 9, 11, 255))
        d.rectangle([lx + 1, y0 + 6, lx + 4, y0 + 9], fill=c + (255,))
        d.point([lx + 1, y0 + 6], fill=(255, 255, 255, 255))
    return s


def model():
    s = paint()
    m = Model("admin_table", s)
    none = {"north": None, "east": None, "west": None, "up": None, "down": None}
    m.box("plinth/rubber_foot", (1, 0, 1), (15, 1, 15), "rubber")
    m.box("plinth/base", (1.5, 1, 1.5), (14.5, 4, 14.5), "graphite")
    m.box("body/cabinet", (0.5, 4, 1), (15.5, 10, 15), "steel")
    m.box("body/panel", (2, 5, 15), (14, 8, 15.3), "panel", dict(none, south="panel"))
    m.box("body/vent_l", (0.2, 5, 4), (0.5, 9, 12), "vent", dict(none, west="vent"))
    m.box("body/vent_r", (15.5, 5, 4), (15.8, 9, 12), "vent", dict(none, east="vent"))
    m.box("deck/bezel", (0, 10, 0.5), (16, 11.5, 15.5), "graphite")
    m.box("deck/screen", (1.5, 11.5, 3, ), (14.5, 11.7, 14.5), "map", dict(none, up="map"))
    m.box("rear/rack", (1, 11.5, 0.5), (15, 15, 3), "graphite", {"south": "lights"})
    gui = {"rotation": [30, 225, 0], "translation": [0, -1.5, 0], "scale": [0.55, 0.55, 0.55]}
    m.options["outputs"] = {
        "country_admin": {"include": ["plinth/*", "body/*", "deck/*", "rear/*"],
                          "display": {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
                                      "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}},
    }
    return m
