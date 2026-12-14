"""Passport-control booth cabin shell in the e-gate's own material language (docs/design/multiblock-egate.md): a graphite plinth with the one cyan
status line, brushed-steel panels with a seam, frosted glass in slim dark aluminium frames, a graphite header band for the live sign and a slim
graphite roof with recessed downlights. It is painted on the e-gate booth's texture sheet (``booth.paint``: the same steel, graphite, glass, panel
and LED regions) plus three regions of its own (frost, downlight, sign face), so the cabin and the gates beside it are one manufactured family.

Every wall piece is authored for FACING=NORTH: a 3 px slab flush against the NORTH edge of its cell (z0..3, full x and height); its north face is
the outside. Each piece carries a 1 px dark aluminium post at both ends, so neighbouring pieces meet in a 2 px mullion and two walls meeting at
a corner make a corner post; glass panes sit in 0.75 px rails, so stacked panes read as framed glazing, not a floating sheet.
The cabin is three cells high: booth_wall (solid) below, booth_wall_glass (frosted, framed) above, the front row's top cell is booth_fascia
(the sign band); booth_canopy, in the cell above, occupies y0..3 and has a lit underside.
"""
from .model import Model
from .booth import paint as gate_paint

NO = {"north": None, "east": None, "south": None, "west": None, "up": None, "down": None}
ALL = ("north", "east", "south", "west", "up", "down")


def paint():
    s = gate_paint()
    s.region("frost", 13, 3, 3, 2)
    s.region("downlight", 11.5, 7, 4.5, 2)
    s.region("sign_face", 9, 9, 7, 3)
    px = s.img.load()
    # frosted glass: a soft milky white with a faint cool tint, a little brighter towards the middle, translucent
    x0, y0, x1, y1 = s.box("frost")
    for y in range(y0, y1):
        t = (y - y0) / max(1, y1 - y0 - 1)
        for x in range(x0, x1):
            v = 232 + int(8 * (1 - abs(2 * t - 1))) + s.rng.randint(-2, 2)
            px[x, y] = (v - 8, v, v - 2, 150)
    # recessed downlight: a dark trim round a bright warm-white panel
    d = s.draw()
    x0, y0, x1, y1 = s.box("downlight")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(44, 47, 52, 255))
    d.rectangle([x0 + 3, y0 + 3, x1 - 4, y1 - 4], fill=(150, 154, 160, 255))
    d.rectangle([x0 + 5, y0 + 5, x1 - 6, y1 - 6], fill=(250, 248, 236, 255))
    # sign face: very dark glass (the live sign is drawn on top by the renderer)
    x0, y0, x1, y1 = s.box("sign_face")
    for y in range(y0, y1):
        for x in range(x0, x1):
            px[x, y] = (16, 18, 22, 255)
    return s


FASCIA_Y0 = 3.2


