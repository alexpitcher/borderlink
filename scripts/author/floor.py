"""Floor markings: cutout decal tiles for queue and lane guidance (safety yellow / white, language-free). One 512 px sheet with a
5x5-unit region per marking; each tile is stretched over the whole block top. Drawn supersampled with Pillow, original shapes."""
from PIL import Image, ImageDraw, ImageFilter

from .model import Model
from .sheet import Sheet

KINDS = ["arrow", "chevrons", "stop_line", "lane_lines", "centre_dash", "wait_corners", "accessible_bay", "double_arrow", "end_bar"]
YELLOW = (244, 196, 0, 255)
WHITE = (240, 242, 244, 255)
BLUE = (28, 92, 168, 255)


def _tile(kind, n=160):
    ss = 4
    N = n * ss
    img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    u = N / 16.0   # one block pixel

    def poly(pts, c):
        d.polygon([(x * u, y * u) for x, y in pts], fill=c)

    def rect(x0, y0, x1, y1, c):
        d.rectangle([x0 * u, y0 * u, x1 * u - 1, y1 * u - 1], fill=c)

    if kind == "arrow":      # points to the top of the tile (north)
        poly([(8, 1.5), (13, 7.5), (9.6, 7.5), (9.6, 14.5), (6.4, 14.5), (6.4, 7.5), (3, 7.5)], WHITE)
    elif kind == "double_arrow":
        poly([(8, 0.8), (12.4, 5.6), (9.5, 5.6), (9.5, 8), (12.4, 8), (8, 12.8), (3.6, 8), (6.5, 8), (6.5, 5.6), (3.6, 5.6)], WHITE)
    elif kind == "chevrons":
        for y in (2.0, 6.0, 10.0):
            poly([(8, y), (14, y + 4), (14, y + 6.2), (8, y + 2.2), (2, y + 6.2), (2, y + 4)], WHITE)
    elif kind == "stop_line":
        rect(0, 7, 16, 9.4, YELLOW)
        rect(0, 9.4, 16, 9.8, (40, 40, 40, 90))
    elif kind == "lane_lines":
        rect(1.2, 0, 2.6, 16, WHITE)
        rect(13.4, 0, 14.8, 16, WHITE)
    elif kind == "centre_dash":
        for y in (0.5, 8.5):
            rect(7.2, y, 8.8, y + 5, WHITE)
    elif kind == "wait_corners":
        for (cx, cy, sx, sy) in ((1.5, 1.5, 1, 1), (14.5, 1.5, -1, 1), (1.5, 14.5, 1, -1), (14.5, 14.5, -1, -1)):
            rect(min(cx, cx + 5 * sx), min(cy, cy + 1.3 * sy), max(cx, cx + 5 * sx), max(cy, cy + 1.3 * sy), YELLOW)
            rect(min(cx, cx + 1.3 * sx), min(cy, cy + 5 * sy), max(cx, cx + 1.3 * sx), max(cy, cy + 5 * sy), YELLOW)
    elif kind == "accessible_bay":
        rect(0.8, 0.8, 15.2, 15.2, BLUE)
        d.rectangle([0.8 * u, 0.8 * u, 15.2 * u - 1, 15.2 * u - 1], outline=WHITE, width=int(0.5 * u))
        # a seated-figure pictogram: head, torso, seat, wheel and a forward leg (schematic, original)
        d.ellipse([6.6 * u, 3.2 * u, 8.8 * u, 5.4 * u], fill=WHITE)
        d.line([7.7 * u, 5.6 * u, 7.7 * u, 9.6 * u], fill=WHITE, width=int(1.1 * u))
        d.line([7.7 * u, 9.6 * u, 10.8 * u, 9.6 * u], fill=WHITE, width=int(1.1 * u))
        d.line([10.8 * u, 9.6 * u, 11.8 * u, 12.6 * u], fill=WHITE, width=int(1.1 * u))
        d.arc([4.6 * u, 7.4 * u, 11.0 * u, 13.8 * u], 40, 330, fill=WHITE, width=int(0.9 * u))
    elif kind == "end_bar":
        rect(1, 1.5, 15, 3.1, WHITE)
        poly([(8, 5.2), (12, 10.5), (9.4, 10.5), (9.4, 14.8), (6.6, 14.8), (6.6, 10.5), (4, 10.5)], WHITE)
    img = img.resize((n, n), Image.LANCZOS)
    # slight wear: deterministic speckle in the paint alpha so markings are not a flat vector fill
    px = img.load()
    for y in range(n):
        for x in range(n):
            r, g, b, a = px[x, y]
            if a:
                h = (x * 73856093 ^ y * 19349663) & 0xFF
                if h < 9:
                    px[x, y] = (r, g, b, max(0, a - 70))
    return img


def paint():
    s = Sheet("floor", 53, size=512)
    cols = 3
    for i, kind in enumerate(KINDS):
        u, v = (i % cols) * 5.2, (i // cols) * 5.2
        s.region(kind, u, v, 5, 5)
        x0, y0, x1, y1 = s.box(kind)
        s.img.paste(_tile(kind, x1 - x0), (x0, y0))
    return s


def model():
    s = paint()
    m = Model("floor", s)
    m.options["note"] = "Floor decals: a 0.5 px slab per marking; the tile is stretched over the top face. Authored for FACING=NORTH (arrow points north)."
    outs = {}
    for kind in KINDS:
        faces = {f: None for f in ("north", "east", "south", "west", "down")}
        faces["up"] = kind
        m.box(f"{kind}/tile", (0, 0, 0), (16, 0.5, 16), kind, faces)
        outs[f"floor_{kind}"] = {"include": [f"{kind}/*"], "render_type": "minecraft:cutout"}
    m.options["outputs"] = outs
    return m
