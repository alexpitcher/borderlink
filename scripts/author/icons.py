"""Screen icons for the reader and overhead displays: white on transparent, tinted by the renderer. Drawn from the CC0 railway pictogram
pack committed in assets-src/symbols (see its README for provenance); rendering needs cairosvg (authoring only). Also the 1x1 white pixel."""
import io
import os

import cairosvg
from PIL import Image

SYMBOLS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets-src", "symbols", "source-svg")
CELL = 128
STROKE = 2.3  # as drawn in the pack: heavier strokes close the small gaps in passport_scan and id_card
COLS, ROWS = 4, 4
# cell order is the contract with client/ReaderDisplay.java
NAMES = ["passport_scan_clean", "arrow_up", "check", "cross", "warning", "wait", "id_card", "gate",
         "arrow_left", "no_entry", "exit", "passport", "unavailable", "arrow_down", "accessible", None]


# passport_scan's three text lines fuse into a blur at screen size: this is the same scan brackets around a simpler booklet (a derived
# variant for the "scan your passport" prompt; the pack file is left untouched)
DERIVED = {"passport_scan_clean": '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" width="32" height="32" color="#FFFFFF"><g fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round"><path d="M4 11V4H11M21 4H28V11M28 21V28H21M11 28H4V21"/><rect x="11" y="9" width="10" height="14" rx="1.2"/><circle cx="16" cy="16" r="2.4"/></g></svg>'}


def glyph(name, size=CELL, colour="#FFFFFF"):
    """The pictogram as an RGBA image, recoloured through the SVG's root colour attribute (as the pack intends)."""
    if name in DERIVED:
        svg = DERIVED[name]
    else:
        with open(os.path.join(SYMBOLS, name + ".svg"), encoding="utf-8") as f:
            svg = f.read().replace('color="#FFFFFF"', 'color="%s"' % colour).replace('stroke-width="2.3"', 'stroke-width="%s"' % STROKE)
    png = cairosvg.svg2png(bytestring=svg.encode("utf-8"), output_width=size, output_height=size)
    return Image.open(io.BytesIO(png)).convert("RGBA")


def build(out_icons, out_pixel):
    sheet = Image.new("RGBA", (CELL * COLS, CELL * ROWS), (0, 0, 0, 0))
    for i, name in enumerate(NAMES):
        if name:
            sheet.paste(glyph(name), ((i % COLS) * CELL, (i // COLS) * CELL))
    sheet.save(out_icons, optimize=False)
    with open(out_icons + ".mcmeta", "w") as f:   # smooth (linear) sampling: the symbols are scaled to the screen, nearest would stair-step them
        f.write('{\n  "texture": { "blur": true, "clamp": true }\n}\n')
    Image.new("RGBA", (4, 4), (255, 255, 255, 255)).save(out_pixel, optimize=False)
