#!/usr/bin/env python3
"""Generates the optional BorderLink sign-objects pack: static wayfinding signs for MTR's Decoration Object block (mtrsteamloco:eye_candy).

Families (see docs/guides/sign-objects.md and the catalogue in docs/evidence/sign-objects/):
  gantry   suspended 6 / 8 / 10 x 1 blocks, DOUBLE-FACED, two hanger rods; the back face is its own artwork so arrows point the same real-world way
  wall     flush wall panels 2x1 / 4x2 / 6x3 (welcome and border-control information)
  blade    vertical 0.75 x 2.5 double-faced blade/pole sign with short text, rotated or upright
  row      modular directory row 4 x 1, full-bleed so rows stack with no gap and no doubled frame
  tile     modular pictogram tile 1 x 1, full-bleed, butts on every side
Nine national palettes (FR GB DE AT BE IE LU RU, and SU for the historical Soviet Union). Text is static wayfinding only: passport eligibility, gate status and passenger information stay
dynamic in the existing BorderLink / MTR systems. Pictograms: assets-src/symbols (CC0); text: Barlow SemiBold (PT Sans Bold for Cyrillic), both in assets-src/fonts.
Usage: build_objects.py [out_dir] [--check]"""
import argparse, io, json, tempfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacks/borderlink-sign-objects"
NS = "borderlink_sign_objects"
SYM = ROOT / "assets-src/symbols/source-svg"
LATIN, CYR = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf", ROOT / "assets-src/fonts/PTSans-Bold.ttf"
OFF = (245, 247, 250); SUB = (190, 205, 225); ROD = (128, 136, 148)
FLIP_V = True      # OBJ v is up, image y is down (same as the totem pack)

# country: (colour, accent, language of line 1, language of line 2 or None)
C = {"fr": ("14263C", (239, 65, 53), "fr", "en"), "gb": ("131313", (255, 182, 66), "en", "fr"), "de": ("19334F", (255, 206, 0), "de", "en"),
     "at": ("202A36", (237, 41, 57), "at", "en"), "be": ("192638", (253, 218, 36), "be", "fr"), "ie": ("102C29", (255, 136, 62), "ie", None),
     "lu": ("102A40", (0, 161, 222), "lu", "de"), "ru": ("14244A", (213, 43, 30), "ru", "en"),
     "su": ("5A1519", (230, 184, 58), "ru", "en")}   # the historical Soviet Union (SUN, #106): Russian first, dark crimson with gold, like the MPS boards and totems
