#!/usr/bin/env python3
"""Design preview (not a build) of the proposed BorderLink sign size families, drawn to scale in elevation.

Icons are the real pictograms from resourcepacks/borderlink-mtr-signs, text is Barlow SemiBold (MTR draws its own font in game, so widths are
approximate), colours are the existing national palettes. Scale: 1 block = 56 px; a 1.8-block player silhouette and a one-block bar are in every row.
Nothing here is registered in a pack. Usage: python3 scripts/signs/preview_families.py [--out PATH]"""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
ICONS = ROOT / "resourcepacks/borderlink-mtr-signs/assets/borderlink_signs/textures/sign"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
B = 56                                  # px per block
NAVY = (0x17, 0x3A, 0x63); WHITE = (245, 247, 250); BG = (222, 228, 234); INK = (30, 36, 44)
NAT = {"FR": (0x14, 0x26, 0x3C), "GB": (0x13, 0x13, 0x13), "DE": (0x19, 0x33, 0x4F)}


def font(px): return ImageFont.truetype(str(FONT), int(px))
def icon(name, px):
    im = Image.open(ICONS / f"{name}.png").convert("RGBA"); return im.resize((int(px), int(px)), Image.LANCZOS)


def german_flag(sheet, x, y, w):
    """black / red / gold horizontal tricolour, 3:5 proportions (the same colours scripts/totems/build_pack.py uses for flag('de'))"""
    h = w * 0.6; d = ImageDraw.Draw(sheet)
    for i, c in enumerate(((0, 0, 0), (221, 0, 0), (255, 206, 0))): d.rectangle([x, y + h * i / 3, x + w, y + h * (i + 1) / 3 - 1], fill=c)
    d.rectangle([x, y, x + w, y + h], outline=(215, 222, 230), width=1)


def put(sheet, im, x, y): sheet.alpha_composite(im, (int(x), int(y)))


def text_fit(sheet, x, y, text, px, width, fill, align="l"):
    """text squeezed horizontally to fit width, as MTR squeezes sign text"""
    f = font(px); box = f.getbbox(text); w, h = box[2], int(px * 1.35)
    im = Image.new("RGBA", (max(1, w), h), (0, 0, 0, 0)); ImageDraw.Draw(im).text((0, 0), text, font=f, fill=fill)
    if w > width: im = im.resize((max(1, int(width)), h), Image.LANCZOS)
    put(sheet, im, x if align == "l" else x + width - im.width, y)


def cell(d, sheet, x, y, name, size=0.5, small=False, bg=NAVY):
    """one MTR sign cell: 0.5 block square, pictogram at 75 % when 'small'"""
    s = size * B
    d.rectangle([x, y, x + s, y + s], fill=bg)
    ic = s * (0.75 if small else 1.0)
    put(sheet, icon(name, ic), x + (s - ic) / 2, y + (s - ic) / 2)
    return x + s


def label(d, x, y, text, px=13, fill=INK): d.text((x, y), text, font=font(px), fill=fill)


def player(d, x, ground):
    h = 1.8 * B
    d.ellipse([x - 8, ground - h, x + 8, ground - h + 16], fill=(120, 128, 140))
    d.rounded_rectangle([x - 11, ground - h + 17, x + 11, ground - 0.9 * B], radius=6, fill=(120, 128, 140))
    d.rectangle([x - 9, ground - 0.9 * B, x + 9, ground], fill=(120, 128, 140))


X0 = 470


def row(sheet, d, y, title, dims, note, draw, height_blocks):
    h = int(max(height_blocks, 2.1) * B) + 36
    d.rectangle([0, y, sheet.width, y + h], fill=BG if len(ROWS) % 2 == 0 else (231, 236, 241)); ROWS.append(y)
    label(d, 14, y + 10, title, 18, INK)
    words, line, ly = dims.split(" "), "", y + 36
    for wd in words:
        if len(line) + len(wd) > 52: label(d, 14, ly, line, 12, (60, 68, 80)); line, ly = "", ly + 15
        line += wd + " "
    label(d, 14, ly, line, 12, (60, 68, 80)); ly += 22
    for ln in note: label(d, 14, ly, ln, 12, (96, 104, 116)); ly += 15
    ground = y + h - 14
    d.line([X0 - 20, ground, sheet.width - 20, ground], fill=(150, 158, 168), width=1)
    d.rectangle([X0 - 20, ground + 3, X0 - 20 + B, ground + 6], fill=INK)
    label(d, X0 - 20 + B + 6, ground - 3, "= 1 block", 11, (96, 104, 116))
    player(d, sheet.width - 60, ground)
    draw(ground)
    return y + h


