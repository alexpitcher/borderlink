"""Staffed passport-control booth desk, airport style: a graphite counter with a cyan status line, a steel counter edge
and a light composite top; officer-side monitor, keyboard, ink pad and rubber stamp; passenger-side passport tray, green/red status
lamp, nameplate and a clear glazed screen with a pass-through slot. Palette: steel greys, white, black and one cyan accent.

Authored for FACING=NORTH: the PASSENGER side is north (z=0), the OFFICER side is south (z=16), x is the lane axis.
Collision/selection is x0-16, y0-14, z0-16; the monitor and screen rise above the cell (the kiosk does too), the rest stays inside.
"""
from .model import Model
from .sheet import Sheet
from . import booth_style as st

NO = {"north": None, "east": None, "south": None, "west": None, "up": None, "down": None}


def only(face, region):
    return dict(NO, **{face: region})


def paint(seed=41):
    s = Sheet("booth_desk", seed)
    # cropped materials
    s.region("graphite", 0, 0, 3, 3)
    s.region("steel_dark", 3, 0, 3, 3)
    s.region("steel", 6, 0, 3, 3)
    s.region("rubber", 9, 0, 2, 2)
    s.region("graphite_light", 11, 0, 2, 2)
    # stretched details
    s.region("glass", 9, 2, 2, 1)
    s.region("lamp_green", 13, 0, 3, 1)
    s.region("lamp_red", 13, 1, 3, 1)
    s.region("sign", 13, 2, 2, 1)
    s.region("top", 0, 3, 8, 8)
    s.region("front", 8, 3, 8, 4)
    s.region("screen", 8, 7, 6, 4)
    s.region("tray", 0, 11, 6, 3)
    s.region("emblem", 6, 11, 3, 3)
    s.region("stamp_red", 9, 11, 2, 2)
    s.region("ink", 11, 11, 2, 2)
    s.region("nameplate", 0, 14, 4, 2)
    s.region("keys", 6, 14, 6, 2)
    s.region("led", 4, 14, 2, 0.5)
    s.region("insert", 4, 14.5, 2, 1.5)

    s.fill_noise("graphite", (38, 41, 46), jitter=2, streak=1)
    st.steel(s, "steel_dark", base=122, streak=2, top=8, bottom=-12, spec=False)
    st.steel(s, "steel", base=186)
    s.fill_noise("rubber", (18, 19, 21), jitter=2)
    s.fill_noise("graphite_light", (64, 68, 76), jitter=2, streak=1)
    d = s.draw()

    # counter top: light grey composite inside a steel border
    x0, y0, x1, y1 = s.box("top")
    s.fill_noise("top", (214, 218, 222), jitter=2, streak=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(150, 156, 164, 255), width=2)
    d.rectangle([x0 + 2, y0 + 2, x1 - 3, y1 - 3], outline=(104, 110, 118, 255))
    d.rectangle([x0 + 3, y0 + 3, x1 - 4, y1 - 4], outline=(232, 235, 238, 255))

    # cabinet front: brushed steel with one recessed access panel (dark seam, light lower lip) and a small key lock, the same on every section,
    # so a run of counter sections reads with a regular manufactured panel rhythm
    x0, y0, x1, y1 = s.box("front")
    st.steel(s, "front", base=178, streak=3, top=10, bottom=-14)
    ix0, iy0, ix1, iy1 = x0 + 7, y0 + 5, x1 - 8, y1 - 6
    d.rectangle([ix0, iy0, ix1, iy1], outline=(78, 82, 90, 255))
    d.line([ix0 + 1, iy1 + 1, ix1 + 1, iy1 + 1], fill=(214, 218, 224, 255))
    d.line([ix1 + 1, iy0 + 1, ix1 + 1, iy1 + 1], fill=(214, 218, 224, 255))
    d.rectangle([ix1 - 6, (iy0 + iy1) // 2 - 1, ix1 - 4, (iy0 + iy1) // 2 + 1], fill=(40, 43, 48, 255))
    for k in range(4):   # a short ventilation grille low on the panel
        d.line([ix0 + 4 + k * 3, iy1 - 4, ix0 + 4 + k * 3, iy1 - 2], fill=(70, 74, 82, 255))

    # the e-gate's cyan status line
    x0, y0, x1, y1 = s.box("led")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(88, 214, 232, 255))
    d.line([x0, y0, x1 - 1, y0], fill=(176, 246, 255, 255))

    # 'insert passport here' pictogram, lit cyan on black: a passport sliding into a slot
    x0, y0, x1, y1 = s.box("insert")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(10, 12, 14, 255))
    cx = (x0 + x1) // 2
    d.rectangle([cx - 3, y0 + 2, cx + 2, y0 + 7], outline=st.ACCENT)
    d.line([cx - 1, y0 + 3, cx - 1, y0 + 6], fill=st.ACCENT)
    d.line([cx - 6, y1 - 3, cx + 5, y1 - 3], fill=st.ACCENT)
    d.polygon([(cx - 1, y1 - 5), (cx + 1, y1 - 5), (cx, y1 - 4)], fill=st.ACCENT)

    # clear glass, lit sign strip
    st.clear_glass(s, "glass")
    x0, y0, x1, y1 = s.box("sign")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=st.BLACK)
    st.pictogram(d, x0 + 2, y0 + 1, 6)
    d.line([x0 + 10, y0 + 3, x1 - 3, y0 + 3], fill=st.WHITE)
    d.line([x0 + 10, y0 + 5, x1 - 5, y0 + 5], fill=(170, 174, 180, 255))

    # passport tray: dark inset with a ghosted booklet outline and white corner marks
    x0, y0, x1, y1 = s.box("tray")
    s.fill_noise("tray", (30, 33, 38), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(110, 116, 124, 255))
    d.rectangle([x0 + 10, y0 + 4, x1 - 11, y1 - 5], outline=(58, 64, 72, 255))
    d.line([x0 + 24, y0 + 5, x0 + 24, y1 - 6], fill=(58, 64, 72, 255))
    for cx, cy, sx, sy in ((x0 + 3, y0 + 3, 1, 1), (x1 - 4, y0 + 3, -1, 1), (x0 + 3, y1 - 4, 1, -1), (x1 - 4, y1 - 4, -1, -1)):
        d.line([cx, cy, cx + 3 * sx, cy], fill=(214, 218, 224, 255))
        d.line([cx, cy, cx, cy + 3 * sy], fill=(214, 218, 224, 255))

    # monitor screen: dark UI, white lines, one cyan accent (no text)
    x0, y0, x1, y1 = s.box("screen")
    s.fill_noise("screen", (12, 16, 22), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y0 + 3], fill=(52, 58, 68, 255))
    d.line([x0, y0 + 4, x1 - 1, y0 + 4], fill=st.ACCENT)
    for k in range(3):
        d.rectangle([x1 - 5 - k * 4, y0 + 1, x1 - 3 - k * 4, y0 + 2], fill=(190, 196, 204, 255))
    d.rectangle([x0 + 3, y0 + 8, x0 + 15, y1 - 4], fill=(40, 46, 56, 255), outline=(214, 220, 228, 255))
    d.ellipse([x0 + 6, y0 + 10, x0 + 12, y0 + 16], fill=(200, 206, 214, 255))
    d.rectangle([x0 + 5, y0 + 18, x0 + 13, y0 + 21], fill=(200, 206, 214, 255))
    for k in range(3):
        d.rectangle([x0 + 19, y0 + 9 + k * 5, x1 - 4 - (k * 5) % 9, y0 + 11 + k * 5], fill=(170, 176, 184, 255))
    d.rectangle([x1 - 14, y1 - 6, x1 - 3, y1 - 3], fill=(14, 80, 46, 255), outline=(80, 240, 130, 255))

    # emblem plate: black with the cyan officer-at-window pictogram
    x0, y0, x1, y1 = s.box("emblem")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=st.BLACK, outline=(150, 156, 164, 255))
    st.pictogram(d, x0 + 4, y0 + 4, 16)

    # rubber stamp base: red disc
    x0, y0, x1, y1 = s.box("stamp_red")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(168, 30, 34, 255))
    d.ellipse([x0 + 1, y0 + 1, x1 - 2, y1 - 2], fill=(206, 48, 50, 255), outline=(236, 110, 104, 255))
    d.ellipse([x0 + 5, y0 + 5, x1 - 6, y1 - 6], fill=(140, 22, 28, 255))

    # ink pad: dark blue with a soft sheen
    x0, y0, x1, y1 = s.box("ink")
    s.fill_noise("ink", (22, 36, 92), jitter=3)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(14, 20, 52, 255))
    d.line([x0 + 3, y0 + 3, x0 + 8, y0 + 3], fill=(62, 88, 168, 255))
    d.line([x0 + 3, y0 + 4, x0 + 5, y0 + 4], fill=(62, 88, 168, 255))

    # keyboard keys
    x0, y0, x1, y1 = s.box("keys")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(26, 29, 34, 255))
    for row in range(3):
        for col in range(11):
            kx, ky = x0 + 2 + col * 4, y0 + 1 + row * 4
            d.rectangle([kx, ky, kx + 2, ky + 2], fill=(76, 82, 92, 255))
    d.rectangle([x0 + 10, y1 - 4, x1 - 11, y1 - 2], fill=(76, 82, 92, 255))

    # status lamp lenses: emissive-looking, bright core on a dark rim (green = go, red = stop)
    for name, rim, glow, core in (("lamp_green", (10, 60, 30, 255), (60, 220, 110, 255), (200, 255, 215, 255)),
                                  ("lamp_red", (70, 12, 14, 255), (235, 60, 56, 255), (255, 200, 190, 255))):
        x0, y0, x1, y1 = s.box(name)
        d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=rim)
        d.rectangle([x0 + 1, y0 + 1, x1 - 2, y1 - 2], fill=glow)
        d.line([x0 + 3, (y0 + y1) // 2 - 1, x1 - 4, (y0 + y1) // 2 - 1], fill=core, width=2)

    # nameplate: black plate, white abstract lines, one cyan square
    x0, y0, x1, y1 = s.box("nameplate")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(20, 21, 24, 255), outline=(130, 136, 144, 255))
    d.rectangle([x0 + 3, y0 + 3, x0 + 8, y0 + 8], fill=st.ACCENT)
    d.line([x0 + 12, y0 + 4, x1 - 5, y0 + 4], fill=st.WHITE, width=2)
    d.line([x0 + 12, y0 + 9, x1 - 12, y0 + 9], fill=(150, 154, 160, 255))
    return s


def add_cabinet(m, emblem=True):
    """Cabinet and counter top, identical on booth_desk and booth_counter and continuous across neighbours: a graphite plinth with the cyan
    status line, a brushed-steel front with an access panel, and a light counter top on a graphite ledge that overhangs the front."""
    m.box("cabinet/plinth", (0, 0, 3), (16, 5, 16), "graphite")
    m.box("cabinet/led_line", (0, 2.3, 2.94), (16, 2.9, 3), "led", dict(NO, north="led"))
    m.box("cabinet/body", (0, 5, 3), (16, 12, 16), "steel", {"north": "front"})
    if emblem:
        m.box("cabinet/emblem", (6.5, 6.8, 2.8), (9.5, 9.8, 3), "steel", only("north", "emblem"))
    m.box("top/ledge", (0, 12, 0), (16, 13, 16), "graphite")
    m.box("top/slab", (0, 13, 0), (16, 14, 16), "steel", {"up": "top", "north": "graphite", "south": "graphite", "east": "graphite", "west": "graphite", "down": "graphite"})


def add_screen(m, opening=False):
    """The passenger screen: clear glass from the counter to the top of the cell above (y14..32) in a slim dark aluminium frame, posts at both
    ends so a row of sections reads as framed glazing. With ``opening`` (the desk), a framed pass-through opening low in the glass (x4..12, y14..19)
    and a lit 'insert passport' pictogram above it mark where the passport is handed over."""
    both = dict(NO, north="glass", south="glass")
    m.box("screen/post_l", (0, 14, 2.0), (0.3, 32, 2.7), "graphite")
    m.box("screen/post_r", (15.7, 14, 2.0), (16, 32, 2.7), "graphite")
    m.box("screen/rail_top", (0.3, 31.6, 2.0), (15.7, 32, 2.7), "graphite")
    if opening:
        m.box("screen/open_head", (2.7, 20.6, 1.8), (13.3, 21.0, 2.9), "graphite")
        m.box("screen/open_l", (2.7, 14, 1.8), (3.1, 20.6, 2.9), "graphite")
        m.box("screen/open_r", (12.9, 14, 1.8), (13.3, 20.6, 2.9), "graphite")
        m.box("glass/upper", (0.3, 21.0, 2.2), (15.7, 31.6, 2.5), "glass", both)
        m.box("glass/left", (0.3, 14, 2.2), (2.7, 21.0, 2.5), "glass", both)
        m.box("glass/right", (13.3, 14, 2.2), (15.7, 21.0, 2.5), "glass", both)
    else:
        m.box("glass/pane", (0.3, 14, 2.2), (15.7, 31.6, 2.5), "glass", both)


def display():
    gui = {"rotation": [30, 225, 0], "translation": [0, -4, 0], "scale": [0.38, 0.38, 0.38]}
    return {"gui": gui, "ground": {"scale": [0.3, 0.3, 0.3]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.4, 0.4, 0.4]},
            "thirdperson_righthand": {"scale": [0.25, 0.25, 0.25]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.3, 0.3, 0.3]}}


