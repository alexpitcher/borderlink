"""The passport booklet: a cloth-bound cover (tinted per country by the item's colour handler), a spine with foil bands,
a block of pages whose edges show on three sides, a foil frame on the front and a satin ribbon bookmark.

Original and procedural: the cloth, paper and foil textures are generated here from a fixed seed. The cover, the foil and the
ribbon are painted near-white/grey on purpose: Minecraft multiplies a face's texture by its tint colour, so ONE model serves every
country (cover colour, foil colour and ribbon colour come from the stack's cosmetic data, never from per-country code). The
emblem and the lettering on the front are drawn at render time by ``client/render/PassportItemRenderer`` from the same data.

Authored so the FRONT cover is the south face (z max) and the spine is the west face (x min). Units are 1/16 block.
"""
from .model import Model
from .sheet import Sheet


def paint(seed=71):
    s = Sheet("passport", seed)
    s.region("cloth", 0, 0, 6, 6)
    s.region("spine", 6, 0, 3, 6)
    s.region("paper", 9, 0, 4, 4)
    s.region("edge", 9, 4, 4, 4)
    s.region("foil", 13, 0, 3, 3)
    s.region("ribbon", 13, 3, 3, 5)
    s.region("hold", 0, 6, 1, 1)
    s.fill_noise("cloth", (222, 222, 222), jitter=3, streak=4)
    d = s.draw()
    # woven cloth: a fine cross-hatch, subtle enough that the tint colour stays the dominant read
    x0, y0, x1, y1 = s.box("cloth")
    for y in range(y0, y1, 2):
        d.line([x0, y, x1 - 1, y], fill=(206, 206, 206, 255))
    for x in range(x0, x1, 2):
        d.line([x, y0, x, y1 - 1], fill=(214, 214, 214, 255))
    x0, y0, x1, y1 = s.box("spine")
    s.fill_noise("spine", (176, 176, 176), jitter=3, streak=3)
    for y in range(y0, y1, 2):
        d.line([x0, y, x1 - 1, y], fill=(164, 164, 164, 255))
    s.fill_noise("paper", (246, 238, 214), jitter=2, streak=1)
    # page edges: many hairlines (the sheets), stained slightly towards the middle
    x0, y0, x1, y1 = s.box("edge")
    s.fill_noise("edge", (240, 230, 204), jitter=1)
    for y in range(y0, y1):
        if (y - y0) % 2 == 0:
            d.line([x0, y, x1 - 1, y], fill=(205, 192, 160, 255))
    # foil: bright, lightly pitted
    s.fill_noise("foil", (250, 250, 250), jitter=5)
    # satin ribbon: lengthwise sheen
    s.fill_noise("ribbon", (232, 232, 232), jitter=2, streak=14, vertical=True)
    d.point(s.tex("hold", 0, 0), fill=(255, 255, 255, 255))
    return s


def model():
    s = paint()
    m = Model("passport", s)
    m.box("cover/back", (3, 1, 7.2), (13, 15, 7.5), "cloth", tint=0)
    m.box("cover/front", (3, 1, 8.5), (13, 15, 8.8), "cloth", tint=0)
    m.box("spine/board", (2.8, 1, 7.2), (3.3, 15, 8.8), "spine", tint=0)
    m.box("pages/block", (3.4, 1.5, 7.5), (12.7, 14.5, 8.5), "paper", {"east": "edge", "up": "edge", "down": "edge"})
    m.box("foil/top", (4, 13.4, 8.8), (12, 13.8, 8.86), "foil", {"north": None, "east": None, "west": None, "up": None, "down": None}, tint=1)
    m.box("foil/bottom", (4, 2.2, 8.8), (12, 2.6, 8.86), "foil", {"north": None, "east": None, "west": None, "up": None, "down": None}, tint=1)
    m.box("foil/left", (4, 2.2, 8.8), (4.4, 13.8, 8.86), "foil", {"north": None, "east": None, "west": None, "up": None, "down": None}, tint=1)
    m.box("foil/right", (11.6, 2.2, 8.8), (12, 13.8, 8.86), "foil", {"north": None, "east": None, "west": None, "up": None, "down": None}, tint=1)
    m.box("foil/spine_top", (2.7, 12.4, 7.4), (3, 12.9, 8.6), "foil", {"north": None, "south": None, "east": None, "up": None, "down": None}, tint=1)
    m.box("foil/spine_bottom", (2.7, 3.1, 7.4), (3, 3.6, 8.6), "foil", {"north": None, "south": None, "east": None, "up": None, "down": None}, tint=1)
    m.box("ribbon/tail", (11, -1.6, 7.9), (11.9, 1.4, 8.1), "ribbon", tint=2)
    gui = {"rotation": [18, -32, 0], "translation": [0, 0, 0], "scale": [0.95, 0.95, 0.95]}
    m.options["outputs"] = {
        "passport": {"include": ["cover/*", "spine/*", "pages/*", "foil/*", "ribbon/*"],
                     "display": {"gui": gui}},
    }
    return m
