"""Passport kiosk: the reader's materials in a taller, wider cabinet with a touchscreen, document slot and camera."""
from .model import Model
from .sheet import Sheet, shade, screw

TILT = -22.5
PIVOT = (8, 16, 11)


def paint(seed=37):
    s = Sheet("kiosk", seed)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("lens", 12, 0, 3, 1.3)
    s.region("screen", 0, 5, 8, 5.4)
    s.region("slot", 8, 5, 6, 1.5)
    s.region("panel", 0, 10.5, 8, 5.5)
    s.region("printer", 8, 6.5, 6, 1.2)
    s.fill_noise("steel", (172, 177, 184), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    d = s.draw()

    # touchscreen UI (no text: language-neutral glyphs; live text is out of scope for the static kiosk model)
    x0, y0, x1, y1 = s.box("screen")
    s.fill_noise("screen", (10, 14, 24), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y0 + 6], fill=(18, 36, 52, 255))
    d.rectangle([x0, y0 + 6, x1 - 1, y0 + 6], fill=(70, 190, 215, 255))
    for k in range(3):
        d.ellipse([x1 - 9 - k * 7, y0 + 2, x1 - 5 - k * 7, y0 + 4], fill=(120, 150, 170, 255))
    # passport booklet glyph
    bx, by = x0 + 8, y0 + 14
    d.rectangle([bx, by, bx + 22, by + 30], fill=(28, 52, 110, 255), outline=(190, 200, 210, 255), width=2)
    d.ellipse([bx + 6, by + 6, bx + 16, by + 16], outline=(220, 190, 80, 255), width=2)
    d.line([bx + 5, by + 23, bx + 17, by + 23], fill=(220, 190, 80, 255), width=2)
    # entry rows
    for k in range(2):
        yy = y0 + 12 + k * 9
        d.rounded_rectangle([x0 + 36, yy, x1 - 6, yy + 6], radius=2, fill=(30, 46, 64, 255), outline=(74, 98, 120, 255))
        d.rectangle([x0 + 39, yy + 2, x0 + 39 + 10 + (k * 9) % 14, yy + 4], fill=(150, 175, 195, 255))
    # confirm button (green check)
    d.rounded_rectangle([x0 + 36, y1 - 12, x1 - 6, y1 - 3], radius=3, fill=(14, 70, 40, 255), outline=(70, 235, 120, 255))
    d.line([x0 + 44, y1 - 7, x0 + 47, y1 - 5, x0 + 54, y1 - 10], fill=(70, 235, 120, 255), width=2)

    # document slot: dark mouth with a lit amber lip
    x0, y0, x1, y1 = s.box("slot")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(8, 9, 11, 255), outline=(70, 74, 82, 255))
    d.rectangle([x0 + 3, y0 + 4, x1 - 4, y0 + 7], fill=(0, 0, 0, 255))
    d.line([x0 + 3, y1 - 3, x1 - 4, y1 - 3], fill=(255, 190, 70, 255), width=1)

    x0, y0, x1, y1 = s.box("printer")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(20, 22, 26, 255), outline=(66, 70, 78, 255))
    d.rectangle([x0 + 4, y0 + 3, x1 - 5, y0 + 5], fill=(2, 2, 3, 255))

    x0, y0, x1, y1 = s.box("panel")
    s.fill_noise("panel", (150, 155, 162), jitter=2, streak=3)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(78, 82, 88, 255))
    d.rectangle([x0 + 1, y0 + 1, x1 - 2, y1 - 2], outline=(196, 201, 207, 255))
    for cx, cy in ((x0 + 6, y0 + 6), (x1 - 7, y0 + 6), (x0 + 6, y1 - 7), (x1 - 7, y1 - 7)):
        screw(d, cx, cy, 3, (128, 132, 138, 255))
    for i in range(6):
        yy = y0 + 12 + i * 4
        d.rectangle([x0 + 14, yy, x1 - 15, yy + 1], fill=(40, 43, 48, 255))
        d.line([x0 + 14, yy + 2, x1 - 15, yy + 2], fill=(204, 208, 214, 255))

    x0, y0, x1, y1 = s.box("lens")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(14, 15, 18, 255))
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=(40, 44, 52, 255))
    d.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(8, 14, 36, 255))
    d.ellipse([cx - 1, cy - 2, cx + 1, cy], fill=(70, 110, 190, 255))
    d.point([cx - 2, cy - 2], fill=(235, 240, 255, 255))
    return s


def model():
    s = paint()
    m = Model("kiosk", s)
    R = ("x", TILT, PIVOT)
    none = {"north": None, "east": None, "west": None, "up": None, "down": None}
    m.box("plinth/rubber_foot", (1, 0, 2), (15, 1, 14), "rubber")
    m.box("plinth/base", (1.5, 1, 2.5), (14.5, 4, 13.5), "graphite")
    m.box("plinth/chamfer", (2, 4, 3), (14, 4.7, 13), "graphite")
    m.box("cabinet/body", (2.5, 4.7, 4), (13.5, 16, 12.5), "steel")
    m.box("cabinet/trim_l", (2.5, 4.7, 12.5), (3.5, 16, 13), "graphite")
    m.box("cabinet/trim_r", (12.5, 4.7, 12.5), (13.5, 16, 13), "graphite")
    m.box("cabinet/panel", (3.5, 5.5, 12.5), (12.5, 10.5, 12.8), "panel", dict(none, south="panel"))
    m.box("cabinet/slot", (4.5, 11.2, 12.5), (11.5, 12.7, 13.2), "graphite", {"south": "slot"})
    m.box("cabinet/printer", (5, 13.4, 12.5), (11, 14.6, 13.0), "graphite", {"south": "printer"})
    m.box("head/shell", (1, 16, 5.5), (15, 26, 11), "graphite", rot=("x", TILT, PIVOT))
    m.box("head/side_l", (0.7, 16.8, 6.1), (1, 25.2, 10.8), "steel", rot=R)
    m.box("head/side_r", (15, 16.8, 6.1), (15.3, 25.2, 10.8), "steel", rot=R)
    m.box("head/bezel_bottom", (1, 16, 11), (15, 17.3, 11.5), "graphite", rot=R)
    m.box("head/bezel_top", (1, 24.7, 11), (15, 26, 11.5), "graphite", rot=R)
    m.box("head/bezel_left", (1, 17.3, 11), (2.5, 24.7, 11.5), "graphite", rot=R)
    m.box("head/bezel_right", (13.5, 17.3, 11), (15, 24.7, 11.5), "graphite", rot=R)
    m.box("head/screen", (2.5, 17.3, 11), (13.5, 24.7, 11.1), "screen", dict(none, south="screen"), rot=R)
    m.box("head/lens_housing", (6.4, 24.9, 11.5), (9.6, 25.9, 12.1), "graphite", {"south": "lens", "up": "steel"}, rot=R)
    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.45, 0.45, 0.45]}
    m.options["outputs"] = {
        "passport_kiosk": {"include": ["plinth/*", "cabinet/*", "head/*"],
                           "display": {"gui": gui, "ground": {"scale": [0.35, 0.35, 0.35]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.45, 0.45, 0.45]},
                                       "thirdperson_righthand": {"scale": [0.28, 0.28, 0.28]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.3, 0.3, 0.3]}}},
    }
    return m