NAMES = {"fr": "France", "gb": "United Kingdom", "de": "Germany", "at": "Austria", "be": "Belgium", "ie": "Ireland", "lu": "Luxembourg", "ru": "Russia", "su": "Soviet Union"}
# Words per language variant. be = Dutch (first line) with French as the second line; lu = French with German; ie = English only (Irish needs a native review, not shipped).
T = {
    "passports": {"en": "Passport control", "fr": "Contrôle des passeports", "de": "Passkontrolle", "at": "Passkontrolle", "be": "Paspoortcontrole", "ie": "Passport control", "lu": "Contrôle des passeports", "ru": "Паспортный контроль"},
    "departures": {"en": "International departures", "fr": "Départs internationaux", "de": "Internationale Abfahrt", "at": "Internationale Abfahrt", "be": "Internationaal vertrek", "ie": "International departures", "lu": "Départs internationaux", "ru": "Международные отправления"},
    "arrivals": {"en": "International arrivals", "fr": "Arrivées internationales", "de": "Internationale Ankunft", "at": "Internationale Ankunft", "be": "Internationale aankomst", "ie": "International arrivals", "lu": "Arrivées internationales", "ru": "Международные прибытия"},
    "exit": {"en": "Exit", "fr": "Sortie", "de": "Ausgang", "at": "Ausgang", "be": "Uitgang", "ie": "Exit", "lu": "Sortie", "ru": "Выход"},
    "platforms": {"en": "Platforms", "fr": "Quais", "de": "Gleise", "at": "Bahnsteige", "be": "Sporen", "ie": "Platforms", "lu": "Quais", "ru": "Пути"},
    "tickets": {"en": "Tickets", "fr": "Billets", "de": "Fahrkarten", "at": "Fahrkarten", "be": "Tickets", "ie": "Tickets", "lu": "Billets", "ru": "Билеты"},
    "info": {"en": "Information", "fr": "Information", "de": "Information", "at": "Information", "be": "Informatie", "ie": "Information", "lu": "Information", "ru": "Информация"},
}
# fr is the second language of gb/be: use the French wording there; en for fr/de/at/ru/lu(de)
SECOND = {"en": "en", "fr": "fr", "de": "de"}
# Short words for blades (upright text must stay short and readable), one language
SHORT = {"exit": {"fr": "SORTIE", "en": "EXIT", "de": "AUSGANG", "at": "AUSGANG", "be": "UITGANG", "ie": "EXIT", "lu": "SORTIE", "ru": "ВЫХОД"},
         "platforms": {"fr": "QUAIS", "en": "PLATFORMS", "de": "GLEISE", "at": "GLEISE", "be": "SPOREN", "ie": "PLATFORMS", "lu": "QUAIS", "ru": "ПУТИ"},
         "tickets": {"fr": "BILLETS", "en": "TICKETS", "de": "TICKETS", "at": "TICKETS", "be": "TICKETS", "ie": "TICKETS", "lu": "BILLETS", "ru": "КАССА"},
         "info": {"fr": "INFO", "en": "INFO", "de": "INFO", "at": "INFO", "be": "INFO", "ie": "INFO", "lu": "INFO", "ru": "ИНФО"}}
SHORT_EN = {"platforms": "PLATFORMS"}
ICON = {"passports": "passport", "departures": "departures", "arrivals": "arrivals", "exit": "exit", "platforms": "platform", "tickets": "ticket", "info": "information",
        "border": "customs"}
DIRS = ("left", "right", "ahead", "down")
ARROW = {"left": "arrow_left", "right": "arrow_right", "ahead": "arrow_up", "down": "arrow_down"}
MIRROR = {"left": "right", "right": "left"}       # the same real-world direction, seen from the other face
WELCOME = {   # (welcome line(s), border line(s), second-language line)  as in the totem pack
    "fr": (("Bienvenue", "en France"), ("Contrôle", "aux frontières"), "Welcome to France"), "gb": (("Welcome", "to the UK"), ("UK Border", "Control"), "Bienvenue au Royaume-Uni"),
    "de": (("Willkommen", "in Deutschland"), ("Grenz-", "kontrolle"), "Welcome to Germany"), "at": (("Willkommen", "in Österreich"), ("Grenz-", "kontrolle"), "Welcome to Austria"),
    "be": (("Welkom", "Bienvenue"), ("Grens-", "controle"), "Willkommen in Belgien"), "ie": (("Fáilte", "go hÉirinn"), ("Border", "Control"), "Welcome to Ireland"),
    "lu": (("Wëllkomm", "zu Lëtzebuerg"), ("Grenz-", "kontroll"), "Bienvenue au Luxembourg"), "ru": (("Добро", "пожаловать в Россию"), ("Пограничный", "контроль"), "Welcome to Russia"),
    "su": (("Добро", "пожаловать в СССР"), ("Пограничный", "контроль СССР"), "Welcome to the USSR")}
FLAGS = {"fr": ((0, 85, 164), (255, 255, 255), (239, 65, 53), True), "de": ((0, 0, 0), (221, 0, 0), (255, 206, 0), False), "at": ((237, 41, 57), (255, 255, 255), (237, 41, 57), False),
         "be": ((0, 0, 0), (253, 218, 36), (239, 51, 64), True), "ie": ((22, 155, 98), (255, 255, 255), (255, 136, 62), True), "lu": ((237, 41, 57), (255, 255, 255), (0, 161, 222), False),
         "ru": ((255, 255, 255), (0, 57, 166), (213, 43, 30), False)}


def rgb(h): return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


