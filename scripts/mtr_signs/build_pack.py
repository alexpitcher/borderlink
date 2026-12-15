#!/usr/bin/env python3
"""Builds the optional BorderLink border-signage resource pack for Minecraft Transit Railway 4.x (static wayfinding signs).
It is a plain resource pack (assets/mtr/mtr_custom_resources.json with a "signs" list, MTR's own custom-sign format); nothing in
the BorderLink jar depends on MTR or on this pack. Icons come from the owner-supplied sheet in assets-src/ai-icons (cut and cleaned here with Pillow); text is MTR's own,
supplied through lang strings of the form "first line|second line" like MTR's built-in bilingual signs.
Usage: build_pack.py <out_dir>   (writes the pack folder and <out_dir>.zip)"""
import json, math, os, sys, zipfile
from PIL import Image, ImageDraw

S = 128
WHITE, NAVY, BLUE, RED, GREEN = (255, 255, 255, 255), (23, 58, 99, 255), (0, 51, 153, 255), (206, 17, 38, 255), (16, 128, 64, 255)
GOLD = (255, 204, 0, 255)


def canvas():
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0)); return im, ImageDraw.Draw(im)


SS = 4   # supersampling: every flag is drawn at 4x and reduced, so edges are clean and strokes are even


def _star(d, cx, cy, r, fill):
    pts = []
    for i in range(10):
        a = math.radians(-90 + i * 36); rr = r if i % 2 == 0 else r * 0.382
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    d.polygon(pts, fill=fill)


def make_flag(kind, w, h):
    """A flag of w x h pixels with a clean 2 px off-white frame; every shape is clipped to the flag's own rectangle."""
    W, H = w * SS, h * SS
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    if kind == "fr":
        for i, c in enumerate([(0, 85, 164, 255), (255, 255, 255, 255), (239, 65, 53, 255)]):
            d.rectangle([W * i // 3, 0, W * (i + 1) // 3, H], fill=c)
    elif kind == "eu":
        d.rectangle([0, 0, W, H], fill=(0, 51, 153, 255))
        r = H / 3.0
        for i in range(12):
            a = math.radians(i * 30); _star(d, W / 2 + r * math.sin(a), H / 2 - r * math.cos(a), H * 0.075, (255, 204, 0, 255))
    elif kind == "uk":
        blue, white, red = (1, 33, 105, 255), (255, 255, 255, 255), (200, 16, 46, 255)
        d.rectangle([0, 0, W, H], fill=blue)
        def diag(width, color, shift=0):
            for (x0, y0, x1, y1) in ((0, 0, W, H), (0, H, W, 0)):
                dx, dy = x1 - x0, y1 - y0; L = math.hypot(dx, dy); nx, ny = -dy / L * width / 2, dx / L * width / 2
                d.polygon([(x0 + nx, y0 + ny), (x0 - nx, y0 - ny), (x1 - nx, y1 - ny), (x1 + nx, y1 + ny)], fill=color)
        diag(H * 0.2, white); diag(H * 0.07, red)
        d.rectangle([0, H * 0.35, W, H * 0.65], fill=white); d.rectangle([W * 0.5 - H * 0.15, 0, W * 0.5 + H * 0.15, H], fill=white)
        d.rectangle([0, H * 0.42, W, H * 0.58], fill=red); d.rectangle([W * 0.5 - H * 0.08, 0, W * 0.5 + H * 0.08, H], fill=red)
    elif kind == "ru":
        for i, c in enumerate([(255, 255, 255, 255), (0, 57, 166, 255), (213, 43, 30, 255)]):
            d.rectangle([0, H * i // 3, W, H * (i + 1) // 3], fill=c)
    mask = Image.new("L", (W, H), 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, W - 1, H - 1], radius=3 * SS, fill=255)
    out = Image.new("RGBA", (W + 4 * SS, H + 4 * SS), (0, 0, 0, 0)); od = ImageDraw.Draw(out)
    od.rounded_rectangle([0, 0, W + 4 * SS - 1, H + 4 * SS - 1], radius=5 * SS, fill=(245, 247, 250, 255))
    out.paste(im, (2 * SS, 2 * SS), mask)
    return out.resize((w + 4, h + 4), Image.LANCZOS)


def one_flag(kind):
    im, _ = canvas(); f = make_flag(kind, 108, 72); im.alpha_composite(f, ((S - f.width) // 2, (S - f.height) // 2)); return im


def two_flags(a, b):
    im, _ = canvas()
    im.alpha_composite(make_flag(a, 78, 52), (4, 14)); im.alpha_composite(make_flag(b, 78, 52), (42, 62)); return im

SYM = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "assets-src", "symbols", "source-svg")
OFFWHITE = "#F5F7FA"


def sym(name, size=128):
    """A pictogram from assets-src/symbols (CC0, see its LICENSE.txt) rendered off-white at size x size."""
    import cairosvg, io
    svg = open(os.path.join(SYM, name + ".svg"), encoding="utf-8").read().replace('color="#FFFFFF"', f'color="{OFFWHITE}"')
    return Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg.encode(), output_width=size, output_height=size))).convert("RGBA")


def globe():
    """Same stroke weight (9 px of 128) and round caps as the symbol pack, drawn at 4x."""
    k = 4; im = Image.new("RGBA", (S * k, S * k), (0, 0, 0, 0)); d = ImageDraw.Draw(im); c = (245, 247, 250, 255); w = 9 * k
    cx = cy = 64 * k; r = 46 * k
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=c, width=w)
    d.ellipse([cx - r * 0.45, cy - r, cx + r * 0.45, cy + r], outline=c, width=w)
    d.line([cx - r + w * 0.4, cy, cx + r - w * 0.4, cy], fill=c, width=w)
    for dy in (-0.5, 0.5):
        yy = cy + dy * r; half = (r * r - (dy * r) ** 2) ** 0.5; d.line([cx - half + w * 0.4, yy, cx + half - w * 0.4, yy], fill=c, width=w)
    return im.resize((S, S), Image.LANCZOS)


