#!/usr/bin/env python3
"""Draws the visual catalogue of the BorderLink sign objects from the real pack textures (not mock-ups): dimensions to scale, variants, placement.
Usage: python3 scripts/signs/build_catalogue.py [--out DIR]   -> catalogue-1-suspended-wall.png, catalogue-2-vertical-modular-native.png"""
import argparse, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, str(Path(__file__).parent))
import build_objects as B

PX = 64                                   # px per block in the drawings
TEX = B.PACK / "assets" / B.NS / "textures"
BGC = (232, 236, 241); INK = (28, 34, 42); MUTE = (84, 94, 108); LINE = (150, 158, 170)


def F(px, bold=True): return ImageFont.truetype(str(B.LATIN), int(px))


def face(path, i=0, n=1, w_blocks=None, h_blocks=None):
    """one face of an atlas texture (i-th of n faces), scaled to w_blocks x h_blocks"""
    im = Image.open(path).convert("RGB"); fw = (im.width - 8) // n
    f = im.crop((i * fw, 0, (i + 1) * fw, im.height))
    return f.resize((int(w_blocks * PX), int(h_blocks * PX)), Image.LANCZOS)


def para(d, x, y, text, px=15, fill=MUTE, width=520):
    y = int(y)
    f = F(px); line = ""
    for word in text.split(" "):
        if d.textlength(line + word, font=f) > width: d.text((x, y), line, font=f, fill=fill); y += px * 1.35; line = ""
        line += word + " "
    d.text((x, y), line, font=f, fill=fill); return int(y + px * 1.5)


def header(d, y, num, title, dims):
    y = int(y)
    d.text((24, y), f"{num}  {title}", font=F(26), fill=INK); d.text((24, y + 34), dims, font=F(15), fill=MUTE); return y + 66


def block_ruler(d, x, y, blocks):
    d.line([x, y, x + blocks * PX, y], fill=LINE, width=2)
    for i in range(int(blocks) + 1): d.line([x + i * PX, y - 5, x + i * PX, y + 5], fill=LINE, width=2)
    d.text((x + blocks * PX + 8, y - 9), f"{blocks:g} blocks", font=F(13), fill=MUTE)


def page1(out):
    W = 1760; im = Image.new("RGB", (W, 1500), BGC); d = ImageDraw.Draw(im)
    d.text((24, 16), "BorderLink sign objects: catalogue (1 of 2)", font=F(32), fill=INK)
    d.text((24, 58), "Drawn from the real pack textures, 1 block = 64 px. Static wayfinding only: passport eligibility, gate status and passenger information stay live in the existing systems.", font=F(15), fill=MUTE)
    y = header(d, 100, "A", "Suspended gantry, double-faced", "6 / 8 / 10 x 1 block, 0.08 deep, two hanger rods 0.7 long above the sign. 288 objects: 8 countries x 3 widths x 4 wordings x ahead / left / right")
    tx = 520
    for width, code, word, dr in ((6, "fr", "exit", "right"), (8, "gb", "departures", "left"), (10, "de", "passports", "ahead")):
        p = TEX / "gantry" / f"{code}_gantry{width:02d}_{word}_{dr}.png"
        im.paste(face(p, 0, 2, width, 1), (24, y)); d.text((24 + width * PX + 14, y + 18), f"front: {code.upper()} {word} {dr}", font=F(15), fill=INK)
        im.paste(face(p, 1, 2, width, 1), (24, y + 76)); d.text((24 + width * PX + 14, y + 94), "back of the same object (left and right arrows swap, so they point the same real-world way)", font=F(15), fill=MUTE)
        y += 170
    y = para(d, 24, y - 4, "Both faces are separate artwork on one texture, so an arrow points the same real-world way from either side (a left arrow in front is a right arrow behind). Ahead signs read the same from both faces. "
             "Place: Decoration Object, face the sign across the passage, set Translate Y so the rods reach the ceiling (hung from a block at Y+2 under a ceiling at Y+4: +0.3). Rotate Y 90 for a sign along the passage.", 15, MUTE, 1700)
    y = header(d, y + 14, "B", "Wall panels (welcome and border control)", "2x1, 4x2, 6x3 blocks, 0.06 deep, flush to a wall. 48 objects: 8 countries x 3 sizes x 2 wording")
    x = 24
    for size, (wi, hi), code, var in (("2x1", (2, 1), "gb", "welcome"), ("4x2", (4, 2), "de", "welcome"), ("6x3", (6, 3), "lu", "border")):
        im.paste(face(TEX / "wall" / f"{code}_wall{size}_{var}.png", 0, 1, wi, hi), (x, y)); d.text((x, y + hi * PX + 6), f"{size} {code.upper()} {var}", font=F(14), fill=INK); x += wi * PX + 40
    y = int(y + 3 * PX + 34)
    y = para(d, 24, y, "Place: put the object's block against the wall, face away from it, Translate Z -0.47 to sit flush (the panel is 0.06 deep). Pairs of panels butt on any side; the 2x1 carries no icon row.", 15, MUTE, 1700)
    y = header(d, y + 14, "C", "Nine national palettes, one design language", "FR GB DE AT BE IE LU RU SU: background, accent bar, language order (French/English, English/French, German/English, Dutch/French, French/German, Russian/English; Ireland English only)")
    for k, code in enumerate(B.C):
        col, row = k % 2, k // 2
        im.paste(face(TEX / "gantry" / f"{code}_gantry06_exit_right.png", 0, 2, 6, 1).resize((6 * 52, 52)), (24 + col * 420, y + row * 62)); d.text((24 + col * 420 + 6 * 52 + 8, y + row * 62 + 18), code.upper(), font=F(15), fill=INK)
    y += 4 * 62 + 20
    im.crop((0, 0, W, y)).save(out / "catalogue-1-suspended-wall.png")