_font_cache = {}
def font(cyr, px):
    k = (cyr, int(px))
    if k not in _font_cache: _font_cache[k] = ImageFont.truetype(str(CYR if cyr else LATIN), int(px), layout_engine=ImageFont.Layout.BASIC)
    return _font_cache[k]


def is_cyr(s): return any("Ѐ" <= ch <= "ӿ" for ch in s)


def fit(d, text, px, maxw):
    """largest size <= px at which text fits maxw"""
    cyr = is_cyr(text); s = int(px)
    while s > 8 and d.textlength(text, font=font(cyr, s)) > maxw: s -= 1
    return font(cyr, s), s


def sym(name, size, colour=OFF):
    import cairosvg
    svg = (SYM / f"{name}.svg").read_text(encoding="utf-8").replace('color="#FFFFFF"', 'color="#%02X%02X%02X"' % colour)
    return Image.open(io.BytesIO(cairosvg.svg2png(bytestring=svg.encode(), output_width=int(size), output_height=int(size)))).convert("RGBA")


def paste(im, ic, x, y): im.alpha_composite(ic, (int(round(x)), int(round(y))))


def lines_for(code, word):
    _, _, l1, l2 = C[code]
    a = T[word][l1]; b = T[word][SECOND.get(l2, l2) if l2 in ("en", "fr", "de") else "en"] if l2 else None
    return a, b


def arrow_side(d): return "r" if d == "right" else "l"


