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
    d.line([x0 + 8, y0 + (y1 - y0) // 2, x1 - 9, y0 + (y1 - y0) // 2], fill=(84, 88, 94, 255))   # one service seam only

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
    # slim pedestal with an integrated document slot and receipt/booklet printer flush in the front face, and a thin tablet-like touchscreen
    m.box("plinth/base", (2.0, 0, 3.0), (14.0, 0.8, 13.0), "graphite")
    m.box("cabinet/body", (4.0, 0.8, 5.0), (12.0, 15.0, 12.0), "steel")
    m.box("cabinet/panel", (4.6, 2.0, 12.0), (11.4, 9.0, 12.1), "graphite", dict(none, south="graphite"))
    m.box("cabinet/slot", (4.8, 10.4, 12.0), (11.2, 11.8, 12.3), "graphite", {"south": "slot"})
    m.box("cabinet/printer", (5.4, 12.4, 12.0), (10.6, 13.6, 12.25), "graphite", {"south": "printer"})
    m.box("head/stem", (6.6, 15.0, 9.0), (9.4, 17.0, 11.0), "graphite")
    m.box("head/shell", (2.0, 16.6, 9.1), (14.0, 25.9, 11.0), "graphite", rot=R)
    m.box("head/bezel_bottom", (2.0, 16.6, 11), (14.0, 17.3, 11.5), "graphite", rot=R)
    m.box("head/bezel_top", (2.0, 24.7, 11), (14.0, 25.9, 11.5), "graphite", rot=R)
    m.box("head/bezel_left", (2.0, 17.3, 11), (2.5, 24.7, 11.5), "graphite", rot=R)
    m.box("head/bezel_right", (13.5, 17.3, 11), (14.0, 24.7, 11.5), "graphite", rot=R)
    m.box("head/screen", (2.5, 17.3, 11), (13.5, 24.7, 11.1), "screen", dict(none, south="screen"), rot=R)
    m.box("head/lens_housing", (6.9, 25.0, 11.5), (9.1, 25.8, 11.9), "graphite", {"south": "lens", "up": "steel"}, rot=R)
    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.45, 0.45, 0.45]}
    m.options["outputs"] = {
        "passport_kiosk": {"include": ["plinth/*", "cabinet/*", "head/*"],
                           "display": {"gui": gui, "ground": {"scale": [0.35, 0.35, 0.35]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.45, 0.45, 0.45]},
                                       "thirdperson_righthand": {"scale": [0.28, 0.28, 0.28]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.3, 0.3, 0.3]}}},
    }
    return m
