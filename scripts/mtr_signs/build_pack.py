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


def both(a, b):
    im, d = canvas()
    for src, ox in ((a, -34), (b, 34)):
        s = src.resize((72, 72), Image.LANCZOS); im.alpha_composite(s, (28 + ox, 28))
    return im


ICONS = {
    "passport": passport(), "egate": egate(), "arrow": arrow(0), "uk": one_flag("uk"), "fr": one_flag("fr"), "eu": one_flag("eu"),
    "fr_eu": two_flags("fr", "eu"), "globe": globe(), "all": both(passport(), globe()),
    "departure": plane(True), "arrival": plane(False),
}

# id, icon, (French, English): the same set exists in a French-first and an English-first order
SIGNS = [
    ("passport_control", "passport", ("Contrôle des passeports", "Passport control")),
    ("departure_passport_control", "passport", ("Contrôle des passeports au départ", "Departure passport control")),
    ("arrival_passport_control", "passport", ("Contrôle des passeports à l'arrivée", "Arrival passport control")),
    ("uk_passports", "uk", ("Passeports britanniques", "UK passports")),
    ("french_passports", "fr", ("Passeports français", "French passports")),
    ("eu_passports", "eu", ("Passeports de l'Union européenne", "EU passports")),
    ("french_eu_passports", "fr_eu", ("Passeports français et européens", "French and EU passports")),
    ("other_passports", "globe", ("Autres passeports", "Other passports")),
    ("all_passports", "all", ("Tous passeports", "All passports")),
    ("border_control", "egate", ("Contrôle aux frontières", "Border control")),
    ("proceed_to_passport_control", "arrow", ("Dirigez-vous vers le contrôle des passeports", "Proceed to passport control")),
    ("international_departures", "departure", ("Départs internationaux", "International departures")),
    ("international_arrivals", "arrival", ("Arrivées internationales", "International arrivals")),
]
BG = "173A63"   # the navy used by the overhead lane sign (C13 wayfinding navy)


def main(out):
    root = os.path.join(out, "assets", "mtr"); tex = os.path.join(out, "assets", "borderlink_signs", "textures", "sign")
    os.makedirs(os.path.join(root, "lang"), exist_ok=True); os.makedirs(tex, exist_ok=True)
    for name, im in ICONS.items(): im.save(os.path.join(tex, name + ".png"))
    signs, lang = [], {}
    for sid, icon, (fr, en) in SIGNS:
        for order, text in (("fr", f"{fr}|{en}"), ("en", f"{en}|{fr}")):
            key = f"sign.borderlink.{sid}_{order}"; lang[key] = text
            for flipped in (False, True):
                signs.append({"id": f"borderlink_{sid}_{order}" + ("_flipped" if flipped else ""),
                              "textureResource": f"borderlink_signs:textures/sign/{icon}.png", "customText": key,
                              "small": False, "flipTexture": flipped, "flipCustomText": flipped, "backgroundColor": BG})
    json.dump({"signs": signs}, open(os.path.join(root, "mtr_custom_resources.json"), "w"), indent=2, ensure_ascii=False)
    for code in ("en_us", "fr_fr", "de_de"):                                    # same bilingual strings in every language file
        json.dump(lang, open(os.path.join(root, "lang", code + ".json"), "w"), indent=2, ensure_ascii=False)
    json.dump({"pack": {"pack_format": 15, "description": "BorderLink border signage for MTR (optional, original artwork)"}}, open(os.path.join(out, "pack.mcmeta"), "w"), indent=2)
    with zipfile.ZipFile(out.rstrip("/") + ".zip", "w", zipfile.ZIP_DEFLATED) as z:
        for dp, _, fs in os.walk(out):
            for f in sorted(fs): z.write(os.path.join(dp, f), os.path.relpath(os.path.join(dp, f), out))
    print(f"{len(signs)} signs, {len(ICONS)} icons -> {out}")


if __name__ == "__main__":
    main(sys.argv[1])
