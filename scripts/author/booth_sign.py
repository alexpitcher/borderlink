"""Booth sign block: the roof slab (y0..3, like booth_canopy) with a black sign band standing on it at the passenger edge, carrying the
yellow officer-at-window pictogram and "PASSPORT CONTROL" (second line "CONTROL DE PASAPORTES") in white pixel lettering.

Authored for FACING=NORTH (passenger side north, so the sign reads from the north). The full sign is three blocks wide; one continuous
240x39 px picture is split into three columns. Segment 0 is the LEFT third as the passenger sees it: for facing=north the +x end (a
north face is read with +x on the viewer's left), segment 2 the right third (-x end). Other facings rotate the blocks about y.
Own 256 px sheet (16 px per model unit) so the lettering is legible; the other regions are painted at that density too.
"""
from .model import Model
from .sheet import Sheet
from . import booth_style as st
from .booth_cubicle import NO, add_roof, display, paint_roof

PIC_W, PIC_H = 240, 39          # picture size in texels = 5 texels per model unit across the 16 x 7.8 unit face
SEG_W = 5.0                     # model units of sheet per segment (80 texels)
SEG_H = PIC_H / 16.0


def paint(seed=59):
    s = Sheet("booth_sign", seed, size=256)
    for k in range(3):
        s.region(f"seg{k}", k * SEG_W, 0, SEG_W, SEG_H)
    s.region("steel", 0, 2.5, 3, 3)
    s.region("steel_dark", 3, 2.5, 3, 3)
    s.region("rubber", 6, 2.5, 2, 2)
    s.region("cap_top", 8, 2.5, 4, 3)
    s.region("fascia", 0, 5.5, 8, 1.25)
    s.region("lit", 0, 7, 6, 6)

    st.steel(s, "steel", base=186)
    st.steel(s, "steel_dark", base=122, streak=2, top=8, bottom=-12, spec=False)
    s.fill_noise("rubber", (14, 14, 16), jitter=1)
    s.fill_noise("cap_top", (226, 229, 232), jitter=2, streak=1)
    paint_roof(s)

    # the picture: black band, pictogram at the left, two lines of lettering
    d = s.draw()
    px = s.img.load()
    for y in range(PIC_H):
        for x in range(PIC_W):
            v = 14 + (y * 6) // PIC_H
            px[x, y] = (v, v, v + 2, 255)
    st.pictogram(d, 9, 5, 29)
    x = 48
    st.text(d, x, 6, "PASSPORT CONTROL", 2, st.WHITE, gap=1)
    st.text(d, x, 25, "CONTROL DE PASAPORTES", 1, (206, 210, 216, 255), gap=1)
    d.line([x, 22, x + st.text_width("PASSPORT CONTROL", 2) - 1, 22], fill=st.YELLOW)
    return s


def model():
    s = paint()
    m = Model("booth_sign", s)
    add_roof(m)
    # frame and back brace shared by all three segments
    m.box("frame/rail_bottom", (0, 3, 0), (16, 3.6, 2.4), "steel")
    m.box("frame/rail_top", (0, 11.4, 0), (16, 12, 2.4), "steel")
    m.box("brace/foot_a", (2, 3.6, 2), (3.2, 9, 3.4), "steel")
    m.box("brace/foot_b", (12.8, 3.6, 2), (14, 9, 3.4), "steel")
    outputs = {}
    for k in range(3):
        m.box(f"sign{k}/panel", (0, 3.6, 0.2), (16, 11.4, 2.0), "rubber", {"north": f"seg{k}", "south": "rubber", "east": None, "west": None, "up": None, "down": None})
        if k == 0:
            m.box("sign0/endcap", (15, 3.6, 0), (16, 11.4, 2.4), "steel")       # left end as the passenger sees it
        if k == 2:
            m.box("sign2/endcap", (0, 3.6, 0), (1, 11.4, 2.4), "steel")
        inc = ["canopy/*", "frame/*", "brace/*", f"sign{k}/*"]
        outputs[f"booth_sign_{k}"] = {"include": inc, "display": display((0, 3, 0))}
    m.options["outputs"] = outputs
    return m