def face_bar(code, w, h, d_dir, word, ppb, keyline=True, accent=True, icon_scale=0.64):
    """one face of a gantry / row: [arrow] icon text [arrow] with the arrow at the end it points to (ahead/down: leading end)"""
    bg, acc, _, _ = C[code]
    im = Image.new("RGBA", (w, h), rgb(bg) + (255,)); d = ImageDraw.Draw(im)
    if keyline: d.rectangle([3, 3, w - 4, h - 4], outline=OFF, width=max(2, ppb // 40))
    if accent: d.rectangle([4, h - max(5, ppb // 14) - 4, w - 5, h - 5], fill=acc)
    pad = ppb * 0.22; ics = ppb * icon_scale; cy = (h - max(5, ppb // 14)) / 2
    side = arrow_side(d_dir)
    x_l, x_r = pad, w - pad
    if d_dir:
        a = sym(ARROW[d_dir], ics)
        if side == "l": paste(im, a, x_l, cy - ics / 2); x_l += ics + pad * 0.6
        else: paste(im, a, x_r - ics, cy - ics / 2); x_r -= ics + pad * 0.6
    paste(im, sym(ICON[word], ics), x_l, cy - ics / 2); x_l += ics + pad * 0.7
    a, b = lines_for(code, word)
    maxw = x_r - x_l - pad * 0.5
    f1, s1 = fit(d, a, ppb * 0.40, maxw)
    if b:
        f2, s2 = fit(d, b, ppb * 0.26, maxw)
        top = cy - (s1 + s2 * 1.1) / 2 - s1 * 0.12
        d.text((x_l, top), a, font=f1, fill=OFF); d.text((x_l, top + s1 * 1.18), b, font=f2, fill=SUB)
    else:
        d.text((x_l, cy - s1 * 0.62), a, font=f1, fill=OFF)
    return im


def atlas(front, back, code):
    """front | back | 8 px swatch strip (4 px background colour for edges and plain faces, 4 px rod grey)"""
    bg = rgb(C[code][0]) + (255,)
    sw = Image.new("RGBA", (8, front.height), bg); ImageDraw.Draw(sw).rectangle([4, 0, 7, front.height], fill=ROD + (255,))
    out = Image.new("RGBA", (front.width + (back.width if back else 0) + 8, front.height))
    out.paste(front, (0, 0))
    if back: out.paste(back, (front.width, 0))
    out.paste(sw, (out.width - 8, 0))
    return out


def save_png(im, path):
    im = im.convert("RGB").quantize(colors=128, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    path.parent.mkdir(parents=True, exist_ok=True); im.save(path, optimize=True)


# ---------------------------------------------------------------- models
def obj_box(name, w, h, depth, faces, rods, aw, fw):
    """Box w x h blocks, centred on the block in x and z, standing on y=0. faces: 'double' (front uses the left texture half, back the next one),
    'same' (both faces use the first texture), 'single' (front only; back is the plain colour). aw = atlas width px, fw = one face width px."""
    v, vt, vn, f = [], [], [("0 0 1"), ("0 0 -1"), ("1 0 0"), ("-1 0 0"), ("0 1 0"), ("0 -1 0")], []
    def vtx(x, y, z): v.append((x, y, z)); return len(v)
    def uv(u, vv): vt.append((u, vv)); return len(vt)
    x0, x1, z = -w / 2, w / 2, depth / 2
    a = [vtx(x0, 0, z), vtx(x1, 0, z), vtx(x1, h, z), vtx(x0, h, z), vtx(x0, 0, -z), vtx(x1, 0, -z), vtx(x1, h, -z), vtx(x0, h, -z)]
    inset = 0.5 / aw; ph = 1.0   # keep clear of face edges by half a texel
    plain = (1 - 6 / aw)   # a texel of the background half of the swatch strip
    def quad(ids, us, vn_i):
        f.append("f " + " ".join(f"{i}/{uv(u, vv)}/{vn_i}" for i, (u, vv) in zip(ids, us)))
    fu = fw / aw
    quad([a[0], a[1], a[2], a[3]], [(inset, 0), (fu - inset, 0), (fu - inset, 1), (inset, 1)], 1)             # front
    if faces == "double": quad([a[5], a[4], a[7], a[6]], [(fu + inset, 0), (2 * fu - inset, 0), (2 * fu - inset, 1), (fu + inset, 1)], 2)
    elif faces == "same": quad([a[5], a[4], a[7], a[6]], [(inset, 0), (fu - inset, 0), (fu - inset, 1), (inset, 1)], 2)
    else: quad([a[5], a[4], a[7], a[6]], [(plain, .45), (plain + .001, .45), (plain + .001, .55), (plain, .55)], 2)
    side = [(plain, .45), (plain + .001, .45), (plain + .001, .55), (plain, .55)]
    quad([a[1], a[5], a[6], a[2]], side, 3); quad([a[4], a[0], a[3], a[7]], side, 4); quad([a[3], a[2], a[6], a[7]], side, 5); quad([a[0], a[4], a[5], a[1]], side, 6)
    for rx in rods:      # hanger rods: thin boxes above the sign, rod-grey swatch
        rw, rh, rd = 0.03, 0.7, 0.03; ids = [vtx(rx - rw, h, rd), vtx(rx + rw, h, rd), vtx(rx + rw, h + rh, rd), vtx(rx - rw, h + rh, rd),
                                              vtx(rx - rw, h, -rd), vtx(rx + rw, h, -rd), vtx(rx + rw, h + rh, -rd), vtx(rx - rw, h + rh, -rd)]
        g = [(1 - 2 / aw, .45), (1 - 2 / aw + .001, .45), (1 - 2 / aw + .001, .55), (1 - 2 / aw, .55)]
        for q, nn in (([0, 1, 2, 3], 1), ([5, 4, 7, 6], 2), ([1, 5, 6, 2], 3), ([4, 0, 3, 7], 4), ([3, 2, 6, 7], 5)): quad([ids[i] for i in q], g, nn)
    out = [f"# BorderLink sign object {name} (generated by scripts/signs/build_objects.py)", "g sign", "usemtl default.png"]
    out += ["v %g %g %g" % p for p in v] + ["vt %.6f %.6f" % p for p in vt] + [f"vn {n}" for n in vn] + f
    return "\n".join(out) + "\n"


# ---------------------------------------------------------------- artwork
GANTRY_PPB = 96
def gantry_texture(code, width, word, d_dir):
    w, h = width * GANTRY_PPB, GANTRY_PPB
    front = face_bar(code, w, h, d_dir, word, GANTRY_PPB)
    back = face_bar(code, w, h, MIRROR.get(d_dir, d_dir), word, GANTRY_PPB)       # same real-world direction seen from behind
    return atlas(front, back, code), w


_totem = []
def flag_img(code, w, h):
    f = Image.new("RGB", (w, h)); d = ImageDraw.Draw(f)
    if code in ("gb", "su"):     # the Union flag and the Soviet flag (its emblem is read from Flag.java) are drawn by the totem generator
        if not _totem:
            from importlib import util
            sp = util.spec_from_file_location("totem_build", ROOT / "scripts/totems/build_pack.py"); m = util.module_from_spec(sp); sp.loader.exec_module(m); _totem.append(m)
        return _totem[0].flag(code, w, h).convert("RGB")
    c1, c2, c3, vert = FLAGS[code]
    for i, c in enumerate((c1, c2, c3)):
        d.rectangle([w * i // 3, 0, w * (i + 1) // 3, h] if vert else [0, h * i // 3, w, h * (i + 1) // 3], fill=c)
    return f


def wall_texture(code, wi, hi, variant, ppb):
    """2:1 panel. All sizes share one layout scaled to the panel height U; the 2x1 has no icon row, so its content is enlarged."""
    w, h = wi * ppb, hi * ppb; U = h
    bg, acc, _, _ = C[code]
    im = Image.new("RGBA", (w, h), rgb(bg) + (255,)); d = ImageDraw.Draw(im)
    d.rectangle([3, 3, w - 4, h - 4], outline=OFF, width=max(2, ppb // 40))
    wel, brd, second = WELCOME[code]
    lines = wel if variant == "welcome" else brd
    k = 1.0 if hi >= 2 else 1.55                     # content scale
    m = 0.06 * U * k; fw, fh = int(0.42 * U * k), int(0.26 * U * k)
    x0 = m * 1.6; top = m * 1.5 if hi >= 2 else 0.12 * U
    ImageDraw.Draw(im).rectangle([x0 - 2, top - 2, x0 + fw + 1, top + fh + 1], fill=OFF); im.paste(flag_img(code, fw, fh), (int(x0), int(top)))
    tx = x0 + fw + m; maxw = w - tx - m * 1.6
    f1, s1 = fit(d, max(lines, key=len), 0.125 * U * k, maxw)       # both greeting lines at one size, sized by the longer one
    y = top - s1 * 0.08
    for ln in lines: d.text((tx, y), ln, font=f1, fill=OFF); y += s1 * 1.1
    if variant == "welcome":
        f2, s2 = fit(d, second, 0.075 * U * k, w - x0 * 2); d.text((x0, top + fh + 0.035 * U * k), second, font=f2, fill=SUB)
    ly = top + fh + 0.035 * U * k + (0.1 * U * k if variant == "welcome" else 0.0)
    if hi >= 2:
        ly = max(ly, 0.5 * U)
        d.line([x0, ly, w - x0, ly], fill=acc, width=max(2, ppb // 40))
        colw = (w - 2 * x0) / 3; ics = int(0.2 * U)
        for i, word in enumerate(("passports", "exit", "platforms")):
            cx = x0 + colw * (i + 0.5); paste(im, sym(ICON[word], ics), cx - ics / 2, ly + 0.05 * U)
            a, _ = lines_for(code, word); f, sz = fit(d, a, 0.065 * U, colw * 0.92)
            d.text((cx, ly + 0.05 * U + ics + 0.04 * U), a, font=f, fill=OFF, anchor="mt")
    else:
        d.line([x0, h - m * 2.2, w - x0, h - m * 2.2], fill=acc, width=max(2, ppb // 40))
    return atlas(im, None, code), w


BLADE_PPB = 128
def blade_texture(code, word, upright):
    w, h = int(BLADE_PPB * 0.75), int(BLADE_PPB * 2.5)
    bg, acc, _, _ = C[code]
    im = Image.new("RGBA", (w, h), rgb(bg) + (255,)); d = ImageDraw.Draw(im)
    d.rectangle([3, 3, w - 4, h - 4], outline=OFF, width=3)
    ics = int(w * 0.66); paste(im, sym(ICON[word], ics), (w - ics) / 2, 14)
    d.rectangle([10, h - 18, w - 11, h - 11], fill=acc)
    word_txt = SHORT[word][C[code][2]]
    y0, y1 = 14 + ics + 14, h - 30
    if upright:      # stacked capitals, one letter per line
        n = len(word_txt); cell = (y1 - y0) / n; px = min(w * 0.62, cell * 0.98)
        f = font(is_cyr(word_txt), px)
        for i, ch in enumerate(word_txt):
            d.text((w / 2, y0 + cell * (i + 0.5)), ch, font=f, fill=OFF, anchor="mm")
    else:            # rotated, reading bottom to top
        span = y1 - y0; f, s = fit(d, word_txt, w * 0.5, span)
        tw = int(d.textlength(word_txt, font=f)); t = Image.new("RGBA", (tw + 4, int(s * 1.4)), (0, 0, 0, 0)); ImageDraw.Draw(t).text((2, 0), word_txt, font=f, fill=OFF)
        t = t.rotate(90, expand=True); paste(im, t, (w - t.width) / 2, y0 + (span - t.height) / 2)
    return atlas(im, None, code), w


MOD_PPB = 128
def row_texture(code, word, d_dir):
    w, h = 4 * MOD_PPB, MOD_PPB
    im = face_bar(code, w, h, d_dir, word, MOD_PPB, keyline=False, accent=False, icon_scale=0.5)
    ImageDraw.Draw(im).line([int(MOD_PPB * 0.12), h - 2, w - int(MOD_PPB * 0.12), h - 2], fill=C[code][1], width=3)     # one separator per seam, on the bottom edge
    return atlas(im, None, code), w


def tile_texture(code, word):
    w = h = MOD_PPB
    im = Image.new("RGBA", (w, h), rgb(C[code][0]) + (255,)); ics = int(w * 0.62); paste(im, sym(ICON[word], ics), (w - ics) / 2, (h - ics) / 2)
    return atlas(im, None, code), w


# ---------------------------------------------------------------- catalogue of objects
def specs():
    """yields (id, display name, code, family, texture builder -> (atlas, face width), model key)"""
    for code in C:
        N = NAMES[code]
        for width in (6, 8, 10):
            for word in ("passports", "departures", "arrivals", "exit"):
                for d in ("ahead", "left", "right"):
                    wd = T[word]["en"]
                    yield (f"{code}_gantry{width:02d}_{word}_{d}", f"{code.upper()} · Gantry {width:02d} · {wd} · {d}", code, "gantry",
                           (lambda c=code, wi=width, wo=word, dd=d: gantry_texture(c, wi, wo, dd)), f"gantry{width:02d}")
        for size, (wi, hi, ppb) in {"2x1": (2, 1, 192), "4x2": (4, 2, 128), "6x3": (6, 3, 96)}.items():
            for variant, label in (("welcome", "Welcome"), ("border", "Border control")):
                yield (f"{code}_wall{size}_{variant}", f"{code.upper()} · Wall panel {size} · {label}", code, "wall",
                       (lambda c=code, a=wi, b=hi, v=variant, p=ppb: wall_texture(c, a, b, v, p)), f"wall{size}")
        for word in ("exit", "platforms", "tickets", "info"):
            for upright in (False, True):
                yield (f"{code}_blade_{word}_{'upright' if upright else 'rotated'}", f"{code.upper()} · Vertical blade · {T[word]['en']} · {'upright' if upright else 'rotated'} text", code, "blade",
                       (lambda c=code, wo=word, u=upright: blade_texture(c, wo, u)), "blade")
        for word in ("passports", "departures", "arrivals", "exit"):
            for d in DIRS:
                yield (f"{code}_row_{word}_{d}", f"{code.upper()} · Modular row 4x1 · {T[word]['en']} · {d}", code, "row",
                       (lambda c=code, wo=word, dd=d: row_texture(c, wo, dd)), "row")
        for word in ("passports", "departures", "arrivals", "exit", "platforms", "tickets", "info", "border"):
            yield (f"{code}_tile_{word}", f"{code.upper()} · Modular tile 1x1 · {'Border control' if word == 'border' else T[word]['en']}", code, "tile",
                   (lambda c=code, wo=word: tile_texture(c, wo)), "tile")


MODELS = {   # key: (width, height, depth, faces, rods)
    "gantry06": (6, 1, 0.08, "double", (-2.25, 2.25)), "gantry08": (8, 1, 0.08, "double", (-3.25, 3.25)), "gantry10": (10, 1, 0.08, "double", (-4.25, 4.25)),
    "wall2x1": (2, 1, 0.06, "single", ()), "wall4x2": (4, 2, 0.06, "single", ()), "wall6x3": (6, 3, 0.06, "single", ()),
    "blade": (0.75, 2.5, 0.06, "same", ()), "row": (4, 1, 0.04, "single", ()), "tile": (1, 1, 0.04, "single", ()),
}


def generate(out):
    ns = out / "assets" / NS; mtr = out / "assets/mtr"
    (ns / "models").mkdir(parents=True, exist_ok=True); (mtr / "lang").mkdir(parents=True, exist_ok=True)
    sizes = {}
    objects, lang = [], {}
    for oid, name, code, fam, build, mk in specs():
        tex, fw = build()
        rel = f"textures/{fam}/{oid}.png"; save_png(tex, ns / rel)
        sizes[mk] = (tex.width, fw)
        objects.append({"id": f"borderlink_sign_{oid}", "name": f"object.{NS}.{oid}", "color": C[code][0],
                        "modelResource": f"{NS}:models/{mk}.obj", "flipTextureV": FLIP_V, "textureResource": f"{NS}:{rel}"})
        lang[f"object.{NS}.{oid}"] = name
    for mk, (w, h, dp, faces, rods) in MODELS.items():
        aw, fw = sizes[mk]
        (ns / "models" / f"{mk}.obj").write_bytes(obj_box(mk, w, h, dp, faces, rods, aw, fw).encode())
    meta = {"pack": {"pack_format": 15, "description": "BorderLink sign objects: suspended, wall, vertical and modular wayfinding signs (optional, MTR decorations)"}}
    for path, data in ((mtr / "mtr_custom_resources.json", {"objects": objects}), (mtr / "lang/en_us.json", lang), (out / "pack.mcmeta", meta)):
        path.write_bytes(json.dumps(data, indent=2, ensure_ascii=False).encode())
    return len(objects)


def files(folder): return {p.relative_to(folder) for p in folder.rglob("*") if p.is_file()}


def check(out):
    with tempfile.TemporaryDirectory() as tmp:
        exp = Path(tmp); n = generate(exp); paths = files(exp); changed = paths ^ files(out)
        for p in paths - changed:
            if p.suffix == ".png":
                with Image.open(exp / p) as a, Image.open(out / p) as b:
                    # Pillow, FreeType and Cairo versions move anti-aliased edges by a few levels, so compare structurally: same size and
                    # (almost) every pixel within 48 levels. A different layout, text or colour changes far more than that.
                    if a.size != b.size: changed.add(p); continue
                    from PIL import ImageChops
                    diff = ImageChops.difference(a.convert("RGB"), b.convert("RGB")).convert("L").point(lambda v: 255 if v > 48 else 0)
                    if diff.histogram()[255] > 0.004 * a.width * a.height: changed.add(p)
            elif (exp / p).read_bytes() != (out / p).read_bytes(): changed.add(p)
        if changed: raise SystemExit("Sign-objects pack differs from source: " + ", ".join(map(str, sorted(changed))[:20]))
    print(f"Verified {n} objects, {len(paths)} files in {out}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__); ap.add_argument("out", type=Path, nargs="?", default=PACK); ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    if a.check: check(a.out)
    else: print("generated", generate(a.out), "objects in", a.out)