def with_arrow(base, arrow_name):
    im = base.resize((84, 84), Image.LANCZOS)
    out, _ = canvas(); out.alpha_composite(im, (6, 6)); out.alpha_composite(sheet_icon(arrow_name, 60, 52), (66, 66)); return out


SHEET = os.path.join(os.path.dirname(SYM), "..", "ai-icons", "sheet.png")
# (left, top, right, bottom) of every icon on the AI sheet, found by projection of the non-background pixels; see assets-src/ai-icons/PROVENANCE.md
ICON_CELLS = {
    "passport": (73, 62, 217, 246), "passport_uk": (274, 62, 416, 246), "passport_fr": (465, 62, 608, 246), "passport_eu": (650, 62, 793, 246),
    "passport_de": (841, 62, 982, 246), "passport_at": (1037, 62, 1181, 246), "passport_be": (74, 272, 218, 454), "passport_ie": (274, 272, 416, 454),
    "passport_lu": (466, 272, 609, 454), "passport_globe": (651, 272, 793, 454),
    "gate": (50, 499, 228, 645), "exit": (511, 499, 625, 645),
    "arrow_left": (71, 688, 202, 832), "arrow_right": (263, 688, 397, 832), "arrow_up": (466, 688, 560, 832), "arrow_down": (642, 688, 737, 832),
    "train": (825, 688, 949, 832), "board": (999, 688, 1206, 832),
    "platform": (56, 855, 252, 1012), "id_globe": (324, 855, 480, 1012), "globe": (556, 855, 714, 1012),
    "flag_uk": (29, 1061, 175, 1169), "flag_fr": (191, 1061, 332, 1169), "flag_eu": (350, 1061, 494, 1169), "flag_de": (511, 1061, 650, 1169),
    "flag_at": (666, 1061, 791, 1169), "flag_be": (807, 1061, 927, 1169), "flag_ie": (944, 1061, 1071, 1169), "flag_lu": (1087, 1061, 1224, 1169),
}


