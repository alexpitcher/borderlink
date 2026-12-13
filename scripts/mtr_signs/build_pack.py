#!/usr/bin/env python3
"""Builds the optional BorderLink border-signage resource pack for Minecraft Transit Railway 4.x (static wayfinding signs).
It is a plain resource pack (assets/mtr/mtr_custom_resources.json with a "signs" list, MTR's own custom-sign format); nothing in
the BorderLink jar depends on MTR or on this pack. All icons are original drawings made here (Pillow); text is MTR's own,
supplied through lang strings of the form "first line|second line" like MTR's built-in bilingual signs.
Usage: build_pack.py <out_dir>   (writes the pack folder and <out_dir>.zip)"""
import json, math, os, sys, zipfile
from PIL import Image, ImageDraw

S = 128
WHITE, NAVY, BLUE, RED, GREEN = (255, 255, 255, 255), (23, 58, 99, 255), (0, 51, 153, 255), (206, 17, 38, 255), (16, 128, 64, 255)
GOLD = (255, 204, 0, 255)


def canvas():
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0)); return im, ImageDraw.Draw(im)


def passport():
    im, d = canvas()
    d.rounded_rectangle([30, 10, 98, 118], radius=8, fill=WHITE)
    d.rounded_rectangle([36, 16, 92, 112], radius=5, outline=NAVY, width=3)
    d.ellipse([46, 38, 82, 74], outline=NAVY, width=4)
    d.line([46, 56, 82, 56], fill=NAVY, width=3); d.line([64, 38, 64, 74], fill=NAVY, width=3)
    d.rectangle([46, 86, 82, 94], fill=NAVY)
    return im


def egate():
    im, d = canvas()
    d.rectangle([14, 20, 34, 112], fill=WHITE); d.rectangle([94, 20, 114, 112], fill=WHITE)      # the two door housings
    d.rectangle([34, 62, 94, 70], fill=WHITE)                                                    # the closed bar
    d.polygon([(64, 12), (44, 40), (84, 40)], fill=WHITE)                                         # arrow through the gate
    d.rectangle([58, 38, 70, 56], fill=WHITE)
    return im


def arrow(angle):
    im, d = canvas()
    pts = [(64, 12), (112, 66), (82, 66), (82, 116), (46, 116), (46, 66), (16, 66)]
    c = (64, 64); a = math.radians(angle)
    rot = [(c[0] + (x - c[0]) * math.cos(a) - (y - c[1]) * math.sin(a), c[1] + (x - c[0]) * math.sin(a) + (y - c[1]) * math.cos(a)) for x, y in pts]
    d.polygon(rot, fill=WHITE); return im