def display(translation=(0, 0, 0)):
    gui = {"rotation": [30, 225, 0], "translation": list(translation), "scale": [0.6, 0.6, 0.6]}
    return {"gui": gui, "ground": {"scale": [0.35, 0.35, 0.35]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}


MULLION = 0.6   # half of the slim intermediate mullion: two neighbouring pieces make a 1.2 px frame
CORNER = 2.5    # the substantial corner support, on the pieces at the cabin's corners only


def posts(m, prefix, y0, y1):
    m.box(prefix + "/post_l", (0, y0, 0), (MULLION, y1, 3), "graphite")
    m.box(prefix + "/post_r", (16 - MULLION, y0, 0), (16, y1, 3), "graphite")


def model():
    s = paint()
    m = Model("booth_cubicle", s)

    # solid lower wall: graphite plinth with the cyan status line outside, a brushed-steel panel with the e-gate's seam, a graphite belt
    m.box("wall/plinth", (0, 0, 0), (16, 5, 3), "graphite")
    m.box("wall/led_line", (0, 2.3, -0.06), (16, 2.9, 0), "led", dict(NO, north="led"))
    posts(m, "wall", 5, 16)
    m.box("wall/body", (MULLION, 5, 0.25), (16 - MULLION, 15.2, 2.75), "steel", dict(NO, north="panel", south="panel"))
    m.box("wall/belt", (MULLION, 15.2, 0), (16 - MULLION, 16, 3), "graphite")

    # frosted glass in a slim dark aluminium frame
    posts(m, "gwall", 0, 16)
    m.box("gwall/rail_bottom", (MULLION, 0, 0.8), (16 - MULLION, 0.45, 2.2), "graphite")
    m.box("gwall/rail_top", (MULLION, 15.55, 0.8), (16 - MULLION, 16, 2.2), "graphite")
    m.box("gwall/glass", (MULLION, 0.45, 1.35), (16 - MULLION, 15.55, 1.65), "frost", dict(NO, north="frost", south="frost"))

    # corner supports: a full-height dark aluminium column at one end of a piece, standing a hair proud of the slab so it never shares a face
    # with the slim mullion it covers. Two pieces meeting at a corner each carry one, so the corner reads as one solid post.
    m.box("post_lo/column", (-0.1, 0, -0.1), (CORNER, 16, 3.1), "graphite")
    m.box("post_hi/column", (16 - CORNER, 0, -0.1), (16.1, 16, 3.1), "graphite")

    # header band, 12.8 px of the cell (a fifth less than a full block): graphite, a dark sign face flush with the cell edge (the renderer draws
    # the live sign on it); below it a clear glass transom in a slim rail continues the window up to the band
    m.box("fascia/body", (0, FASCIA_Y0, 0.3), (16, 16, 3), "graphite", dict(NO, south="graphite", up="graphite", down="graphite", east="graphite", west="graphite"))
    m.box("fascia/face", (0, FASCIA_Y0, 0), (16, 16, 0.3), "graphite", dict(NO, north="sign_face", east="graphite", west="graphite", up="graphite", down="graphite"))
    m.box("fascia/transom", (0, 0, 1.35), (16, FASCIA_Y0, 1.65), "glass", dict(NO, north="glass", south="glass"))

    # roof: a slim graphite slab, the cap's light top plate, the cyan line round its edge and a recessed downlight in its underside
    m.box("canopy/slab", (0, 0.5, 0), (16, 2.5, 16), "graphite", {"north": "graphite", "south": "graphite", "east": "graphite", "west": "graphite", "up": "graphite", "down": "steel"})
    m.box("canopy/light", (1.5, 0.3, 1.5), (14.5, 0.5, 14.5), "downlight", dict(NO, down="downlight", north="graphite", south="graphite", east="graphite", west="graphite"))
    m.box("canopy/top", (0.5, 2.5, 0.5), (15.5, 3, 15.5), "cap_top")
    for name, frm, to, face in (("n", (0, 0.9, -0.06), (16, 1.5, 0), "north"), ("s", (0, 0.9, 16), (16, 1.5, 16.06), "south"),
                                ("w", (-0.06, 0.9, 0), (0, 1.5, 16), "west"), ("e", (16, 0.9, 0), (16.06, 1.5, 16), "east")):
        m.box("canopy/led_" + name, frm, to, "led", dict(NO, **{face: "led"}))

    m.options["outputs"] = {
        "booth_wall": {"include": ["wall/*"], "display": display(), "emissive": ["wall/led_line"]},
        "booth_wall_glass": {"include": ["gwall/*"], "render_type": "minecraft:translucent", "display": display()},
        "booth_fascia": {"include": ["fascia/*"], "render_type": "minecraft:translucent", "display": display()},
        "booth_post_lo": {"include": ["post_lo/*"]},
        "booth_post_hi": {"include": ["post_hi/*"]},
        "booth_canopy": {"include": ["canopy/*"], "display": display((0, 3, 0)), "emissive": ["canopy/light", "canopy/led_*"]},
    }
    return m
