"""Staffed passport-control booth desk, airport style: a steel-framed counter with a frosted, lit white front panel, a steel counter edge
and a light composite top; officer-side monitor, keyboard, ink pad and rubber stamp; passenger-side passport tray, green/red status
lamp, nameplate and a clear glazed screen with a pass-through slot. Palette: steel greys, white, black and one yellow accent.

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

    # frosted lit front panel
    st.frost(s, "front")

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

    # monitor screen: dark UI, white lines, one yellow accent (no text)
    x0, y0, x1, y1 = s.box("screen")
    s.fill_noise("screen", (12, 16, 22), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y0 + 3], fill=(52, 58, 68, 255))
    d.line([x0, y0 + 4, x1 - 1, y0 + 4], fill=st.YELLOW)
    for k in range(3):
        d.rectangle([x1 - 5 - k * 4, y0 + 1, x1 - 3 - k * 4, y0 + 2], fill=(190, 196, 204, 255))
    d.rectangle([x0 + 3, y0 + 8, x0 + 15, y1 - 4], fill=(40, 46, 56, 255), outline=(214, 220, 228, 255))
    d.ellipse([x0 + 6, y0 + 10, x0 + 12, y0 + 16], fill=(200, 206, 214, 255))
    d.rectangle([x0 + 5, y0 + 18, x0 + 13, y0 + 21], fill=(200, 206, 214, 255))
    for k in range(3):
        d.rectangle([x0 + 19, y0 + 9 + k * 5, x1 - 4 - (k * 5) % 9, y0 + 11 + k * 5], fill=(170, 176, 184, 255))
    d.rectangle([x1 - 14, y1 - 6, x1 - 3, y1 - 3], fill=(14, 80, 46, 255), outline=(80, 240, 130, 255))

    # emblem plate: black with the yellow officer-at-window pictogram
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

    # nameplate: black plate, white abstract lines, one yellow square
    x0, y0, x1, y1 = s.box("nameplate")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(20, 21, 24, 255), outline=(130, 136, 144, 255))
    d.rectangle([x0 + 3, y0 + 3, x0 + 8, y0 + 8], fill=st.YELLOW)
    d.line([x0 + 12, y0 + 4, x1 - 5, y0 + 4], fill=st.WHITE, width=2)
    d.line([x0 + 12, y0 + 9, x1 - 12, y0 + 9], fill=(150, 154, 160, 255))
    return s


def add_cabinet(m, emblem=True):
    """Cabinet and counter top, identical on booth_desk and booth_counter: steel plinth, steel stiles and rails around a frosted lit front
    panel (north), steel counter edge round a light composite top."""
    m.box("cabinet/toe", (0, 0, 4), (16, 1.5, 16), "steel")
    m.box("cabinet/body", (0, 1.5, 4), (16, 12, 16), "steel_dark", {"north": "front"})
    m.box("cabinet/stile_l", (0, 1.5, 3.8), (1, 12, 4), "steel")
    m.box("cabinet/stile_r", (15, 1.5, 3.8), (16, 12, 4), "steel")
    m.box("cabinet/strip", (1, 11, 3.8), (15, 12, 4), "steel")
    m.box("cabinet/rail", (1, 1.5, 3.8), (15, 2.5, 4), "steel")
    if emblem:
        m.box("cabinet/emblem", (6.5, 4.5, 3.8), (9.5, 7.5, 4), "steel", only("north", "emblem"))
    m.box("top/slab", (0, 12, 0), (16, 14, 16), "steel", {"up": "top", "down": "steel_dark"})


def add_screen(m):
    """The clear glazed passenger screen (steel frame, passport slot, sign, glass); shared with booth_counter so neighbours line up."""
    # slim steel frame and a clear passport slot (x4..12, y14..20; the proxy flies through it at y~15)
    m.box("screen/post_l", (0, 14, 1.5), (1, 30, 3.5), "steel")
    m.box("screen/post_r", (15, 14, 1.5), (16, 30, 3.5), "steel")
    m.box("screen/rail_top", (1, 29, 1.5), (15, 30, 3.5), "steel")
    m.box("screen/slot_header", (3.6, 20, 1.6), (12.4, 20.8, 3.4), "steel")
    m.box("screen/slot_l", (3.6, 14, 1.6), (4, 20, 3.4), "steel")
    m.box("screen/slot_r", (12, 14, 1.6), (12.4, 20, 3.4), "steel")
    m.box("screen/sign", (4, 25, 1.7), (12, 26.6, 2), "graphite", {"north": "sign"})
    both = dict(NO, north="glass", south="glass")
    m.box("glass/upper", (1, 20.8, 2), (15, 29, 3), "glass", both)
    m.box("glass/left", (1, 14, 2), (3.6, 20.8, 3), "glass", both)
    m.box("glass/right", (12.4, 14, 2), (15, 20.8, 3), "glass", both)


def display():
    gui = {"rotation": [30, 225, 0], "translation": [0, -4, 0], "scale": [0.38, 0.38, 0.38]}
    return {"gui": gui, "ground": {"scale": [0.3, 0.3, 0.3]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.4, 0.4, 0.4]},
            "thirdperson_righthand": {"scale": [0.25, 0.25, 0.25]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.3, 0.3, 0.3]}}


def model():
    s = paint()
    m = Model("booth_desk", s)
    add_cabinet(m)

    # passenger side: status lamp (green | red), passport tray and nameplate
    m.box("lamp/green", (4, 12.2, 0), (8, 13.6, 0.5), "graphite", only("north", "lamp_green"))
    m.box("lamp/red", (8, 12.2, 0), (12, 13.6, 0.5), "graphite", only("north", "lamp_red"))
    m.box("tray/plate", (5, 14, 1), (11, 14.1, 5), "graphite", {"up": "tray"})
    m.box("tray/lip_l", (4.6, 14, 1), (5, 14.5, 5), "steel")
    m.box("tray/lip_r", (11, 14, 1), (11.4, 14.5, 5), "steel")
    m.box("tray/lip_back", (4.6, 14, 5), (10, 14.5, 5.4), "steel")
    m.box("nameplate/plate", (11.8, 14, 0.6), (15.4, 15.6, 1.0), "graphite", {"north": "nameplate"}, rot=("x", 22.5, (13.6, 14, 0.8)))

    # officer side: monitor (screen faces south), keyboard, ink pad, rubber stamp
    m.box("monitor/foot", (7, 14, 8.2), (11, 14.5, 11.4), "graphite_light")
    m.box("monitor/neck", (8.4, 14.5, 8.8), (9.6, 16.4, 9.6), "graphite_light")
    m.box("monitor/bezel", (5, 16.4, 8.5), (13, 21.6, 9.5), "graphite_light", {"north": "graphite"})
    m.box("monitor/screen", (5.5, 16.9, 9.5), (12.5, 21.1, 9.6), "screen", only("south", "screen"))
    m.box("keyboard/body", (5.5, 14, 12.4), (12.5, 14.6, 14.8), "graphite_light", {"up": "keys"})
    m.box("ink/pad", (10, 14, 5), (14, 15, 8), "steel_dark", {"up": "ink"})
    red = {"up": "stamp_red", "north": "stamp_red", "east": "stamp_red", "south": "stamp_red", "west": "stamp_red"}
    m.box("stamp/base", (2, 14, 6), (5, 14.7, 9), "rubber", red)
    m.box("stamp/base_rot", (2, 14, 6), (5, 14.75, 9), "rubber", red, rot=("y", 45, (3.5, 14, 7.5)))
    m.box("stamp/handle", (3, 14.75, 7), (4, 17.0, 8), "rubber")
    m.box("stamp/knob", (2.6, 17.0, 6.6), (4.4, 17.8, 8.4), "rubber")

    add_screen(m)

    solid = ["cabinet/*", "top/*", "lamp/*", "tray/*", "nameplate/*", "monitor/*", "keyboard/*", "ink/*", "stamp/*", "screen/*"]
    # The block uses booth_desk (opaque) + booth_desk_glass (translucent) as a multipart blockstate; the item is everything in one model.
    m.options["outputs"] = {
        "booth_desk": {"include": solid, "display": display()},
        "booth_desk_glass": {"include": ["glass/*"], "render_type": "minecraft:translucent"},
        "booth_desk_item": {"include": solid + ["glass/*"], "render_type": "minecraft:translucent", "display": display()},
    }
    return m