def flag(kind, d, x0, y0, w, h):
    d.rectangle([x0 - 2, y0 - 2, x0 + w + 2, y0 + h + 2], fill=WHITE)
    if kind == "fr":
        for i, c in enumerate([BLUE, WHITE, RED]): d.rectangle([x0 + w * i // 3, y0, x0 + w * (i + 1) // 3 - 1, y0 + h], fill=c)
        d.rectangle([x0, y0, x0 + w, y0 + h], outline=(120, 130, 140, 255))
    elif kind == "eu":
        d.rectangle([x0, y0, x0 + w, y0 + h], fill=BLUE)
        cx, cy, r = x0 + w / 2, y0 + h / 2, h * 0.34
        for i in range(12):
            a = math.radians(i * 30)
            d.ellipse([cx + r * math.sin(a) - 2.2, cy - r * math.cos(a) - 2.2, cx + r * math.sin(a) + 2.2, cy - r * math.cos(a) + 2.2], fill=GOLD)
    elif kind == "uk":
        d.rectangle([x0, y0, x0 + w, y0 + h], fill=(1, 33, 105, 255))
        d.line([x0, y0, x0 + w, y0 + h], fill=WHITE, width=int(h * .22)); d.line([x0, y0 + h, x0 + w, y0], fill=WHITE, width=int(h * .22))
        d.line([x0, y0, x0 + w, y0 + h], fill=RED, width=int(h * .08)); d.line([x0, y0 + h, x0 + w, y0], fill=RED, width=int(h * .08))
        d.rectangle([x0, y0 + h * .36, x0 + w, y0 + h * .64], fill=WHITE); d.rectangle([x0 + w * .4, y0, x0 + w * .6, y0 + h], fill=WHITE)
        d.rectangle([x0, y0 + h * .42, x0 + w, y0 + h * .58], fill=RED); d.rectangle([x0 + w * .44, y0, x0 + w * .56, y0 + h], fill=RED)


def one_flag(kind):
    im, d = canvas(); flag(kind, d, 12, 30, 104, 68); return im


def two_flags(a, b):
    im, d = canvas(); flag(a, d, 6, 22, 66, 44); flag(b, d, 56, 62, 66, 44); return im


def globe():
    im, d = canvas()
    d.ellipse([14, 14, 114, 114], outline=WHITE, width=7)
    d.ellipse([44, 14, 84, 114], outline=WHITE, width=5)
    d.line([14, 64, 114, 64], fill=WHITE, width=5); d.line([24, 38, 104, 38], fill=WHITE, width=4); d.line([24, 90, 104, 90], fill=WHITE, width=4)
    return im


def plane(up):
    im, d = canvas()
    d.polygon([(64, 8), (74, 50), (118, 78), (118, 90), (74, 76), (70, 104), (86, 116), (86, 122), (64, 116), (42, 122), (42, 116), (58, 104), (54, 76), (10, 90), (10, 78), (54, 50)], fill=WHITE)
    return im if up else im.transpose(Image.FLIP_TOP_BOTTOM)


SYM = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "assets-src", "symbols", "source-svg")
OFFWHITE = "#F5F7FA"


def sym(name, size=128):
    """A pictogram from assets-src/symbols (CC0, see its LICENSE.txt) rendered off-white at size x size."""
    import cairosvg, io
    svg = open(os.path.join(SYM, name + ".svg"), encoding="utf-8").read().replace('color="#FFFFFF"', f'color="{OFFWHITE}"')
    return Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg.encode(), output_width=size, output_height=size))).convert("RGBA")


def globe():
    im, d = canvas()
    d.ellipse([14, 14, 114, 114], outline=WHITE, width=7)
    d.ellipse([44, 14, 84, 114], outline=WHITE, width=5)
    d.line([14, 64, 114, 64], fill=WHITE, width=5); d.line([24, 38, 104, 38], fill=WHITE, width=4); d.line([24, 90, 104, 90], fill=WHITE, width=4)
    return im


def with_arrow(base, arrow_name):
    im = base.resize((84, 84), Image.LANCZOS)
    out, _ = canvas(); out.alpha_composite(im, (6, 6)); out.alpha_composite(sym(arrow_name, 60), (66, 66)); return out


BASES = {
    "passport": lambda: sym("passport"), "scan": lambda: sym("passport_scan"), "gate": lambda: sym("gate"), "exit": lambda: sym("exit"),
    "platform": lambda: sym("platform"), "departures": lambda: sym("departures"), "arrivals": lambda: sym("arrivals"),
    "uk": lambda: one_flag("uk"), "fr": lambda: one_flag("fr"), "eu": lambda: one_flag("eu"), "fr_eu": lambda: two_flags("fr", "eu"), "globe": globe,
}
DIRS = {"straight": "arrow_up", "left": "arrow_left", "right": "arrow_right", "down": "arrow_down"}

