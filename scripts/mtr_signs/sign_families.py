#!/usr/bin/env python3
"""Generates #182 expanded MTR 4 sign size families inside resourcepacks/borderlink-mtr-signs:
  - Families 1 & 2 ("signs" array in mtr_custom_resources.json):
      * 56 square pictogram-only cells (borderlink_icon_<tex>, small=False, customText="")
      * 56 compact pictogram-only cells (borderlink_compact_<tex>, small=True, customText="")
      * 112 compact bilingual text signs (borderlink_compact_<sid>_<order>[_flipped], small=True)
  - Families 4, 5, 6 & 7 ("objects" array in mtr_custom_resources.json, MTR 4 BlockEyeCandy):
      * Family 4: Extra-wide suspended gantries (6x1, 8x1, 10x1 blocks with ceiling rods, double-sided)
      * Family 5: Vertical hanging blades (0.5x2) and head-height pole signs (1x1.4 on 2.5m post, double-sided)
      * Family 6: Flush wall-mounted panels (2x1 directional plaques, 4x2 national welcome boards, 6x3 concourse headers)
      * Family 7: Modular multi-panel 3-row directories (3.6x2.85), single-lane headers (1.2x2.2), and 3-lane headers (3.6x2.2)

Pure Pillow + repository OFL fonts (Barlow-SemiBold.ttf + PTSans-Bold.ttf for Cyrillic); deterministic across platforms.
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
FONT_LATIN = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
FONT_CYR = ROOT / "assets-src/fonts/PTSans-Bold.ttf"
FLIP_TEXTURE_V = True

# National palettes matching borderlink-totems & borderlink-pids
PALETTES = {
    "fr": ("France", "14263C", (245, 247, 250), (190, 210, 232), (123, 207, 252)),
    "gb": ("United Kingdom", "131313", (248, 249, 250), (255, 190, 72), (255, 184, 56)),
    "de": ("Germany", "19334F", (245, 247, 250), (196, 214, 236), (139, 196, 255)),
    "at": ("Austria", "202A36", (245, 247, 250), (206, 216, 228), (237, 41, 57)),
    "be": ("Belgium", "192638", (245, 247, 250), (206, 216, 228), (253, 218, 36)),
    "ie": ("Ireland", "102C29", (245, 247, 250), (196, 224, 216), (48, 190, 128)),
    "lu": ("Luxembourg", "102A40", (245, 247, 250), (196, 218, 236), (88, 196, 240)),
    "ru": ("Russia", "14244A", (245, 247, 250), (198, 212, 236), (130, 178, 248)),
}

WELCOME_COPY = {
    "fr": ("Bienvenue en France", "Welcome to France", "Contrôle des passeports", "Passport control"),
    "gb": ("Welcome to the UK", "Bienvenue au Royaume-Uni", "UK Border Control", "Contrôle aux frontières"),
    "de": ("Willkommen in Deutschland", "Welcome to Germany", "Passkontrolle", "Passport control"),
    "at": ("Willkommen in Österreich", "Welcome to Austria", "Grenzkontrolle", "Border control"),
    "be": ("Bienvenue en Belgique", "Welkom in België", "Contrôle frontière", "Grenscontrole"),
    "ie": ("Fáilte go hÉirinn", "Welcome to Ireland", "Passport Control", "Rialú Pasanna"),
    "lu": ("Wëllkomm zu Lëtzebuerg", "Bienvenue au Luxembourg", "Grenzkontroll", "Passport control"),
    "ru": ("Добро пожаловать в Россию", "Welcome to Russia", "Паспортный контроль", "Passport control"),
}

WAYFINDING = {
    "passport": {
        "icon": "passport_control",
        "dir_icon": "passport_control_straight",
        "fr": ("Contrôle des passeports", "Passport control"),
        "gb": ("Passport control", "Contrôle des passeports"),
        "de": ("Passkontrolle", "Passport control"),
        "ru": ("Паспортный контроль", "Passport control"),
    },
    "departures": {
        "icon": "international_departures",
        "dir_icon": "international_departures_right",
        "fr": ("Départs internationaux", "International departures"),
        "gb": ("International departures", "Départs internationaux"),
        "de": ("Internationale Abfahrten", "International departures"),
        "ru": ("Международные отправления", "International departures"),
    },
    "arrivals": {
        "icon": "international_arrivals",
        "dir_icon": "international_arrivals_left",
        "fr": ("Arrivées internationales", "International arrivals"),
        "gb": ("International arrivals", "Arrivées internationales"),
        "de": ("Internationale Ankünfte", "International arrivals"),
        "ru": ("Международные прибытия", "International arrivals"),
    },
    "exit": {
        "icon": "exit",
        "dir_icon": "exit_down",
        "fr": ("Sortie", "Exit"),
        "gb": ("Way out · Exit", "Sortie"),
        "de": ("Ausgang", "Exit"),
        "ru": ("Выход", "Exit"),
    },
    "platforms": {
        "icon": "platform_access",
        "dir_icon": "platform_access_right",
        "fr": ("Accès aux quais", "Platform access"),
        "gb": ("Platforms", "Accès aux quais"),
        "de": ("Zugang zu den Gleisen", "Platform access"),
        "ru": ("Выход к поездам", "Platform access"),
    },
}

COMPACT_BILINGUAL_IDS = (
    "passport_control", "border_control", "departure_passport_control", "arrival_passport_control",
    "international_departures", "international_arrivals", "exit", "platform_access",
    "uk_passports", "french_passports", "eu_passports", "german_passports",
    "other_passports", "all_passports",
)

LANE_CATEGORIES = {
    "uk": ("uk_passports", {"gb": ("UK", "passports"), "fr": ("UK", "passeports"), "de": ("UK", "Reisepässe"), "ru": ("UK", "паспорта")}),
    "eu": ("eu_passports", {"gb": ("EU / EEA", "passports"), "fr": ("UE / EEE", "passeports"), "de": ("EU / EWR", "Reisepässe"), "ru": ("ЕС / ЕЭЗ", "паспорта")}),
    "fr": ("french_passports", {"gb": ("French", "passports"), "fr": ("France", "passeports"), "de": ("Frankreich", "Reisepässe"), "ru": ("Франция", "паспорта")}),
    "de": ("german_passports", {"gb": ("German", "passports"), "fr": ("Allemagne", "passeports"), "de": ("Deutschland", "Reisepässe"), "ru": ("Германия", "паспорта")}),
    "ru": ("russian_passports", {"gb": ("Russian", "passports"), "fr": ("Russie", "passeports"), "de": ("Russland", "Reisepässe"), "ru": ("Россия", "паспорта")}),
    "all": ("all_passports", {"gb": ("All", "passports"), "fr": ("Tous", "passeports"), "de": ("Alle", "Reisepässe"), "ru": ("Все", "паспорта")}),
    "other": ("other_passports", {"gb": ("Other", "passports"), "fr": ("Autres", "passeports"), "de": ("Andere", "Reisepässe"), "ru": ("Другие", "паспорта")}),
}


def hex_rgba(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def has_cyrillic(text):
    return any("\u0400" <= ch <= "\u04FF" for ch in text)


def load_font(px, text=""):
    face = FONT_CYR if has_cyrillic(text) else FONT_LATIN
    return ImageFont.truetype(str(face), max(10, int(px)), layout_engine=ImageFont.Layout.BASIC)


def draw_fitted_text(canvas_im, x, y, text, max_px, max_w, fill, align="l"):
    f = load_font(max_px, text)
    dummy = ImageDraw.Draw(canvas_im)
    bbox = dummy.textbbox((0, 0), text, font=f)
    tw = max(1, bbox[2] - bbox[0])
    th = max(1, int(max_px * 1.38))
    layer = Image.new("RGBA", (tw + 4, th), (0, 0, 0, 0))
    ImageDraw.Draw(layer).text((-bbox[0], -min(0, bbox[1])), text, font=f, fill=fill)
    if layer.width > max_w:
        layer = layer.resize((max(1, int(max_w)), th), Image.Resampling.LANCZOS)
    px = int(x if align == "l" else (x + (max_w - layer.width) / 2 if align == "c" else x + max_w - layer.width))
    canvas_im.alpha_composite(layer, (px, int(y)))


def draw_flag(code, w, h):
    """Crisp geometric national flags (matching scripts/totems/build_pack.py; DE uses the German black-red-gold tricolour)."""
    im = Image.new("RGBA", (w, h), (0, 0, 0, 255))
    d = ImageDraw.Draw(im)

    def bands(cols, vertical):
        for i, col in enumerate(cols):
            if vertical:
                d.rectangle([w * i // len(cols), 0, w * (i + 1) // len(cols), h], fill=col)
            else:
                d.rectangle([0, h * i // len(cols), w, h * (i + 1) // len(cols)], fill=col)

    if code == "fr":
        bands([(0, 85, 164, 255), (255, 255, 255, 255), (239, 65, 53, 255)], True)
    elif code == "de":
        bands([(0, 0, 0, 255), (221, 0, 0, 255), (255, 206, 0, 255)], False)
    elif code == "at":
        bands([(237, 41, 57, 255), (255, 255, 255, 255), (237, 41, 57, 255)], False)
    elif code == "be":
        bands([(0, 0, 0, 255), (253, 218, 36, 255), (239, 51, 64, 255)], True)
    elif code == "ie":
        bands([(22, 155, 98, 255), (255, 255, 255, 255), (255, 136, 62, 255)], True)
    elif code == "lu":
        bands([(237, 41, 57, 255), (255, 255, 255, 255), (0, 161, 222, 255)], False)
    elif code == "ru":
        bands([(255, 255, 255, 255), (0, 57, 166, 255), (213, 43, 30, 255)], False)
    elif code == "gb":
        big = Image.new("RGBA", (600, 300), "#012169")
        bd = ImageDraw.Draw(big)
        red = "#C8102E"
        for yy in (0, 300):
            bd.line((0, yy, 600, 300 - yy), "white", 60)
        for yy in (0, 300):
            bd.polygon([(0, yy), (300, 150), (300, 172), (0, yy + 22)], red)
            bd.polygon([(600, yy), (300, 150), (300, 128), (600, yy - 22)], red)
        for half, colour in ((50, "white"), (30, red)):
            bd.rectangle((300 - half, 0, 299 + half, 299), colour)
            bd.rectangle((0, 150 - half, 599, 149 + half), colour)
        im = big.resize((w, h), Image.Resampling.LANCZOS)
    else:
        raise ValueError(f"Unknown flag code {code}")

    framed = Image.new("RGBA", (w + 6, h + 6), (245, 247, 250, 255))
    framed.paste(im, (3, 3))
    return framed


def load_icon(sign_tex_dir, name, size):
    im = Image.open(sign_tex_dir / f"{name}.png").convert("RGBA")
    return im.resize((int(size), int(size)), Image.Resampling.LANCZOS)


# --------------------------------------------------------------------------- OBJ builder
# Every OBJ uses `usemtl default.png` so MTR 4.0.5 binds the object's textureResource.
# UV (0..1, 0..0.92) maps the sign face; UV (0.01..0.04, 0.95..0.99) maps structural metal rods/edges!

class ObjBuilder:
    def __init__(self, comment):
        self.lines = [f"# {comment}", "g sign_object", "usemtl default.png"]
        self.v = []
        self.vt = []
        self.vn = [(0, 0, 1), (0, 0, -1), (1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0)]
        self.faces = []

    def add_box(self, x0, y0, z0, x1, y1, z1, front_uv, back_uv=None, edge_uv=(0.01, 0.96, 0.03, 0.99)):
        base = len(self.v) + 1
        self.v += [
            (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1),
            (x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
        ]
        fu0, fv0, fu1, fv1 = front_uv
        bu0, bv0, bu1, bv1 = back_uv if back_uv is not None else edge_uv
        eu0, ev0, eu1, ev1 = edge_uv
        tbase = len(self.vt) + 1
        self.vt += [
            (fu0, fv0), (fu1, fv0), (fu1, fv1), (fu0, fv1),
            (bu0, bv0), (bu1, bv0), (bu1, bv1), (bu0, bv1),
            (eu0, ev0), (eu1, ev0), (eu1, ev1), (eu0, ev1),
        ]
        f0, f1, f2, f3 = tbase, tbase + 1, tbase + 2, tbase + 3
        b0, b1, b2, b3 = tbase + 4, tbase + 5, tbase + 6, tbase + 7
        e0, e1, e2, e3 = tbase + 8, tbase + 9, tbase + 10, tbase + 11
        v = [base + i for i in range(8)]
        self.faces += [
            f"f {v[0]}/{f0}/1 {v[1]}/{f1}/1 {v[2]}/{f2}/1 {v[3]}/{f3}/1",
            f"f {v[5]}/{b0}/2 {v[4]}/{b1}/2 {v[7]}/{b2}/2 {v[6]}/{b3}/2",
            f"f {v[1]}/{e0}/3 {v[5]}/{e1}/3 {v[6]}/{e2}/3 {v[2]}/{e3}/3",
            f"f {v[4]}/{e0}/4 {v[0]}/{e1}/4 {v[3]}/{e2}/4 {v[7]}/{e3}/4",
            f"f {v[3]}/{e0}/5 {v[2]}/{e1}/5 {v[6]}/{e2}/5 {v[7]}/{e3}/5",
            f"f {v[4]}/{e0}/6 {v[5]}/{e1}/6 {v[1]}/{e2}/6 {v[0]}/{e3}/6",
        ]

    def build(self):
        out = list(self.lines)
        out += [f"v {x:.5g} {y:.5g} {z:.5g}" for x, y, z in self.v]
        out += [f"vt {u:.5g} {v:.5g}" for u, v in self.vt]
        out += [f"vn {nx} {ny} {nz}" for nx, ny, nz in self.vn]
        out += self.faces
        return "\n".join(out) + "\n"


def build_models():
    models = {}
    face = (0.0, 0.08, 1.0, 1.0)
    metal = (0.55, 0.01, 0.65, 0.05)  # brushed steel swatch at bottom strip of texture (V=0..0.06 in OBJ = bottom rows of PNG)
    dark_edge = (0.05, 0.01, 0.15, 0.05)

    # Family 4: Extra-wide suspended gantries (6x1, 8x1, 10x1 blocks, double-sided + ceiling rods)
    for w in (6, 8, 10):
        ob = ObjBuilder(f"BorderLink extra-wide suspended gantry {w}x1")
        ob.add_box(-w / 2.0, 0.0, -0.04, w / 2.0, 1.0, 0.04, face, back_uv=face, edge_uv=dark_edge)
        for rx in (-w / 2.0 + 0.65, w / 2.0 - 0.65):
            ob.add_box(rx - 0.035, 1.0, -0.035, rx + 0.035, 1.95, 0.035, metal, back_uv=metal, edge_uv=metal)
            ob.add_box(rx - 0.12, 1.92, -0.12, rx + 0.12, 2.0, 0.12, metal, back_uv=metal, edge_uv=metal)
        models[f"gantry_{w}x1.obj"] = ob.build()

    # Family 5a: Vertical hanging blade (0.5 wide x 2.0 tall, double-sided + ceiling hanger)
    ob = ObjBuilder("BorderLink vertical hanging blade 0.5x2")
    ob.add_box(-0.25, 0.0, -0.035, 0.25, 2.0, 0.035, face, back_uv=face, edge_uv=dark_edge)
    ob.add_box(-0.03, 2.0, -0.03, 0.03, 2.55, 0.03, metal, back_uv=metal, edge_uv=metal)
    models["blade_05x2.obj"] = ob.build()

    # Family 5b: Pole-mounted head-height sign (1.0 wide x 1.4 tall at y=1.1..2.5 on side steel post y=0..2.55)
    ob = ObjBuilder("BorderLink head-height pole sign 1x1.4")
    ob.add_box(-0.48, 0.0, -0.045, -0.40, 2.55, 0.045, metal, back_uv=metal, edge_uv=metal)
    ob.add_box(-0.40, 1.10, -0.04, 0.60, 2.50, 0.04, face, back_uv=face, edge_uv=dark_edge)
    models["pole_sign_1x14.obj"] = ob.build()

    # Family 6: Flush wall-mounted boards (2x1, 4x2, 6x3, slim 0.06-block profile near block rear z=-0.5.. -0.44)
    for w, h in ((2, 1), (4, 2), (6, 3)):
        ob = ObjBuilder(f"BorderLink flush wall panel {w}x{h}")
        ob.add_box(-w / 2.0, 0.0, -0.50, w / 2.0, float(h), -0.44, face, back_uv=dark_edge, edge_uv=metal)
        models[f"wall_{w}x{h}.obj"] = ob.build()

    # Family 7a: Stacked 3-row multi-panel directory (3.6 wide x 2.85 tall, 3 distinct 3D slats with physical shadow gaps)
    ob = ObjBuilder("BorderLink 3-row modular directory 3.6x2.85")
    ob.add_box(-1.72, 0.0, -0.06, -1.64, 2.85, -0.01, metal, back_uv=metal, edge_uv=metal)
    ob.add_box(1.64, 0.0, -0.06, 1.72, 2.85, -0.01, metal, back_uv=metal, edge_uv=metal)
    # Row 0 (top), Row 1 (mid), Row 2 (bottom) — note OBJ V increases bottom-to-top
    slats = [
        (1.95, 2.85, (0.0, 0.69, 1.0, 1.0)),
        (0.975, 1.875, (0.0, 0.385, 1.0, 0.685)),
        (0.0, 0.90, (0.0, 0.08, 1.0, 0.38)),
    ]
    for y0, y1, uv in slats:
        ob.add_box(-1.80, y0, -0.02, 1.80, y1, 0.045, uv, back_uv=dark_edge, edge_uv=dark_edge)
    models["directory_36x285.obj"] = ob.build()

    # Family 7b: Single modular lane header (1.16 wide x 2.2 tall in 1.2-block pitch so adjacent blocks leave a crisp 4cm gap)
    ob = ObjBuilder("BorderLink single modular lane header 1.2x2.2")
    ob.add_box(-0.58, 0.0, -0.035, 0.58, 2.20, 0.035, face, back_uv=face, edge_uv=dark_edge)
    ob.add_box(-0.03, 2.20, -0.03, 0.03, 2.65, 0.03, metal, back_uv=metal, edge_uv=metal)
    models["lane_single_12x22.obj"] = ob.build()

    # Family 7c: Three-up passport lane header (3.6 wide x 2.2 tall, 3 separate 3D panels)
    ob = ObjBuilder("BorderLink 3-up passport lane header 3.6x2.2")
    for idx, cx in enumerate((-1.20, 0.0, 1.20)):
        u0, u1 = idx / 3.0, (idx + 1) / 3.0
        uv = (u0 + 0.005, 0.08, u1 - 0.005, 1.0)
        ob.add_box(cx - 0.57, 0.0, -0.035, cx + 0.57, 2.20, 0.035, uv, back_uv=uv, edge_uv=dark_edge)
    for rx in (-1.20, 1.20):
        ob.add_box(rx - 0.03, 2.20, -0.03, rx + 0.03, 2.65, 0.03, metal, back_uv=metal, edge_uv=metal)
    models["lane_triple_36x22.obj"] = ob.build()

    return models


# --------------------------------------------------------------------------- Texture painters
# Bottom 8% of every texture (y = H*0.92 .. H) holds dark edge + brushed steel swatches so OBJ edges/hangers never bleed text!

def base_sheet(w_px, h_px, bg_hex):
    im = Image.new("RGBA", (w_px, h_px), hex_rgba(bg_hex))
    d = ImageDraw.Draw(im)
    face_h = int(round(h_px * 0.92))
    d.rectangle([1, 1, w_px - 2, face_h - 2], outline=(232, 238, 245, 255), width=2)
    # Bottom UV strip: left half dark edge, right half brushed steel
    d.rectangle([0, face_h, w_px // 2, h_px], fill=(18, 24, 32, 255))
    d.rectangle([w_px // 2, face_h, w_px, h_px], fill=(156, 165, 176, 255))
    return im, d, face_h


def tex_gantry(sign_tex_dir, width_blocks, topic, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    W = width_blocks * 96
    H = 112
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, W - 4, 8], fill=accent + (255,))
    info = WAYFINDING[topic]
    t1, t2 = info[code]
    ic_sz = int(fh * 0.72)
    im.alpha_composite(load_icon(sign_tex_dir, info["icon"], ic_sz), (18, (fh - ic_sz) // 2 + 2))

    # Right-hand cluster: national/EU/arrow pictograms
    right_icons = (
        [f"{ {'fr':'french','gb':'uk','de':'german','ru':'russian'}[code] }_passports", "all_passports", "passport_control_straight"]
        if topic == "passport"
        else [info["dir_icon"]]
    )
    rx = W - 18
    for rname in reversed(right_icons):
        rx -= ic_sz
        im.alpha_composite(load_icon(sign_tex_dir, rname, ic_sz), (rx, (fh - ic_sz) // 2 + 2))
        rx -= 12

    tx_x = 18 + ic_sz + 18
    avail_w = max(80, rx - tx_x - 14)
    draw_fitted_text(im, tx_x, 14, t1, 34, avail_w, fg + (255,))
    draw_fitted_text(im, tx_x, 56, t2, 22, avail_w, sub_fg + (255,))
    return im


def tex_blade(sign_tex_dir, topic, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    W, H = 96, 320
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, W - 4, 9], fill=accent + (255,))
    info = WAYFINDING[topic]
    t1, _ = info[code]
    short = t1.split(" ")[0] if len(t1) > 14 else t1
    ic = load_icon(sign_tex_dir, info["dir_icon"], 68)
    im.alpha_composite(ic, ((W - 68) // 2, 18))

    # Vertical rotated primary label reading bottom-to-top cleanly
    rot_w = fh - 112
    band = Image.new("RGBA", (rot_w, W - 12), (0, 0, 0, 0))
    draw_fitted_text(band, 6, 14, short, 32, rot_w - 12, fg + (255,), align="c")
    band_v = band.rotate(90, expand=True)
    im.alpha_composite(band_v, ((W - band_v.width) // 2, 98))
    return im


def tex_pole_sign(sign_tex_dir, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    _, _, b1, b2 = WELCOME_COPY[code]
    W, H = 160, 224
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, W - 4, 9], fill=accent + (255,))
    fl = draw_flag(code, 84, 52)
    im.alpha_composite(fl, ((W - fl.width) // 2, 18))
    ic = load_icon(sign_tex_dir, "passport_control", 58)
    im.alpha_composite(ic, ((W - 58) // 2, 82))
    draw_fitted_text(im, 10, 146, b1, 22, W - 20, fg + (255,), align="c")
    draw_fitted_text(im, 10, 174, b2, 16, W - 20, sub_fg + (255,), align="c")
    return im


def tex_wall_2x1(sign_tex_dir, topic, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    W, H = 256, 128
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, 9, fh - 4], fill=accent + (255,))
    info = WAYFINDING[topic]
    t1, t2 = info[code]
    ic = load_icon(sign_tex_dir, info["dir_icon"], 78)
    im.alpha_composite(ic, (18, (fh - 78) // 2))
    draw_fitted_text(im, 106, 20, t1, 26, W - 118, fg + (255,))
    draw_fitted_text(im, 106, 58, t2, 18, W - 118, sub_fg + (255,))
    return im


def tex_wall_4x2(sign_tex_dir, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    w1, w2, b1, _ = WELCOME_COPY[code]
    W, H = 384, 208
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, W - 4, 9], fill=accent + (255,))
    fl = draw_flag(code, 92, 58)
    im.alpha_composite(fl, (20, 20))
    draw_fitted_text(im, 130, 18, w1, 30, W - 148, fg + (255,))
    draw_fitted_text(im, 130, 58, w2, 20, W - 148, sub_fg + (255,))
    d.line([(20, 102), (W - 20, 102)], fill=(210, 220, 232, 255), width=2)
    ix = 20
    for iname in ("passport_control", "platform_access_right", "exit_right"):
        im.alpha_composite(load_icon(sign_tex_dir, iname, 62), (ix, 116))
        ix += 74
    draw_fitted_text(im, ix + 8, 132, b1, 22, W - ix - 24, fg + (255,))
    return im


def tex_wall_6x3(sign_tex_dir, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    w1, w2, b1, b2 = WELCOME_COPY[code]
    W, H = 512, 272
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, W - 4, 11], fill=accent + (255,))
    fl = draw_flag(code, 116, 74)
    im.alpha_composite(fl, (24, 24))
    draw_fitted_text(im, 162, 22, w1, 38, W - 186, fg + (255,))
    draw_fitted_text(im, 162, 70, w2, 24, W - 186, sub_fg + (255,))
    d.line([(24, 118), (W - 24, 118)], fill=(210, 220, 232, 255), width=2)

    cols = [
        ("passport_control", b1, b2),
        ("international_departures_right", WAYFINDING["departures"][code][0], WAYFINDING["departures"][code][1]),
        ("platform_access_right", WAYFINDING["platforms"][code][0], WAYFINDING["platforms"][code][1]),
    ]
    cw = (W - 48) // 3
    for i, (ic_name, l1, l2) in enumerate(cols):
        cx = 24 + i * cw
        im.alpha_composite(load_icon(sign_tex_dir, ic_name, 52), (cx, 136))
        draw_fitted_text(im, cx, 194, l1, 18, cw - 12, fg + (255,))
        draw_fitted_text(im, cx, 218, l2, 14, cw - 12, sub_fg + (255,))
    return im


def tex_directory(sign_tex_dir, kind, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    W, H = 384, 320
    im = Image.new("RGBA", (W, H), hex_rgba(bg))
    d = ImageDraw.Draw(im)
    face_h = int(round(H * 0.92))
    d.rectangle([0, face_h, W // 2, H], fill=(18, 24, 32, 255))
    d.rectangle([W // 2, face_h, W, H], fill=(156, 165, 176, 255))

    rows = (
        ["departures", "arrivals", "exit"]
        if kind == "concourse"
        else ["passport", "platforms", "exit"]
    )
    # 3 UV bands matching directory_36x285.obj: top [0..0.31*H], mid [0.315*H..0.615*H], bot [0.62*H..0.92*H]
    bands = [(0, int(H * 0.305)), (int(H * 0.312), int(H * 0.612)), (int(H * 0.620), face_h)]
    for topic, (y0, y1) in zip(rows, bands):
        bh = y1 - y0
        d.rectangle([2, y0 + 1, W - 3, y1 - 2], fill=hex_rgba(bg), outline=(222, 230, 240, 255), width=2)
        d.rectangle([4, y0 + 3, 10, y1 - 4], fill=accent + (255,))
        info = WAYFINDING[topic]
        t1, t2 = info[code]
        im.alpha_composite(load_icon(sign_tex_dir, info["dir_icon"], 64), (18, y0 + (bh - 64) // 2))
        draw_fitted_text(im, 94, y0 + 14, t1, 26, W - 110, fg + (255,))
        draw_fitted_text(im, 94, y0 + 50, t2, 18, W - 110, sub_fg + (255,))
    return im


def tex_lane_single(sign_tex_dir, cat_key, code):
    _, bg, fg, sub_fg, accent = PALETTES[code]
    ic_name, copy_map = LANE_CATEGORIES[cat_key]
    l1, l2 = copy_map[code]
    W, H = 160, 256
    im, d, fh = base_sheet(W, H, bg)
    d.rectangle([3, 3, W - 4, 10], fill=accent + (255,))
    im.alpha_composite(load_icon(sign_tex_dir, ic_name, 92), ((W - 92) // 2, 24))
    head_col = accent + (255,) if code == "gb" else fg + (255,)
    draw_fitted_text(im, 10, 134, l1, 30, W - 20, head_col, align="c")
    draw_fitted_text(im, 10, 174, l2, 20, W - 20, sub_fg + (255,), align="c")
    return im


def tex_lane_triple(sign_tex_dir, code):
    W, H = 480, 256
    im = Image.new("RGBA", (W, H), (18, 24, 32, 255))
    cats = {
        "gb": ("uk", "eu", "other"),
        "fr": ("fr", "eu", "other"),
        "de": ("de", "eu", "other"),
        "ru": ("ru", "all", "other"),
    }[code]
    for i, cat in enumerate(cats):
        panel = tex_lane_single(sign_tex_dir, cat, code)
        im.paste(panel, (i * 160, 0))
    return im


# --------------------------------------------------------------------------- Entrypoint

def append_sign_families(signs_list, icon_names):
    """Appends Family 1 (Compact small=True) and Family 2 (Square pictogram customText="") MTR sign entries."""
    bg = "173A63"
    # Family 2: 56 Square pictogram cells (0.5x0.5 block, full icon, no text)
    for tex in icon_names:
        signs_list.append({
            "id": f"borderlink_icon_{tex}",
            "textureResource": f"borderlink_signs:textures/sign/{tex}.png",
            "customText": "",
            "small": False,
            "flipTexture": False,
            "flipCustomText": False,
            "backgroundColor": bg,
        })
    # Family 1a: 56 Compact pictogram cells (0.375x0.375 icon in 0.5 cell, no text)
    for tex in icon_names:
        signs_list.append({
            "id": f"borderlink_compact_{tex}",
            "textureResource": f"borderlink_signs:textures/sign/{tex}.png",
            "customText": "",
            "small": True,
            "flipTexture": False,
            "flipCustomText": False,
            "backgroundColor": bg,
        })
    # Family 1b: 112 Compact bilingual text signs (14 core wayfinding/category signs x 4 orders x normal/flipped)
    for sid in COMPACT_BILINGUAL_IDS:
        for order in ("fr", "uk", "de", "ru"):
            key = f"sign.borderlink.{sid}_{order}"
            for flipped in (False, True):
                signs_list.append({
                    "id": f"borderlink_compact_{sid}_{order}" + ("_flipped" if flipped else ""),
                    "textureResource": f"borderlink_signs:textures/sign/{sid}.png",
                    "customText": key,
                    "small": True,
                    "flipTexture": False,
                    "flipCustomText": flipped,
                    "backgroundColor": bg,
                })


def generate_objects(out_dir, lang_dict):
    """Writes Families 4–7 MTR 4 Custom Objects (.obj models + textures) and returns the mtr_custom_resources 'objects' list."""
    ns_dir = Path(out_dir) / "assets" / "borderlink_signs"
    sign_tex_dir = ns_dir / "textures" / "sign"
    obj_tex_dir = ns_dir / "textures" / "object"
    models_dir = ns_dir / "models"
    obj_tex_dir.mkdir(parents=True, exist_ok=True)
    models_dir.mkdir(parents=True, exist_ok=True)

    for fname, content in build_models().items():
        (models_dir / fname).write_bytes(content.encode("utf-8"))

    objects = []

    def add_obj(oid, title, color_hex, model_file, im):
        tex_name = oid.replace("borderlink_", "") + ".png"
        im.save(obj_tex_dir / tex_name, format="PNG", compress_level=9)
        tkey = f"object.borderlink_signs.{oid.replace('borderlink_', '')}"
        lang_dict[tkey] = title
        objects.append({
            "id": oid,
            "name": tkey,
            "color": color_hex,
            "modelResource": f"borderlink_signs:models/{model_file}",
            "flipTextureV": FLIP_TEXTURE_V,
            "textureResource": f"borderlink_signs:textures/object/{tex_name}",
        })

    # Family 4: Extra-wide suspended gantries (28 objects)
    for code in ("fr", "gb", "de", "ru"):
        cname, col, *_ = PALETTES[code]
        for w in (6, 8, 10):
            add_obj(f"borderlink_gantry_{w}_passport_{code}", f"BorderLink Gantry {w}m — Passport Control ({cname})",
                    col, f"gantry_{w}x1.obj", tex_gantry(sign_tex_dir, w, "passport", code))
        for w in (6, 8):
            add_obj(f"borderlink_gantry_{w}_departures_{code}", f"BorderLink Gantry {w}m — Departures ({cname})",
                    col, f"gantry_{w}x1.obj", tex_gantry(sign_tex_dir, w, "departures", code))
            add_obj(f"borderlink_gantry_{w}_arrivals_{code}", f"BorderLink Gantry {w}m — Arrivals ({cname})",
                    col, f"gantry_{w}x1.obj", tex_gantry(sign_tex_dir, w, "arrivals", code))

    # Family 5: Vertical hanging blades (20) + head-height pole signs (8) = 28 objects
    for code in ("fr", "gb", "de", "ru"):
        cname, col, *_ = PALETTES[code]
        for topic in ("passport", "departures", "arrivals", "exit", "platforms"):
            add_obj(f"borderlink_blade_{topic}_{code}", f"BorderLink Vertical Blade — {topic.title()} ({cname})",
                    col, "blade_05x2.obj", tex_blade(sign_tex_dir, topic, code))
    for code, (cname, col, *_) in PALETTES.items():
        add_obj(f"borderlink_pole_sign_{code}", f"BorderLink Pole Sign — Passport Control ({cname})",
                col, "pole_sign_1x14.obj", tex_pole_sign(sign_tex_dir, code))

    # Family 6: Wall-mounted panels (2x1: 20, 4x2: 8, 6x3: 4) = 32 objects
    for code in ("fr", "gb", "de", "ru"):
        cname, col, *_ = PALETTES[code]
        for topic in ("passport", "departures", "arrivals", "exit", "platforms"):
            add_obj(f"borderlink_wall_2x1_{topic}_{code}", f"BorderLink Wall Plaque 2x1 — {topic.title()} ({cname})",
                    col, "wall_2x1.obj", tex_wall_2x1(sign_tex_dir, topic, code))
    for code, (cname, col, *_) in PALETTES.items():
        add_obj(f"borderlink_wall_4x2_welcome_{code}", f"BorderLink Welcome Wall Panel 4x2 ({cname})",
                col, "wall_4x2.obj", tex_wall_4x2(sign_tex_dir, code))
    for code in ("fr", "gb", "de", "ru"):
        cname, col, *_ = PALETTES[code]
        add_obj(f"borderlink_wall_6x3_terminal_{code}", f"BorderLink Concourse Header Wall 6x3 ({cname})",
                col, "wall_6x3.obj", tex_wall_6x3(sign_tex_dir, code))

    # Family 7: Multi-panel directories (8) + modular single lane headers (28) + 3-up lane headers (4) = 40 objects
    for code in ("fr", "gb", "de", "ru"):
        cname, col, *_ = PALETTES[code]
        add_obj(f"borderlink_directory_concourse_{code}", f"BorderLink 3-Row Directory — Concourse ({cname})",
                col, "directory_36x285.obj", tex_directory(sign_tex_dir, "concourse", code))
        add_obj(f"borderlink_directory_border_{code}", f"BorderLink 3-Row Directory — Border Control ({cname})",
                col, "directory_36x285.obj", tex_directory(sign_tex_dir, "border", code))
        for cat in LANE_CATEGORIES:
            add_obj(f"borderlink_lane_{cat}_{code}", f"BorderLink Modular Lane Header — {cat.upper()} ({cname})",
                    col, "lane_single_12x22.obj", tex_lane_single(sign_tex_dir, cat, code))
        add_obj(f"borderlink_lane_triple_{code}", f"BorderLink 3-Lane Passport Header ({cname})",
                col, "lane_triple_36x22.obj", tex_lane_triple(sign_tex_dir, code))

    return objects
