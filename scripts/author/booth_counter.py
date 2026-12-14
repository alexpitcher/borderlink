"""Booth counter section: the glazed counter that sits beside booth_desk to extend the counter along the lane.

Same outer dimensions, facing convention (FACING = passenger side, authored for NORTH), steel-framed cabinet with its frosted lit front
panel, counter top and clear glazed screen (frame, passport slot x4..12, sign, glass) as booth_desk, so a row of them reads as one
continuous counter and every position has its slot; the screen posts and rail meet at x=0 and x=16. There is no monitor, keyboard,
stamp, ink pad, lamp or tray; instead a pen holder on the officer side and a flat 'wait here' plate on the passenger side (below the
slot, so the passport's flight path is clear). The texture sheet is booth_desk's, plus one extra region for the plate.
"""
from .model import Model
from .booth_desk import add_cabinet, add_screen, display, paint as paint_desk
from . import booth_style as st


def paint():
    s = paint_desk()
    s.region("wait", 12, 14, 4, 2)
    d = s.draw()
    x0, y0, x1, y1 = s.box("wait")
    s.fill_noise("wait", (22, 23, 26), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(130, 136, 144, 255))
    d.rectangle([x0 + 2, y0 + 2, x1 - 3, y1 - 3], outline=(52, 56, 62, 255))
    for k in range(3):                       # three yellow chevrons pointing at the officer
        cx = x0 + 15 + k * 5
        d.line([cx, y0 + 4, cx + 3, y0 + 8, cx, y0 + 12], fill=st.YELLOW, width=2)
    d.line([x0 + 4, y0 + 8, x0 + 11, y0 + 8], fill=st.WHITE, width=2)
    return s


def model():
    s = paint()
    m = Model("booth_counter", s)
    add_cabinet(m, emblem=False)
    m.box("ticket/plate", (5, 14, 0.6), (11, 14.1, 1.8), "graphite", {"up": "wait"})
    m.box("pen/holder", (2, 14, 8), (3.6, 15.6, 9.6), "steel_dark")
    m.box("pen/pen", (2.6, 15.6, 8.6), (2.9, 17.4, 8.9), "rubber")
    add_screen(m)

    solid = ["cabinet/*", "top/*", "ticket/*", "pen/*", "screen/*"]
    m.options["outputs"] = {
        "booth_counter": {"include": solid, "display": display()},
        "booth_counter_glass": {"include": ["glass/*"], "render_type": "minecraft:translucent"},
        "booth_counter_item": {"include": solid + ["glass/*"], "render_type": "minecraft:translucent", "display": display()},
    }
    return m