def model():
    s = paint()
    m = Model("booth_desk", s)
    add_cabinet(m)

    # passenger side: the handover point. A recessed document tray that runs out under the opening in the glass, with a lit cyan rim, and the
    # status lamps (go | stop) on the front, to the right of the emblem
    m.box("tray/well", (3.2, 13.2, -2.0), (12.8, 13.9, 4.6), "graphite", {"up": "tray"})
    m.box("tray/lip_front", (3.0, 13.2, -2.2), (13.0, 14.3, -2.0), "steel")
    m.box("tray/rim_l", (3.0, 13.9, -2.0), (3.2, 14.3, 4.6), "graphite")   # lit by the desk's renderer, in the colour of the moment
    m.box("tray/rim_r", (12.8, 13.9, -2.0), (13.0, 14.3, 4.6), "graphite")
    m.box("tray/apron", (3.0, 12, -2.2), (13.0, 13.2, 0), "graphite")
    m.box("tray/insert", (6.4, 12.1, -2.3), (9.6, 13.1, -2.2), "graphite", only("north", "insert"))   # lit 'passport here' pictogram on the tray's front
    m.box("lamp/green", (11, 9.6, 2.8), (12.6, 10.8, 3), "graphite", only("north", "lamp_green"))
    m.box("lamp/red", (12.8, 9.6, 2.8), (14.4, 10.8, 3), "graphite", only("north", "lamp_red"))
    m.box("nameplate/plate", (1.2, 14, 0.4), (3.4, 15.4, 0.8), "graphite", {"north": "nameplate"}, rot=("x", 22.5, (2.3, 14, 0.6)))

    # officer side: the monitor stands off to the officer's right, turned towards them, so the officer faces the passenger across a clear counter
    piv = (14, 14, 9.5)
    m.box("monitor/foot", (12.6, 14, 8.4), (15.4, 14.5, 10.6), "graphite_light", rot=("y", -45, piv))
    m.box("monitor/neck", (13.5, 14.5, 9.1), (14.5, 15.6, 9.8), "graphite_light", rot=("y", -45, piv))
    m.box("monitor/bezel", (11.4, 15.6, 8.8), (16.6, 19.4, 9.6), "graphite_light", {"north": "graphite"}, rot=("y", -45, piv))
    m.box("monitor/screen", (11.8, 16.0, 9.6), (16.2, 19.0, 9.7), "screen", only("south", "screen"), rot=("y", -45, piv))
    m.box("keyboard/body", (8.4, 14, 12.6), (13.6, 14.6, 14.8), "graphite_light", {"up": "keys"})
    m.box("ink/pad", (1.6, 14, 9), (4.6, 15, 11.6), "steel_dark", {"up": "ink"})
    red = {"up": "stamp_red", "north": "stamp_red", "east": "stamp_red", "south": "stamp_red", "west": "stamp_red"}
    m.box("stamp/base", (5, 14, 11.8), (7.6, 14.7, 14.4), "rubber", red)
    m.box("stamp/handle", (5.8, 14.7, 12.6), (6.8, 17.0, 13.6), "rubber")
    m.box("stamp/knob", (5.4, 17.0, 12.2), (7.2, 17.8, 14.0), "rubber")

    add_screen(m, opening=True)

    solid = ["cabinet/*", "top/*", "lamp/*", "tray/*", "nameplate/*", "monitor/*", "keyboard/*", "ink/*", "stamp/*", "screen/*"]
    # The block uses booth_desk (opaque) + booth_desk_glass (translucent) as a multipart blockstate; the item is everything in one model.
    m.options["outputs"] = {
        "booth_desk": {"include": solid, "display": display(), "emissive": ["cabinet/led_line", "lamp/*", "tray/insert"]},
        "booth_desk_glass": {"include": ["glass/*"], "render_type": "minecraft:translucent"},
        "booth_desk_item": {"include": solid + ["glass/*"], "render_type": "minecraft:translucent", "display": display(), "emissive": ["cabinet/led_line", "lamp/*", "tray/insert"]},
    }
    return m