# id, base icon, FR, EN, DE. Direction variants (straight/left/right/down) are produced for the wayfinding signs flagged True.
SIGNS = [
    ("passport_control", "passport", "Contrôle des passeports", "Passport control", "Passkontrolle", True),
    ("uk_border", "uk", "Frontière britannique", "UK Border", "Britische Grenze", False),
    ("border_control", "gate", "Contrôle aux frontières", "Border control", "Grenzkontrolle", True),
    ("departure_passport_control", "passport", "Contrôle des passeports au départ", "Departure passport control", "Passkontrolle bei der Ausreise", False),
    ("arrival_passport_control", "passport", "Contrôle des passeports à l'arrivée", "Arrival passport control", "Passkontrolle bei der Einreise", False),
    ("uk_passports", "uk", "Passeports britanniques", "UK passports", "Britische Pässe", False),
    ("french_passports", "fr", "Passeports français", "French passports", "Französische Pässe", False),
    ("eu_passports", "eu", "Passeports de l'Union européenne", "EU passports", "EU-Pässe", False),
    ("french_eu_passports", "fr_eu", "Passeports français et européens", "French and EU passports", "Französische und EU-Pässe", False),
    ("other_passports", "globe", "Autres passeports", "Other passports", "Andere Pässe", False),
    ("all_passports", "passport", "Tous passeports", "All passports", "Alle Pässe", False),
    ("international_departures", "departures", "Départs internationaux", "International departures", "Internationale Abfahrten", True),
    ("international_arrivals", "arrivals", "Arrivées internationales", "International arrivals", "Internationale Ankünfte", True),
    ("exit", "exit", "Sortie", "Exit", "Ausgang", True),
    ("platform_access", "platform", "Accès aux quais", "Platform access", "Zugang zu den Gleisen", True),
    ("scan_passport", "scan", "Présentez votre passeport", "Scan passport", "Reisepass scannen", False),
]
# territory orders: French territory French first, UK territory English first (French second), German territory German first
ORDERS = {"fr": lambda fr, en, de: f"{fr}|{en}", "uk": lambda fr, en, de: f"{en}|{fr}", "de": lambda fr, en, de: f"{de}|{en}"}
BG = "173A63"   # navy, the overhead lane sign's panel colour


def main(out):
    root = os.path.join(out, "assets", "mtr"); tex = os.path.join(out, "assets", "borderlink_signs", "textures", "sign")
    for d in (os.path.join(out, "assets"),):
        if os.path.isdir(d):
            import shutil; shutil.rmtree(d)
    os.makedirs(os.path.join(root, "lang"), exist_ok=True); os.makedirs(tex, exist_ok=True)
    signs, lang, icons = [], {}, 0
    for sid, base, fr, en, de, directional in SIGNS:
        variants = [("", None)] + ([(f"_{n}", a) for n, a in DIRS.items()] if directional else [])
        for suffix, arrow in variants:
            icon = BASES[base]() if arrow is None else with_arrow(BASES[base](), arrow)
            icon.save(os.path.join(tex, f"{sid}{suffix}.png")); icons += 1
            for order, make in ORDERS.items():
                key = f"sign.borderlink.{sid}{suffix}_{order}"; lang[key] = make(fr, en, de)
                for flipped in (False, True):
                    signs.append({"id": f"borderlink_{sid}{suffix}_{order}" + ("_flipped" if flipped else ""),
                                  "textureResource": f"borderlink_signs:textures/sign/{sid}{suffix}.png", "customText": key,
                                  "small": False, "flipTexture": flipped, "flipCustomText": flipped, "backgroundColor": BG})
    json.dump({"signs": signs}, open(os.path.join(root, "mtr_custom_resources.json"), "w"), indent=2, ensure_ascii=False)
    for code in ("en_us", "fr_fr", "de_de"):
        json.dump(lang, open(os.path.join(root, "lang", code + ".json"), "w"), indent=2, ensure_ascii=False)
    json.dump({"pack": {"pack_format": 15, "description": "BorderLink border signage for MTR (optional, original artwork)"}}, open(os.path.join(out, "pack.mcmeta"), "w"), indent=2)
    zp = out.rstrip("/") + ".zip"
    if os.path.exists(zp): os.remove(zp)
    print(f"{len(signs)} signs, {icons} icons -> {out}")


if __name__ == "__main__":
    main(sys.argv[1])
