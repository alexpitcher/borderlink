"""Screen icons for the reader and overhead displays: white on transparent, tinted by the renderer. Drawn from the CC0 railway pictogram
pack committed in assets-src/symbols (see its README for provenance); rendering needs cairosvg (authoring only). Also the 1x1 white pixel."""
import io
import os

import cairosvg
from PIL import Image

SYMBOLS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets-src", "symbols", "source-svg")
CELL = 64
COLS, ROWS = 4, 4
# cell order is the contract with client/ReaderDisplay.java
NAMES = ["passport_scan", "arrow_up", "check", "cross", "warning", "wait", "id_card", "gate",
         "arrow_left", "no_entry", "exit", "passport", "unavailable", "arrow_down", "accessible", None]


def glyph(name, size=CELL, colour="#FFFFFF"):
    """The pictogram as an RGBA image, recoloured through the SVG's root colour attribute (as the pack intends)."""
    with open(os.path.join(SYMBOLS, name + ".svg"), encoding="utf-8") as f:
        svg = f.read().replace('color="#FFFFFF"', 'color="%s"' % colour)
    png = cairosvg.svg2png(bytestring=svg.encode("utf-8"), output_width=size, output_height=size)
    return Image.open(io.BytesIO(png)).convert("RGBA")


def build(out_icons, out_pixel):
    sheet = Image.new("RGBA", (CELL * COLS, CELL * ROWS), (0, 0, 0, 0))
    for i, name in enumerate(NAMES):
        if name:
            sheet.paste(glyph(name), ((i % COLS) * CELL, (i // COLS) * CELL))
    sheet.save(out_icons, optimize=False)
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(out_pixel, optimize=False)