def page2(out):
    W = 1760; im = Image.new("RGB", (W, 1400), BGC); d = ImageDraw.Draw(im)
    d.text((24, 16), "BorderLink sign objects: catalogue (2 of 2)", font=F(32), fill=INK)
    y = header(d, 70, "D", "Vertical blade, double-faced", "0.75 x 2.5 blocks, 0.06 deep. 64 objects: 8 countries x 4 short words (exit, platforms, tickets, info) x rotated / upright text")
    x = 24
    for code, word, up in (("fr", "exit", True), ("fr", "exit", False), ("de", "platforms", True), ("de", "tickets", False), ("ru", "platforms", True), ("ru", "exit", False), ("gb", "info", True), ("be", "exit", False)):
        im.paste(face(TEX / "blade" / f"{code}_blade_{word}_{'upright' if up else 'rotated'}.png", 0, 1, 0.75, 2.5), (x, y)); d.text((x, int(y + 2.5 * PX + 4)), f"{code.upper()} {'upright' if up else 'rotated'}", font=F(13), fill=INK); x += 100
    y = int(y + 2.5 * PX + 30)
    y = para(d, 24, y, "Upright text stacks capitals one per line (short words only, so it stays readable); rotated text reads bottom to top. Place on the floor (a pole or plinth is up to you), or hang it with Translate Y; Rotate Y turns it to face along a corridor.", 15, MUTE, 1700)
    y = header(d, y + 10, "E", "Modular directory rows and tiles", "Row 4x1, tile 1x1; full-bleed with no frame, so they butt with no gap. 128 rows (8 x 4 wordings x left / right / ahead / down) + 64 tiles (8 x 8 pictograms)")
    rx = 24
    for word, dr in (("passports", "left"), ("departures", "right"), ("arrivals", "ahead"), ("exit", "down")):
        im.paste(face(TEX / "row" / f"at_row_{word}_{dr}.png", 0, 1, 4, 1), (rx, y)); y += PX
    ty = y - 4 * PX
    for i, w in enumerate(("passports", "departures", "arrivals", "exit")):
        im.paste(face(TEX / "tile" / f"at_tile_{w}.png", 0, 1, 1, 1), (24 + 4 * PX + i * PX, ty))
    d.text((24 + 4 * PX + 12, ty + PX + 8), "tiles butt on every side", font=F(14), fill=MUTE)
    y += 10
    y = para(d, 24, y, "Rows are 4 wide and centred on their block: stack them straight down, one block apart. To butt against a 1x1 tile, set the row's Translate X to +0.5 (or -0.5). Each seam carries one separator line, at the bottom of a row; tiles have none. Use the same palette (country code) throughout a directory.", 15, MUTE, 1700)
    y = header(d, y + 10, "F", "MTR native boards: compact and square pictogram cells", "Entries in the existing borderlink-mtr-signs pack (560 now: 112 new). 0.5 block cell, 2 to 7 per board; compact draws the pictogram at 75 % (0.375 block)")
    names = ["passport_control", "exit_right", "platform_access", "international_departures", "scan_passport", "exit_left"]
    base = B.ROOT / "resourcepacks/borderlink-mtr-signs/assets/borderlink_signs/textures/sign"
    for row, (label, scale) in enumerate((("square", 1.0), ("compact", 0.75))):
        d.text((24, y + 18 + row * 70), label, font=F(15), fill=INK)
        for i, n in enumerate(names):
            c = Image.new("RGB", (64, 64), (0x17, 0x3A, 0x63)); ic = Image.open(base / f"{n}.png").convert("RGBA").resize((int(64 * scale), int(64 * scale)), Image.LANCZOS)
            c.paste(ic, ((64 - ic.width) // 2, (64 - ic.height) // 2), ic); im.paste(c, (110 + i * 66, y + row * 70))
    y += 150
    y = para(d, 24, y, "Pick them in MTR's own Railway Sign screen (ids borderlink_<sign>_square / _compact). Existing text entries are unchanged; text flows into the empty cells beside a text entry.", 15, MUTE, 1700)
    y = header(d, y + 10, "G", "Finding a sign in MTR's Decoration Object screen", "592 objects, listed country by country then by family; the screen has a Search box")
    y = para(d, 24, y, "Names read '<COUNTRY> · <family size> · <wording> · <direction>', e.g. 'FR · Gantry 08 · Exit · right', 'DE · Wall panel 4x2 · Welcome', 'RU · Modular row 4x1 · Passport control · down'. "
             "Type the country code ('LU'), then the family ('Gantry 10') or the wording ('Exit') into Search. The colour swatch is the country's panel colour. All suspended gantries and vertical blades are double-faced; wall panels, rows and tiles are single-faced.", 15, MUTE, 1700)
    im.crop((0, 0, W, y + 10)).save(out / "catalogue-2-vertical-modular-native.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--out", type=Path, default=B.ROOT / "docs/evidence/sign-objects"); a = ap.parse_args()
    a.out.mkdir(parents=True, exist_ok=True); page1(a.out); page2(a.out); print("wrote catalogue to", a.out)
