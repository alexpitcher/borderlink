"""Display icons for the reader screen (white on transparent, tinted by the renderer) and the 1x1 white pixel."""
from PIL import Image, ImageDraw

CELL = 32
COLS, ROWS = 4, 3
SS = 4  # supersample
NAMES = ["contactless", "arrow_up", "check", "cross", "warning", "hourglass", "camera", "person", "arrow_back", "ban", "exclaim", "passport"]
W = (255, 255, 255, 255)


def _icon(name):
    n = CELL * SS
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    k = n / 128.0

    def P(*pts):
        return [(x * k, y * k) for x, y in pts]

    def line(pts, width):
        d.line(P(*pts), fill=W, width=int(width * k), joint="curve")
        for x, y in pts:  # round caps
            r = width * k / 2
            d.ellipse([x * k - r, y * k - r, x * k + r, y * k + r], fill=W)

    if name == "check":
        line([(22, 70), (50, 98), (106, 30)], 16)
    elif name == "cross":
        d.ellipse(P((8, 8), (120, 120)), outline=W, width=int(10 * k))
        line([(40, 40), (88, 88)], 14)
        line([(88, 40), (40, 88)], 14)
    elif name == "arrow_up":
        d.rectangle(P((50, 52), (78, 116)), fill=W)
        d.polygon(P((20, 58), (64, 10), (108, 58)), fill=W)
    elif name == "arrow_back":
        d.rectangle(P((54, 50), (116, 78)), fill=W)
        d.polygon(P((10, 64), (62, 14), (62, 114)), fill=W)
    elif name == "warning":
        d.polygon(P((64, 8), (122, 112), (6, 112)), outline=W, width=int(10 * k))
        d.rectangle(P((57, 44), (71, 80)), fill=W)
        d.ellipse(P((56, 87), (72, 103)), fill=W)
    elif name == "exclaim":
        d.ellipse(P((8, 8), (120, 120)), fill=W)
        d.rectangle(P((56, 30), (72, 74)), fill=(0, 0, 0, 0))
        d.ellipse(P((55, 84), (73, 102)), fill=(0, 0, 0, 0))
    elif name == "hourglass":
        d.rectangle(P((22, 8), (106, 20)), fill=W)
        d.rectangle(P((22, 108), (106, 120)), fill=W)
        d.polygon(P((30, 20), (98, 20), (64, 62)), outline=W, width=int(8 * k))
        d.polygon(P((64, 66), (98, 108), (30, 108)), fill=W)
    elif name == "camera":
        d.rounded_rectangle(P((10, 34), (118, 104)), radius=int(12 * k), fill=W)
        d.rectangle(P((42, 22), (86, 38)), fill=W)
        d.ellipse(P((38, 46), (90, 98)), fill=(0, 0, 0, 0))
        d.ellipse(P((48, 56), (80, 88)), fill=W)
    elif name == "person":
        d.ellipse(P((42, 8), (86, 52)), fill=W)
        d.pieslice(P((16, 62), (112, 158)), 180, 360, fill=W)
    elif name == "ban":
        d.ellipse(P((8, 8), (120, 120)), outline=W, width=int(12 * k))
        line([(30, 98), (98, 30)], 14)
    elif name == "passport":
        d.rounded_rectangle(P((26, 8), (102, 120)), radius=int(8 * k), outline=W, width=int(10 * k))
        d.ellipse(P((46, 30), (82, 66)), outline=W, width=int(8 * k))
        d.rectangle(P((44, 84), (84, 94)), fill=W)
    elif name == "contactless":
        for r in (28, 52, 76):
            d.arc(P((20 - r, 64 - r), (20 + r, 64 + r)), -52, 52, fill=W, width=int(11 * k))
        d.ellipse(P((8, 52), (32, 76)), fill=W)
    return img.resize((CELL, CELL), Image.LANCZOS)


def build(out_icons, out_pixel):
    sheet = Image.new("RGBA", (CELL * COLS, CELL * ROWS), (0, 0, 0, 0))
    for i, name in enumerate(NAMES):
        sheet.paste(_icon(name), ((i % COLS) * CELL, (i // COLS) * CELL))
    sheet.save(out_icons, optimize=False)
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(out_pixel, optimize=False)