ROWS = []
NAV2 = [(0x17, 0x3A, 0x63), (0x2B, 0x4C, 0x7A)]


def k0(t): return t.startswith('Contr')


def build():
    W = 1500
    sheet = Image.new("RGBA", (W, 1700), (255, 255, 255, 255)); d = ImageDraw.Draw(sheet)
    label(d, 14, 10, "BorderLink sign size families: PROPOSED design previews (not built, not in any pack)", 20)
    label(d, 14, 40, "To scale in elevation (1 block = 56 px). Icons are the real pack pictograms; text is Barlow, MTR draws its own font; national palettes unchanged.", 13, (70, 78, 90))
    y = 70
    x0 = X0

    def compact(g):
        x = x0
        for n in ("scan_passport", "exit_right", "platform_access", "passport_control", "international_departures"):
            x = cell(d, sheet, x, g - 0.5 * B - 20, n, small=True) + 6
    y = row(sheet, d, y, "1  Compact", "MTR railway sign, entry flag small=true: 0.375 x 0.375 block pictogram in a 0.5 cell",
            ["Native today (resource pack only)", "Single icon, no text: tight spaces, door", "frames, low corridors"], compact, 0.9)

    def square(g):
        x = x0
        for n in ("passport_control", "border_control", "international_arrivals", "exit", "platform_access", "uk_passports"):
            x = cell(d, sheet, x, g - 0.5 * B - 20, n) + 2
    y = row(sheet, d, y, "2  Square pictogram", "Railway sign, 0.5 x 0.5 block cells in a row of 2 to 7 (1 to 3.5 blocks)",
            ["Native today: icon entries with empty text", "Grouped on one board; same navy cell"], square, 0.9)

    def standard(g):
        top = g - 2.3 * B
        d.rectangle([x0 - 6, top - 4, x0 - 2, g], fill=(120, 128, 140))
        d.rounded_rectangle([x0 - 4, top - 4, x0 + 6 * 0.5 * B + 4, top + 0.5 * B + 8], radius=3, fill=(200, 205, 212))
        x = x0
        for n, t in (("passport_control", "Contrôle des passeports"), ("international_departures", "Départs")):
            x = cell(d, sheet, x, top, n)
            d.rectangle([x, top, x + 2 * 0.5 * B, top + 0.5 * B], fill=NAVY)
            text_fit(sheet, x + 3, top + 4, t, 13, 2 * 0.5 * B - 6, WHITE); text_fit(sheet, x + 3, top + 17, "Passport control" if k0(t) else "Departures", 9, 2 * 0.5 * B - 6, (190, 205, 225))
            x += 2 * 0.5 * B
    y = row(sheet, d, y, "3  Standard overhead", "Railway sign 6 slots (even or odd) = 3 blocks x 0.75 block frame; 7 slots = 3.5 blocks",
            ["Native and in the pack today (560 entries):", "icon cell + two-language text that runs", "into the empty cells to its right"], standard, 1.2)

    def gantry(g):
        top = g - 2.9 * B
        w = 8 * B
        for hx in (x0 + 0.6 * B, x0 + w - 0.6 * B): d.rectangle([hx - 2, top - 70, hx + 2, top], fill=(120, 128, 140))
        d.rectangle([x0 - 10, top - 76, x0 + w + 10, top - 68], fill=(150, 156, 166))
        d.rounded_rectangle([x0, top, x0 + w, top + B], radius=4, fill=NAT["FR"], outline=(220, 226, 232), width=2)
        x = x0 + 10
        x = cell(d, sheet, x, top + 8, "passport_control", size=0.75, bg=NAT["FR"])
        text_fit(sheet, x + 8, top + 5, "Contrôle des passeports", 24, 4.3 * B, WHITE); text_fit(sheet, x + 8, top + 31, "Passport control", 16, 3 * B, (190, 205, 225))
        cell(d, sheet, x0 + w - 0.75 * B - 12, top + 8, "passport_control_right", size=0.75, bg=NAT["FR"])
        cell(d, sheet, x0 + w - 1.5 * B - 18, top + 8, "uk_passports", size=0.75, bg=NAT["FR"])
    y = row(sheet, d, y, "4  Extra-wide suspended (gantry)", "Decoration Object, 8 x 1 block (variants 6 and 10), hangers to the ceiling, 4 mm thick",
            ["New: MTR railway signs stop at 3.5 blocks", "Static texture (no live text), so one object", "per wording and per country"], gantry, 3.9)

    def vertical(g):
        x = x0
        for k, (cap, n) in enumerate([("Exit", "exit"), ("Platform", "platform_access"), ("Passports", "passport_control")]):
            top = g - 2.4 * B
            d.rectangle([x + 0.25 * B - 2, top - 40, x + 0.25 * B + 2, top], fill=(150, 156, 166))
            d.rounded_rectangle([x, top, x + 0.5 * B, top + 2 * B], radius=3, fill=NAVY)
            for j in range(3):
                put(sheet, icon(n, 0.44 * B), x + 0.03 * B, top + 4 + j * 0.62 * B) if j == 0 else None
            lab = Image.new("RGBA", (int(1.3 * B), int(0.5 * B)), (0, 0, 0, 0)); ld = ImageDraw.Draw(lab)
            ld.text((2, 8), cap, font=font(18), fill=WHITE)
            lab = lab.rotate(90, expand=True); put(sheet, lab, x + 0.02 * B, top + 0.6 * B)
            x += 1.1 * B
        # pole-mounted 1 x 2.5 blade
        px = x + 0.4 * B; top = g - 2.5 * B
        d.rectangle([px - 3, top, px + 3, g], fill=(120, 128, 140))
        d.rounded_rectangle([px + 3, top, px + 3 + B, top + 1.4 * B], radius=3, fill=NAT["DE"])
        put(sheet, icon("german_passports", 0.7 * B), px + 3 + 0.15 * B, top + 6)
        text_fit(sheet, px + 8, top + 0.85 * B, "Passkontrolle", 12, B - 10, WHITE); text_fit(sheet, px + 8, top + 1.07 * B, "Passport control", 9, B - 10, (190, 205, 225))
    y = row(sheet, d, y, "5  Vertical", "Blade 0.5 x 2 blocks (hung at right angles) and pole sign 1 x 1.4 blocks at head height",
            ["New: Decoration Objects", "The one-block-wide 1 x 3 totem already exists"], vertical, 3.0)

    def wall(g):
        x = x0
        for code, nm, ttl, sub in (("FR", "welcome_france", "Bienvenue en France", "Welcome to France"), ("GB", "welcome_uk", "Welcome to the UK", "Bienvenue au Royaume-Uni"), ("DE", "welcome_eu", "Willkommen in Deutschland", "Welcome to Germany")):
            top = g - 2.4 * B; w = 4 * B
            d.rounded_rectangle([x, top, x + w, top + 2 * B], radius=4, fill=NAT[code], outline=(215, 222, 230), width=2)
            if code == "DE": german_flag(sheet, x + 12, top + 12 + 0.15 * B, 0.9 * B)      # the national flag, not the EU icon
            else: put(sheet, icon(nm, 0.9 * B), x + 12, top + 12)
            text_fit(sheet, x + 14 + 0.95 * B, top + 14, ttl, 20, w - 0.95 * B - 28, WHITE); text_fit(sheet, x + 14 + 0.95 * B, top + 42, sub, 14, w - 0.95 * B - 28, (190, 205, 225))
            d.line([x + 12, top + 1.1 * B, x + w - 12, top + 1.1 * B], fill=(200, 205, 212), width=1)
            ix = x + 14
            for n in ("passport_control", "exit", "platform_access"):
                ix = cell(d, sheet, ix, top + 1.2 * B, n, size=0.6, bg=NAT[code]) + 8
            x += w + 0.6 * B
    y = row(sheet, d, y, "6  Large wall-mounted", "Decoration Object 4 x 2 blocks (variants 2 x 1 and 6 x 3), 0.06 block deep, flush to a wall",
            ["New: welcome / information panels,", "one per national palette"], wall, 2.6)

    def multi(g):
        top = g - 3.0 * B; x = x0; w = 3.6 * B
        for k, (a, ic, t1, t2) in enumerate((("Départs internationaux", "international_departures_right", "Départs internationaux", "International departures"), ("Arrivées internationales", "international_arrivals_left", "Arrivées internationales", "International arrivals"), ("Sortie", "exit_down", "Sortie", "Exit"))):
            yy = top + k * 0.95 * B
            d.rectangle([x, yy, x + w, yy + 0.9 * B], fill=NAVY, outline=(215, 222, 230), width=1)
            put(sheet, icon(ic, 0.7 * B), x + 8, yy + 0.1 * B)
            text_fit(sheet, x + 0.9 * B, yy + 8, t1, 19, w - 0.9 * B - 10, WHITE); text_fit(sheet, x + 0.9 * B, yy + 33, t2, 13, w - 0.9 * B - 10, (190, 205, 225))
        x += w + 0.7 * B
        for k in range(3):
            d.rectangle([x + k * 1.2 * B, top + 0.3 * B, x + k * 1.2 * B + 1.15 * B, top + 2.5 * B], fill=NAT["GB"], outline=(215, 222, 230))
            put(sheet, icon(("uk_passports", "eu_passports", "other_passports")[k], 0.75 * B), x + k * 1.2 * B + 0.2 * B, top + 0.4 * B)
            text_fit(sheet, x + k * 1.2 * B + 6, top + 1.3 * B, ("UK", "EU", "Other")[k], 22, 1.05 * B, (255, 182, 66)); text_fit(sheet, x + k * 1.2 * B + 6, top + 1.7 * B, "passports", 14, 1.05 * B, (215, 187, 130))
    y = row(sheet, d, y, "7  Multi-panel", "Stacked directory 3.6 x 2.85 blocks (three rows) and a three-up lane header 3.6 x 2.2 blocks",
            ["New: Decoration Objects (modular panels", "that can also be butted together)"], multi, 3.2)
    def options(g):
        x = x0
        # a) double-sided suspended: front (French/English) and back (the reading from the other direction), same hangers
        top = g - 2.9 * B; w = 3.4 * B
        d.rectangle([x - 4, top - 60, x + w + 4, top - 54], fill=(150, 156, 166))
        for hx in (x + 0.4 * B, x + w - 0.4 * B): d.rectangle([hx - 2, top - 56, hx + 2, top], fill=(120, 128, 140))
        for k, (nm, t1, t2) in enumerate((("exit_right", "Sortie", "Exit"), ("exit_left", "Exit", "Sortie"))):
            yy = top + k * 0.62 * B
            d.rounded_rectangle([x, yy, x + w, yy + 0.58 * B], radius=3, fill=NAV2[k], outline=(220, 226, 232), width=1)
            cell(d, sheet, x + 6, yy + 4, nm, size=0.5, bg=NAV2[k]); text_fit(sheet, x + 0.65 * B, yy + 4, t1, 15, w - 0.8 * B, WHITE); text_fit(sheet, x + 0.65 * B, yy + 22, t2, 10, w - 0.8 * B, (190, 205, 225))
        label(d, x, top + 1.3 * B + 6, "double-sided: front / back", 11, (96, 104, 116))
        x += w + 0.7 * B
        # b) directional variants of one pictogram
        for nm, cap in (("exit_left", "left"), ("exit_straight", "ahead"), ("exit_right", "right"), ("exit_down", "down")):
            cell(d, sheet, x, g - 1.4 * B, nm, size=0.6); label(d, x + 2, g - 0.75 * B, cap, 11, (96, 104, 116)); x += 0.7 * B
        x += 0.5 * B
        # c) vertical sign with upright (stacked-letter) text next to the rotated reading
        for k, rot in enumerate((True, False)):
            top2 = g - 2.4 * B
            d.rounded_rectangle([x, top2, x + 0.5 * B, top2 + 2 * B], radius=3, fill=NAVY)
            put(sheet, icon("exit", 0.44 * B), x + 0.03 * B, top2 + 4)
            if rot:
                lab = Image.new("RGBA", (int(1.3 * B), int(0.5 * B)), (0, 0, 0, 0)); ImageDraw.Draw(lab).text((2, 8), "SORTIE", font=font(17), fill=WHITE); put(sheet, lab.rotate(90, expand=True), x + 0.02 * B, top2 + 0.6 * B)
            else:
                for j, ch in enumerate("SORTIE"): d.text((x + 0.17 * B, top2 + 0.62 * B + j * 0.22 * B), ch, font=font(15), fill=WHITE)
            label(d, x - 4, top2 + 2 * B + 4, "rotated" if rot else "upright", 11, (96, 104, 116)); x += 0.9 * B
        x += 0.4 * B
        # d) modular: three 1 x 1 panels butted edge to edge, positioned alongside one another
        top3 = g - 1.6 * B
        for k, nm in enumerate(("passport_control", "international_departures", "platform_access")):
            d.rectangle([x + k * B, top3, x + (k + 1) * B, top3 + B], fill=NAVY, outline=(215, 222, 230), width=1); put(sheet, icon(nm, 0.7 * B), x + k * B + 0.15 * B, top3 + 0.15 * B)
        label(d, x, top3 + B + 4, "modular, butted (1 x 1)", 11, (96, 104, 116))
    y = row(sheet, d, y, "8  Options on any family", "Requested additions: double-sided suspended, left / straight / right / down variants, upright text, modular butting",
            ["Directional entries exist in the pack today", "(_left _right _straight _down). The rest are", "Decoration Object options"], options, 3.9)
    return sheet.crop((0, 0, W, y + 20))


if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default=str(ROOT / "build/preview/sign-families.png")); a = ap.parse_args()
    Path(a.out).parent.mkdir(parents=True, exist_ok=True); build().convert("RGB").save(a.out); print("wrote", a.out)
