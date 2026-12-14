"""Passport-control booth cubicle shell, airport style: the lower wall (frosted lit white glass in a polished steel frame), the upper wall
(clear glass in a slim steel frame) and the roof (steel fascia, light top, lit underside). One shared 128 px sheet.

All three are authored for FACING=NORTH: a wall is a 3 px slab flush against the NORTH edge of its cell (z0..3, full x and height); its
south face is the interior (faces the officer), its north face the exterior (passenger side). The steel stiles at x0..1 and x15..16 of both
walls line up so neighbouring blocks form one continuous mullion. The cubicle is two cells high: booth_wall below, booth_wall_glass above
(its cap rail is y13..16 of its cell); the canopy, in the cell above, occupies y0..3 and rests on that rail.
"""
from .model import Model
from .sheet import Sheet
from . import booth_style as st

NO = {"north": None, "east": None, "south": None, "west": None, "up": None, "down": None}


def paint_roof(s):
    """Roof regions shared by the canopy and the sign block (on their own sheets): fascia, lit underside, steel, light top."""
    x0, y0, x1, y1 = s.box("fascia")
    st.steel(s, "fascia", base=188, streak=2, top=18, bottom=-24)
    d = s.draw()
    d.line([x0, y1 - 1, x1 - 1, y1 - 1], fill=(70, 76, 84, 255))

    # lit underside: steel-grey rim, a very thin cool-blue light line, four pale panels
    x0, y0, x1, y1 = s.box("lit")
    w = x1 - x0
    s.fill_noise("lit", (118, 124, 132), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(60, 66, 74, 255))
    inset = max(3, round(w * 0.07))
    d.rectangle([x0 + inset - 1, y0 + inset - 1, x1 - inset, y1 - inset], outline=(150, 196, 255, 255))
    g = (w - 3 * inset) // 2
    for cx in (x0 + inset + 1, x0 + 2 * inset + g - 1):
        for cy in (y0 + inset + 1, y0 + 2 * inset + g - 1):
            d.rectangle([cx, cy, cx + g - 2, cy + g - 2], fill=(214, 220, 222, 255))
            d.rectangle([cx + 1, cy + 1, cx + g - 3, cy + g - 3], fill=(246, 250, 248, 255))
            d.rectangle([cx + g // 4, cy + g // 4, cx + g - 2 - g // 4, cy + g - 2 - g // 4], fill=(255, 253, 240, 255))


def paint(seed=53):
    s = Sheet("booth_cubicle", seed)
    # cropped materials
    s.region("steel", 0, 0, 3, 3)
    s.region("steel_dark", 3, 0, 3, 3)
    s.region("cap_top", 6, 0, 4, 3)
    # stretched details
    s.region("frost", 0, 3, 7, 5.5)
    s.region("frost_in", 7, 3, 4, 4)
    s.region("glass", 11, 3, 2, 2)
    s.region("fascia", 0, 9, 8, 1.25)
    s.region("lit", 0, 10.5, 5, 5)

    st.steel(s, "steel", base=186)
    st.steel(s, "steel_dark", base=122, streak=2, top=8, bottom=-12, spec=False)
    s.fill_noise("cap_top", (226, 229, 232), jitter=2, streak=1)
    st.frost(s, "frost", base=234, glow=14)
    st.frost(s, "frost_in", base=238, glow=8)
    st.clear_glass(s, "glass")
    paint_roof(s)
    return s


def add_roof(m):
    """Roof slab y0..3 of its cell: steel fascia all round, steel step, light top plate inset 0.5 px (the 1 px chamfer on the top edge only)."""
    m.box("canopy/slab", (0, 0, 0), (16, 2.5, 16), "steel",
          {"north": "fascia", "south": "fascia", "east": "fascia", "west": "fascia", "up": "steel", "down": "lit"})
    m.box("canopy/top", (0.5, 2.5, 0.5), (15.5, 3, 15.5), "cap_top")


def display(translation=(0, 0, 0)):
    gui = {"rotation": [30, 225, 0], "translation": list(translation), "scale": [0.6, 0.6, 0.6]}
    return {"gui": gui, "ground": {"scale": [0.35, 0.35, 0.35]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}


def model():
    s = paint()
    m = Model("booth_cubicle", s)

    # lower wall: steel stiles (full height), steel plinth and top rail, a frosted lit white panel between them (exterior and interior)
    m.box("wall/stile_l", (0, 0, 0), (1, 16, 3), "steel")
    m.box("wall/stile_r", (15, 0, 0), (16, 16, 3), "steel")
    m.box("wall/plinth", (1, 0, 0), (15, 2, 3), "steel")
    m.box("wall/rail", (1, 13, 0), (15, 16, 3), "steel")
    m.box("wall/panel", (1, 2, 1), (15, 13, 2), "frost", dict(NO, north="frost", south="frost_in"))

    # upper wall: slim steel frame round clear glass; cap rail y13..16 for the roof to rest on, stiles aligned with the lower wall's
    m.box("gwall/rail_bottom", (0, 0, 0), (16, 1, 3), "steel")
    m.box("gwall/post_l", (0, 1, 0), (1, 13, 3), "steel")
    m.box("gwall/post_r", (15, 1, 0), (16, 13, 3), "steel")
    m.box("gwall/rail_top", (0, 13, 0), (16, 16, 3), "steel")
    m.box("gwall/glass", (1, 1, 1.2), (15, 13, 1.8), "glass", dict(NO, north="glass", south="glass"))

    add_roof(m)

    m.options["outputs"] = {
        "booth_wall": {"include": ["wall/*"], "display": display()},
        "booth_wall_glass": {"include": ["gwall/*"], "render_type": "minecraft:translucent", "display": display()},
        "booth_canopy": {"include": ["canopy/*"], "display": display((0, 3, 0))},
    }
    return m
