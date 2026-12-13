"""Border Management System workstation: a steel terminal cabinet with a desk top, keyboard and a monitor.

Same materials and construction language as the gate, reader, kiosk and administration table (brushed steel over graphite,
rubber feet, screws, status lights), so the checkpoint family reads as one product line. The monitor shows a language-neutral
dashboard (a bar chart of cleared/refused/other attempts, register rows and a trend line); no text.
"""
from .model import Model
from .sheet import Sheet, shade, screw


def paint(seed=71):
    s = Sheet("bms", seed)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("screen", 0, 5, 8, 6)
    s.region("keys", 8, 5, 8, 3)
    s.region("vent", 8, 8, 4, 3)
    s.region("drive", 12, 8, 4, 3)
    s.region("lights", 0, 11, 8, 2.5)
    s.fill_noise("steel", (170, 175, 182), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    d = s.draw()

    # --- monitor: 64 x 48 texels ---------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("screen")
    s.fill_noise("screen", (9, 16, 27), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y0 + 5], fill=(22, 44, 70, 255))                      # title bar
    for k in range(3):
        d.ellipse([x0 + 3 + k * 6, y0 + 1, x0 + 6 + k * 6, y0 + 4], fill=((229, 72, 77), (255, 190, 70), (70, 235, 120))[k] + (255,))
    # bar chart (left): cleared / refused / other per day
    base = y0 + 36
    bars = [(14, 4, 2), (20, 6, 3), (11, 3, 5), (22, 8, 2), (17, 2, 1), (25, 5, 4)]
    for i, (c, r, o) in enumerate(bars):
        bx = x0 + 4 + i * 6
        d.rectangle([bx, base - c, bx + 1, base], fill=(70, 235, 120, 255))
        d.rectangle([bx + 2, base - r, bx + 3, base], fill=(229, 72, 77, 255))
        d.rectangle([bx + 4, base - o, bx + 4, base], fill=(255, 190, 70, 255))
    d.line([x0 + 2, base + 1, x0 + 40, base + 1], fill=(70, 100, 130, 255))
    # register rows (right)
    for k in range(7):
        ry = y0 + 9 + k * 5
        d.rectangle([x0 + 42, ry, x1 - 3, ry + 3], fill=(18, 32, 52, 255), outline=(40, 70, 104, 255))
        d.rectangle([x0 + 43, ry + 1, x0 + 45, ry + 2], fill=((70, 235, 120), (229, 72, 77), (70, 235, 120), (255, 190, 70))[k % 4] + (255,))
        d.line([x0 + 47, ry + 1, x1 - 6 - (k * 3) % 7, ry + 1], fill=(120, 150, 185, 255))
        d.line([x0 + 47, ry + 2, x1 - 10 - (k * 5) % 6, ry + 2], fill=(70, 100, 130, 255))
    # trend line
    pts = [(x0 + 4, y0 + 20), (x0 + 12, y0 + 16), (x0 + 20, y0 + 18), (x0 + 28, y0 + 11), (x0 + 38, y0 + 13)]
    d.line(pts, fill=(70, 190, 215, 255), width=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 190, 215, 255))

    # --- keyboard: 64 x 24 texels -------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("keys")
    s.fill_noise("keys", (30, 33, 38), jitter=1)
    for row in range(4):
        for col in range(14):
            kx, ky = x0 + 3 + col * 4, y0 + 3 + row * 4
            d.rectangle([kx, ky, kx + 2, ky + 2], fill=(150, 155, 162, 255), outline=(78, 82, 88, 255))
    d.rectangle([x0 + 14, y0 + 19, x1 - 15, y0 + 21], fill=(150, 155, 162, 255), outline=(78, 82, 88, 255))   # space bar
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 74, 82, 255))

    # --- vents --------------------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("vent")
    s.fill_noise("vent", (88, 92, 98), jitter=2, streak=2)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(52, 55, 60, 255))
    for k in range(6):
        yy = y0 + 3 + k * 4
        d.rectangle([x0 + 3, yy, x1 - 4, yy + 1], fill=(14, 15, 18, 255))
        d.line([x0 + 3, yy + 2, x1 - 4, yy + 2], fill=(150, 156, 164, 255))

    # --- card/drive slot ----------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("drive")
    s.fill_noise("drive", (150, 155, 162), jitter=2, streak=3)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(78, 82, 88, 255))
    d.rectangle([x0 + 4, y0 + 9, x1 - 5, y0 + 13], fill=(10, 11, 14, 255), outline=(60, 64, 70, 255))
    d.rectangle([x0 + 6, y0 + 16, x0 + 9, y0 + 18], fill=(70, 235, 120, 255))
    screw(d, x0 + 4, y0 + 4, 2, (128, 132, 138, 255))
    screw(d, x1 - 5, y0 + 4, 2, (128, 132, 138, 255))

    # --- status lights ------------------------------------------------------------------------------------
    x0, y0, x1, y1 = s.box("lights")
    s.fill_noise("lights", (30, 33, 38), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 74, 82, 255))
    colours = [(70, 235, 120), (70, 235, 120), (70, 190, 215), (255, 190, 70), (70, 235, 120), (229, 72, 77)]
    for k, c in enumerate(colours):
        lx = x0 + 6 + k * 9
        d.rectangle([lx, y0 + 5, lx + 5, y0 + 10], fill=shade(c, -110) + (255,), outline=(8, 9, 11, 255))
        d.rectangle([lx + 1, y0 + 6, lx + 4, y0 + 9], fill=c + (255,))
        d.point([lx + 1, y0 + 6], fill=(255, 255, 255, 255))
    return s


def model():
    s = paint()
    m = Model("bms", s)
    none = {"north": None, "east": None, "west": None, "up": None, "down": None}
    m.box("plinth/rubber_foot", (1, 0, 1), (15, 1, 15), "rubber")
    m.box("body/cabinet", (1, 1, 2), (15, 8, 14), "steel")
    m.box("body/drive", (3, 3, 14), (8, 6, 14.3), "drive", dict(none, south="drive"))
    m.box("body/lights", (9, 3, 14), (14, 5.5, 14.3), "lights", dict(none, south="lights"))
    m.box("body/vent_l", (0.7, 2, 4), (1, 7, 12), "vent", dict(none, west="vent"))
    m.box("body/vent_r", (15, 2, 4), (15.3, 7, 12), "vent", dict(none, east="vent"))
    m.box("desk/top", (0.5, 8, 1), (15.5, 9, 15), "graphite")
    m.box("desk/keyboard", (3, 9, 10), (13, 9.8, 14), "keys", dict(none, up="keys"))
    m.box("desk/mouse", (13.6, 9, 10.5), (14.8, 9.6, 12.5), "graphite")
    m.box("monitor/stand", (7, 9, 4), (9, 12, 6), "graphite")
    m.box("monitor/foot", (5, 9, 3.5), (11, 9.6, 6.5), "graphite")
    m.box("monitor/bezel", (1.5, 11, 5), (14.5, 16, 7), "graphite")
    m.box("monitor/screen", (2.2, 11.7, 7), (13.8, 15.3, 7.2), "screen", dict(none, south="screen"))
    gui = {"rotation": [30, 225, 0], "translation": [0, -1.5, 0], "scale": [0.55, 0.55, 0.55]}
    m.options["outputs"] = {
        "bms": {"include": ["plinth/*", "body/*", "desk/*", "monitor/*"],
                "display": {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
                            "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}},
    }
    return m