def sheet_icon(name, size=S, fit=116):
    """One icon from the AI sheet: background removed (alpha from the distance to the sheet's navy, colour un-mixed), fitted into size x size."""
    import numpy as np
    src = Image.open(SHEET).convert("RGB"); bg = np.array(src.getpixel((5, 5)), dtype=float)
    l, t, r, b = ICON_CELLS[name]; a = np.asarray(src.crop((l - 8, t - 8, r + 9, b + 9)), dtype=float)
    diff = a - bg; alpha = np.clip(np.abs(diff).max(2) / 120.0, 0, 1)
    rgb = np.clip(bg + diff / np.maximum(alpha, 0.05)[..., None], 0, 255)
    rgb[alpha < 0.05] = 255
    im = Image.fromarray(np.dstack([rgb, alpha * 255]).astype("uint8"), "RGBA")
    k = fit / max(im.size); im = im.resize((max(1, round(im.width * k)), max(1, round(im.height * k))), Image.LANCZOS)
    out, _ = canvas(); out.alpha_composite(im, ((size - im.width) // 2, (size - im.height) // 2)); return out


def two_sheet_flags(a, b):
    """Two flags, the second down and to the right of the first (each fitted to 84 px, then shifted about the canvas centre)."""
    out, _ = canvas()
    for name, (dx, dy) in ((a, (-20, -26)), (b, (20, 26))):
        icon = sheet_icon(name, fit=84)
        layer = Image.new("RGBA", (S, S), (0, 0, 0, 0)); layer.paste(icon, (dx, dy)); out.alpha_composite(layer)
    return out


def ru_flag():
    im, _ = canvas(); f = make_flag("ru", 104, 70); im.alpha_composite(f, ((S - f.width) // 2, (S - f.height) // 2)); return im


def ru_passport():
    """The sheet's plain passport with a drawn Russian flag tab at its foot, like the sheet's national passports."""
    im = sheet_icon("passport")
    ImageDraw.Draw(im).rectangle([34, 84, 94, 116], fill=(0, 0, 0, 0))   # the plain passport's foot line, replaced by the flag tab
    f = make_flag("ru", 50, 30); im.alpha_composite(f, ((S - f.width) // 2, 84)); return im


BASES = {
    "passport": lambda: sheet_icon("passport"), "scan": lambda: sym("passport_scan"), "gate": lambda: sheet_icon("gate"), "exit": lambda: sheet_icon("exit"),
    "platform": lambda: sheet_icon("platform"), "departures": lambda: sheet_icon("board"), "arrivals": lambda: sheet_icon("train"), "train": lambda: sheet_icon("train"),
    "uk": lambda: sheet_icon("flag_uk"), "fr": lambda: sheet_icon("flag_fr"), "eu": lambda: sheet_icon("flag_eu"), "fr_eu": lambda: two_sheet_flags("flag_fr", "flag_eu"),
    "globe": lambda: sheet_icon("passport_globe"), "all": lambda: sheet_icon("id_globe"),
    "p_uk": lambda: sheet_icon("passport_uk"), "p_fr": lambda: sheet_icon("passport_fr"), "p_eu": lambda: sheet_icon("passport_eu"),
    "p_de": lambda: sheet_icon("passport_de"), "p_at": lambda: sheet_icon("passport_at"), "p_be": lambda: sheet_icon("passport_be"),
    "p_ie": lambda: sheet_icon("passport_ie"), "p_lu": lambda: sheet_icon("passport_lu"),
    "ru": ru_flag, "p_ru": ru_passport,
}
DIRS = {"straight": "arrow_up", "left": "arrow_left", "right": "arrow_right", "down": "arrow_down"}   # sheet arrows

# id, base icon, FR, EN, DE. Direction variants (straight/left/right/down) are produced for the wayfinding signs flagged True.
SIGNS = [
    ("passport_control", "passport", "Contrôle des passeports", "Passport control", "Passkontrolle", True),
    ("uk_border", "uk", "Frontière britannique", "UK Border", "Britische Grenze", False),
    ("border_control", "gate", "Contrôle aux frontières", "Border control", "Grenzkontrolle", True),
    ("departure_passport_control", "passport", "Contrôle des passeports au départ", "Departure passport control", "Passkontrolle bei der Ausreise", False),
    ("arrival_passport_control", "passport", "Contrôle des passeports à l'arrivée", "Arrival passport control", "Passkontrolle bei der Einreise", False),
    ("uk_passports", "p_uk", "Passeports britanniques", "UK passports", "Britische Pässe", False),
    ("french_passports", "p_fr", "Passeports français", "French passports", "Französische Pässe", False),
    ("eu_passports", "p_eu", "Passeports de l'Union européenne", "EU passports", "EU-Pässe", False),
    ("french_eu_passports", "fr_eu", "Passeports français et européens", "French and EU passports", "Französische und EU-Pässe", False),
    ("other_passports", "globe", "Autres passeports", "Other passports", "Andere Pässe", False),
    ("all_passports", "all", "Tous passeports", "All passports", "Alle Pässe", False),
    ("international_departures", "departures", "Départs internationaux", "International departures", "Internationale Abfahrten", True),
    ("international_arrivals", "arrivals", "Arrivées internationales", "International arrivals", "Internationale Ankünfte", True),
    ("exit", "exit", "Sortie", "Exit", "Ausgang", True),
    ("platform_access", "platform", "Accès aux quais", "Platform access", "Zugang zu den Gleisen", True),
    ("german_passports", "p_de", "Passeports allemands", "German passports", "Deutsche Pässe", False),
    ("austrian_passports", "p_at", "Passeports autrichiens", "Austrian passports", "Österreichische Pässe", False),
    ("belgian_passports", "p_be", "Passeports belges", "Belgian passports", "Belgische Pässe", False),
    ("irish_passports", "p_ie", "Passeports irlandais", "Irish passports", "Irische Pässe", False),
    ("luxembourg_passports", "p_lu", "Passeports luxembourgeois", "Luxembourg passports", "Luxemburgische Pässe", False),
    ("scan_passport", "scan", "Présentez votre passeport", "Scan passport", "Reisepass scannen", False),
    # welcome / decoration signs
    ("welcome_uk", "uk", "Bienvenue au Royaume-Uni", "Welcome to the United Kingdom", "Willkommen im Vereinigten Königreich", False),
    ("welcome_uk_border", "uk", "Bienvenue à la frontière britannique", "Welcome to the UK border", "Willkommen an der britischen Grenze", False),
    ("welcome_france", "fr", "Bienvenue en France", "Welcome to France", "Willkommen in Frankreich", False),
    ("welcome_french_border", "fr", "Bienvenue à la frontière française", "Welcome to the French border", "Willkommen an der französischen Grenze", False),
    ("french_border", "fr", "Frontière française", "French border", "Französische Grenze", False),
    ("welcome_eu", "eu", "Bienvenue dans l'Union européenne", "Welcome to the European Union", "Willkommen in der Europäischen Union", False),
    ("have_passport_ready", "passport", "Préparez votre passeport", "Have your passport ready", "Halten Sie Ihren Reisepass bereit", False),
    ("safe_journey", "train", "Bon voyage", "Have a safe journey", "Gute Reise", False),
    ("russian_passports", "p_ru", "Passeports russes", "Russian passports", "Russische Pässe", False),
    ("welcome_russia", "ru", "Bienvenue en Russie", "Welcome to Russia", "Willkommen in Russland", False),
    ("russian_border", "ru", "Frontière russe", "Russian border", "Russische Grenze", False),
]
# Russian text for every sign, for the Russian-first order (_ru: Russian, then English). Unreviewed by a native speaker.
RU = {
    "passport_control": "Паспортный контроль", "uk_border": "Граница Великобритании", "border_control": "Пограничный контроль",
    "departure_passport_control": "Паспортный контроль на выезд", "arrival_passport_control": "Паспортный контроль на въезд",
    "uk_passports": "Паспорта Великобритании", "french_passports": "Паспорта Франции", "eu_passports": "Паспорта Евросоюза",
    "french_eu_passports": "Паспорта Франции и ЕС", "other_passports": "Другие паспорта", "all_passports": "Все паспорта",
    "international_departures": "Международные отправления", "international_arrivals": "Международные прибытия", "exit": "Выход",
    "platform_access": "Выход к поездам", "german_passports": "Паспорта Германии", "austrian_passports": "Паспорта Австрии",
    "belgian_passports": "Паспорта Бельгии", "irish_passports": "Паспорта Ирландии", "luxembourg_passports": "Паспорта Люксембурга",
    "scan_passport": "Сканируйте паспорт", "welcome_uk": "Добро пожаловать в Великобританию",
    "welcome_uk_border": "Добро пожаловать на границу Великобритании", "welcome_france": "Добро пожаловать во Францию",
    "welcome_french_border": "Добро пожаловать на границу Франции", "french_border": "Граница Франции",
    "welcome_eu": "Добро пожаловать в Европейский союз", "have_passport_ready": "Приготовьте паспорт", "safe_journey": "Счастливого пути",
    "russian_passports": "Паспорта России", "welcome_russia": "Добро пожаловать в Россию", "russian_border": "Граница России",
}
# territory orders: French territory French first, UK territory English first (French second), German territory German first
ORDERS = {"fr": lambda fr, en, de: f"{fr}|{en}", "uk": lambda fr, en, de: f"{en}|{fr}", "de": lambda fr, en, de: f"{de}|{en}",
          "ru": None}   # Russian-first: RU[sign id], then English
BG = "173A63"   # navy, the overhead lane sign's panel colour


def main(out, regen_icons=False):
    import shutil
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import sign_families

    existing_sign_tex = {}
    old_tex_dir = os.path.join(out, "assets", "borderlink_signs", "textures", "sign")
    if not regen_icons and os.path.isdir(old_tex_dir):
        for fn in os.listdir(old_tex_dir):
            if fn.endswith(".png"):
                existing_sign_tex[fn] = open(os.path.join(old_tex_dir, fn), "rb").read()
    elif not regen_icons:
        repo_tex_dir = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))),
                                    "resourcepacks", "borderlink-mtr-signs", "assets", "borderlink_signs", "textures", "sign")
        if os.path.isdir(repo_tex_dir):
            for fn in os.listdir(repo_tex_dir):
                if fn.endswith(".png"):
                    existing_sign_tex[fn] = open(os.path.join(repo_tex_dir, fn), "rb").read()

    root = os.path.join(out, "assets", "mtr"); tex = os.path.join(out, "assets", "borderlink_signs", "textures", "sign")
    for d in (os.path.join(out, "assets"),):
        if os.path.isdir(d):
            shutil.rmtree(d)
    os.makedirs(os.path.join(root, "lang"), exist_ok=True); os.makedirs(tex, exist_ok=True)
    signs, lang, icon_names = [], {}, []
    for sid, base, fr, en, de, directional in SIGNS:
        variants = [("", None)] + ([(f"_{n}", a) for n, a in DIRS.items()] if directional else [])
        for suffix, arrow in variants:
            fname = f"{sid}{suffix}.png"
            icon_names.append(f"{sid}{suffix}")
            if fname in existing_sign_tex:
                open(os.path.join(tex, fname), "wb").write(existing_sign_tex[fname])
            else:
                icon = BASES[base]() if arrow is None else with_arrow(BASES[base](), arrow)
                icon.save(os.path.join(tex, fname))
            for order, make in ORDERS.items():
                key = f"sign.borderlink.{sid}{suffix}_{order}"; lang[key] = f"{RU[sid]}|{en}" if order == "ru" else make(fr, en, de)
                for flipped in (False, True):
                    signs.append({"id": f"borderlink_{sid}{suffix}_{order}" + ("_flipped" if flipped else ""),
                                  "textureResource": f"borderlink_signs:textures/sign/{sid}{suffix}.png", "customText": key,
                                  "small": False, "flipTexture": False, "flipCustomText": flipped, "backgroundColor": BG})

    sign_families.append_sign_families(signs, icon_names)
    objects = sign_families.generate_objects(out, lang)

    with open(os.path.join(root, "mtr_custom_resources.json"), "w", encoding="utf-8") as fh:
        json.dump({"signs": signs, "objects": objects}, fh, indent=2, ensure_ascii=False)
        fh.write("\n")
    for code in ("en_us", "fr_fr", "de_de", "ru_ru"):
        with open(os.path.join(root, "lang", code + ".json"), "w", encoding="utf-8") as fh:
            json.dump(lang, fh, indent=2, ensure_ascii=False)
            fh.write("\n")
    with open(os.path.join(out, "pack.mcmeta"), "w", encoding="utf-8") as fh:
        json.dump({"pack": {"pack_format": 15, "description": "BorderLink border signage & sign families for MTR"}}, fh, indent=2)
        fh.write("\n")
    zp = out.rstrip("/") + ".zip"
    if os.path.exists(zp): os.remove(zp)
    print(f"{len(signs)} signs, {len(icon_names)} icons, {len(objects)} objects -> {out}")


def check_pack(out):
    import tempfile
    from pathlib import Path
    out_p = Path(out)
    with tempfile.TemporaryDirectory() as tmp:
        exp_p = Path(tmp)
        main(str(exp_p), regen_icons=False)
        exp_files = {p.relative_to(exp_p) for p in exp_p.rglob("*") if p.is_file()}
        cur_files = {p.relative_to(out_p) for p in out_p.rglob("*") if p.is_file()}
        changed = exp_files ^ cur_files
        for rel in exp_files - changed:
            if rel.suffix == ".png":
                with Image.open(exp_p / rel) as a, Image.open(out_p / rel) as b:
                    if a.size != b.size or a.mode != b.mode or a.tobytes() != b.tobytes():
                        changed.add(rel)
            elif (exp_p / rel).read_bytes() != (out_p / rel).read_bytes():
                changed.add(rel)
        if changed:
            raise SystemExit("MTR sign pack differs from generator: " + ", ".join(map(str, sorted(changed))))
    print(f"Verified {len(exp_files)} files in {out_p}")


if __name__ == "__main__":
    import argparse
    default_out = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "resourcepacks", "borderlink-mtr-signs")
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("out", nargs="?", default=default_out)
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--regen-icons", action="store_true")
    args = ap.parse_args()
    if args.check:
        check_pack(args.out)
    else:
        main(args.out, regen_icons=args.regen_icons)
