"""Gate equipment: side housings (static), glass leaves (animated by the client renderer) and lit indicators."""
from PIL import ImageDraw

from .model import Model
from .sheet import Sheet, shade, screw


def paint(seed=11):
    s = Sheet("gate", seed, size=256)
    k = s.tpu // 8  # hand-placed pixel coordinates below are authored for 8 texels/unit
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("glass_edge", 12, 0, 1, 1)
    s.region("slot", 9, 2, 1, 3)
    s.region("cap_top", 10, 2, 3, 3)
    s.region("ind_open", 13, 0, 3, 3)
    s.region("ind_closed", 13, 3, 3, 3)
    s.region("ind_moving", 13, 6, 3, 3)
    s.region("ind_off", 13, 9, 3, 3)
    s.region("glass", 0, 5, 4.5, 11)
    s.region("panel", 4.5, 5, 6.3, 9.8)
    s.fill_noise("steel", (172, 177, 184), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    s.fill_noise("cap_top", (150, 155, 162), jitter=2, streak=4)
    s.fill_noise("glass_edge", (120, 170, 180), jitter=3, alpha=205)
    d = s.draw()

    # slot: the opening the leaf swings into, a dark channel with a lit lower lip
    x0, y0, x1, y1 = s.box("slot")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(8, 9, 11, 255))
    d.line([x0, y0, x0, y1 - 1], fill=(60, 64, 70, 255), width=k)
    d.line([x1 - 1, y0, x1 - 1, y1 - 1], fill=(30, 33, 37, 255), width=k)

    # housing side panel (12.5 x 19.6 units mapped onto it): brushed steel, inset service panels, vent, screws
    _housing_panel(s, d, k)

    # glass leaf: very light blue-green tint, soft diagonal reflection, frosted safety band at eye level
    gx0, gy0, gx1, gy1 = s.box("glass")
    w, h = gx1 - gx0, gy1 - gy0
    px = s.img.load()
    for y in range(h):
        for x in range(w):
            a = 54 + int(14 * (y / h))
            r, g, b = 170, 214, 222
            diag = (x * 2 + y) % (56 * k)
            if diag < 5 * k:
                a += 40
                r, g, b = 235, 248, 250
            elif diag < 7 * k:
                a += 18
            px[gx0 + x, gy0 + y] = (r, g, b, a)
    fy0, fy1 = gy0 + int(h * 0.38), gy0 + int(h * 0.52)
    for y in range(fy0, fy1):  # frosted band with a dotted pattern
        for x in range(w):
            on = ((x // (2 * k) + y // (2 * k)) % 2 == 0)
            px[gx0 + x, y] = (236, 244, 246, 170 if on else 120)
    d.rectangle([gx0, fy0, gx1 - 1, fy0 + k - 1], fill=(246, 250, 250, 200))
    d.rectangle([gx0, fy1 - k, gx1 - 1, fy1 - 1], fill=(246, 250, 250, 200))
    d.rectangle([gx0, gy0, gx0 + k - 1, gy1 - 1], fill=(222, 240, 244, 190))
    d.rectangle([gx1 - k, gy0, gx1 - 1, gy1 - 1], fill=(222, 240, 244, 190))

    _lens(s, d, "ind_off", (22, 24, 28), None, "off", k)
    _lens(s, d, "ind_open", (8, 40, 20), (70, 235, 120), "arrow_down", k)
    _lens(s, d, "ind_closed", (46, 8, 8), (250, 70, 70), "cross", k)
    _lens(s, d, "ind_moving", (50, 36, 6), (255, 190, 50), "chevrons", k)
    return s


def _housing_panel(s, d, k):
    s.fill_noise("panel", (170, 175, 182), jitter=2, streak=4)
    x0, y0, x1, y1 = s.box("panel")
    w, h = x1 - x0, y1 - y0
    hi, lo = (206, 211, 217, 255), (84, 88, 94, 255)

    def inset(ax, ay, bx, by):
        d.rectangle([x0 + ax, y0 + ay, x0 + bx, y0 + by], outline=lo)
        d.line([x0 + ax + 1, y0 + ay + 1, x0 + bx - 1, y0 + ay + 1], fill=hi)
        d.line([x0 + ax + 1, y0 + ay + 1, x0 + ax + 1, y0 + by - 1], fill=hi)

    m = 3 * k
    inset(m, m, w - m - 1, int(h * 0.30))                         # upper cover
    inset(m, int(h * 0.33), w - m - 1, int(h * 0.74))             # motor cover (vents)
    inset(m, int(h * 0.77), w - m - 1, h - m - 1)                 # kick plate
    # vents on the motor cover
    for i in range(7):
        yy = int(h * 0.37) + i * 3 * k
        d.rectangle([x0 + 8 * k, y0 + yy, x1 - 1 - 8 * k, y0 + yy + k], fill=(38, 41, 46, 255))
        d.line([x0 + 8 * k, y0 + yy + k + 1, x1 - 1 - 8 * k, y0 + yy + k + 1], fill=hi)
    # screws on the covers
    for (cx, cy) in ((6 * k, 6 * k), (w - 7 * k, 6 * k), (6 * k, int(h * 0.30) - 3 * k), (w - 7 * k, int(h * 0.30) - 3 * k),
                     (6 * k, int(h * 0.73) - 3 * k), (w - 7 * k, int(h * 0.73) - 3 * k)):
        screw(d, x0 + cx, y0 + cy, int(1.5 * k), (126, 130, 136, 255))
    # maintenance label
    d.rectangle([x0 + w // 2 - 7 * k, y0 + int(h * 0.12), x0 + w // 2 + 7 * k, y0 + int(h * 0.12) + 5 * k], fill=(214, 217, 222, 255), outline=lo)
    for i in range(2):
        d.line([x0 + w // 2 - 5 * k, y0 + int(h * 0.12) + (2 + 2 * i) * k, x0 + w // 2 + (5 - 3 * i) * k, y0 + int(h * 0.12) + (2 + 2 * i) * k], fill=(120, 124, 130, 255))


def _lens(s, d, region, bg, fg, kind, k):
    x0, y0, x1, y1 = s.box(region)
    w = x1 - x0
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=bg + (255,))
    d.rectangle([x0, y0, x1 - 1, y0 + k - 1], fill=shade(bg, 18) + (255,))
    d.rectangle([x0, y1 - 2 * k, x1 - 1, y1 - 1], fill=shade(bg, -10) + (255,))
    cx, cy = x0 + w // 2, y0 + w // 2
    if kind == "off":
        d.line([x0 + 3 * k, y0 + 3 * k, x0 + 9 * k, y0 + 3 * k], fill=(60, 66, 74, 255), width=k)
        return
    if kind == "arrow_down":
        d.rectangle([cx - 2 * k, y0 + 3 * k, cx + 2 * k, cy + 3 * k], fill=fg + (255,))
        d.polygon([(cx - 7 * k, cy + 2 * k), (cx + 7 * k, cy + 2 * k), (cx, cy + 10 * k)], fill=fg + (255,))
    elif kind == "cross":
        d.line([cx - 7 * k, cy - 7 * k, cx + 7 * k, cy + 7 * k], fill=fg + (255,), width=4 * k)
        d.line([cx - 7 * k, cy + 7 * k, cx + 7 * k, cy - 7 * k], fill=fg + (255,), width=4 * k)
    elif kind == "chevrons":
        for off in (-6, 1):
            d.line([cx - 6 * k, cy + off * k, cx, cy + (off + 5) * k, cx + 6 * k, cy + off * k], fill=fg + (255,), width=2 * k)


def model():
    s = paint()
    m = Model("gate", s)
    m.options["note"] = "Housings are static; leaves and lit indicators are drawn by the client renderer (see docs/architecture/visual-runtime-contract.md)."

    def side(prefix, mirror):
        def X(x0, x1):
            return (16 - x1, 16 - x0) if mirror else (x0, x1)

        inner = "west" if mirror else "east"

        def b(name, x0, x1, y0, y1, z0, z1, region="steel", faces=None, fit=()):
            a, c = X(x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces, fit)

        b("rubber_foot", 0, 3, 0, 0.7, 2, 15.5, "rubber")
        b("foot", 0, 2.8, 0.7, 1.8, 2.2, 15.3, "graphite")
        b("post", 0, 2, 1.8, 21.4, 2.5, 15, "steel", {"west": "panel", "east": "panel"})
        b("post_rib_front", 0, 2.4, 1.8, 21.4, 14.4, 15, "graphite")
        b("post_rib_back", 0, 2.4, 1.8, 21.4, 2.5, 3.1, "graphite")
        # the dark slot on the inner face where the leaf swings in
        slot_x = (1.98, 2.0) if not mirror else (14.0, 14.02)
        slot_faces = {f: None for f in ("north", "east", "south", "west", "up", "down")}
        slot_faces[inner] = "slot"
        m.box(f"{prefix}/slot", (slot_x[0], 2, 7.4), (slot_x[1], 21.2, 8.6), "slot", slot_faces)
        b("cap", 0, 3.2, 21.4, 23.4, 2.2, 15.3, "graphite")
        b("cap_lid", 0.3, 2.9, 23.4, 24, 2.5, 15.0, "steel", {"up": "cap_top"})
        b("cap_front_lens", 0.4, 2.8, 21.5, 23.9, 15.3, 15.45, "graphite", {"south": "ind_off"})
        b("cap_back_lens", 0.4, 2.8, 21.5, 23.9, 2.05, 2.2, "graphite", {"north": "ind_off"})

    side("housing_l", False)
    side("housing_r", True)

    def leaf(prefix, mirror):
        def X(x0, x1):
            return (16 - x1, 16 - x0) if mirror else (x0, x1)

        def b(name, x0, x1, y0, y1, z0, z1, region, faces=None, fit=()):
            a, c = X(x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces, fit)

        all_glass = {f: "glass" for f in ("north", "south")}
        all_glass.update({"east": "glass_edge", "west": "glass_edge", "up": "glass_edge", "down": "glass_edge"})
        b("pane", 1.6, 7.8, 3, 20.2, 7.55, 8.45, "glass", all_glass)
        b("top_rail", 1, 7.9, 20.2, 21.2, 7.2, 8.8, "steel")
        b("bottom_rail", 1, 7.9, 2, 3, 7.2, 8.8, "steel")
        b("hinge_stile", 1, 1.9, 3, 20.2, 7.2, 8.8, "graphite")
        b("tip_seal", 7.4, 7.9, 3, 20.2, 7.4, 8.6, "rubber")

    leaf("leaf_l", False)
    leaf("leaf_r", True)

    def indicator(state, region):
        for prefix, mirror in (("l", False), ("r", True)):
            def X(x0, x1):
                return (16 - x1, 16 - x0) if mirror else (x0, x1)
            a, c = X(0.4, 2.8)
            m.box(f"ind_{state}/{prefix}_front", (a, 21.5, 15.45), (c, 23.9, 15.47), region, {"south": region, "north": None, "east": None, "west": None, "up": None, "down": None})
            m.box(f"ind_{state}/{prefix}_back", (a, 21.5, 2.03), (c, 23.9, 2.05), region, {"north": region, "south": None, "east": None, "west": None, "up": None, "down": None})

    indicator("open", "ind_open")
    indicator("closed", "ind_closed")
    indicator("moving", "ind_moving")

    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.55, 0.55, 0.55]}
    m.options["outputs"] = {
        "gate_door": {"include": ["housing_*"]},
        "gate_door_display": {"include": ["housing_*", "leaf_*"], "render_type": "minecraft:translucent",
                              "display": {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
                                          "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}},
        "gate_leaf_l": {"include": ["leaf_l/*"], "render_type": "minecraft:translucent"},
        "gate_leaf_r": {"include": ["leaf_r/*"], "render_type": "minecraft:translucent"},
        "gate_indicator_open": {"include": ["ind_open/*"]},
        "gate_indicator_closed": {"include": ["ind_closed/*"]},
        "gate_indicator_moving": {"include": ["ind_moving/*"]},
    }
    return m
