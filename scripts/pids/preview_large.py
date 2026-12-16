#!/usr/bin/env python3
"""SIMULATED design previews of the proposed large Decoration-Object boards (Stage 4; nothing here is implemented or an in-game screenshot).
Palettes, languages and status words are read from the real pack (resourcepacks/borderlink-pids ... themes/*.js, board.js) so the previews follow the
shipped themes. Canvas: 1 block = 60 px (as PIDS 1A). Rows are 13 px tall; rows per page follow from the height.
Usage: python3 scripts/pids/preview_large.py [--out DIR]"""
import argparse, glob, os, re
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
PACK = glob.glob(str(ROOT / "resourcepacks/borderlink-pids/assets/*/scripts"))[0]
BARLOW = str(ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"); PTSANS = str(ROOT / "assets-src/fonts/PTSans-Bold.ttf")
ORDER = ["FRA", "GBR", "DEU", "AUT", "BEL", "LUX", "IRL", "RUS", "NEUTRAL"]
WORDS = {  # from board.js BL.W
    "dep": {"en": "Departures", "fr": "Départs", "de": "Abfahrt", "ru": "Отправление"}, "arr": {"en": "Arrivals", "fr": "Arrivées", "de": "Ankunft", "ru": "Прибытие"},
    "cancelled": {"en": "Cancelled", "fr": "Supprimé", "de": "Fällt aus", "ru": "Отменён"}, "delayed": {"en": "Delayed", "fr": "Retardé", "de": "Verspätet", "ru": "Задерж."},
    "exp": {"en": "Exp", "fr": "Prévu", "de": "Erw.", "ru": "Ожид."}, "ontime": {"en": "On time", "fr": "À l'heure", "de": "Pünktlich", "ru": "По расп."},
    "min": {"en": "min", "fr": "min", "de": "Min", "ru": "мин"}, "sched": {"en": "Scheduled", "fr": "Prévu", "de": "Planmäßig", "ru": "По расп."},
    "page": {"en": "page", "fr": "page", "de": "Seite", "ru": "стр."}}
CITY = {  # name per language
    "Lille": "Lille", "Brussels": {"fr": "Bruxelles", "de": "Brüssel", "ru": "Брюссель"}, "London": {"fr": "Londres", "de": "London", "ru": "Лондон"},
    "Strasbourg": {"de": "Straßburg", "ru": "Страсбург"}, "Berlin": {"ru": "Берлин"}, "Luxembourg": {"fr": "Luxembourg", "de": "Luxemburg", "ru": "Люксембург"},
    "Cologne": {"fr": "Cologne", "de": "Köln", "ru": "Кёльн"}, "Lyon": {"ru": "Лион"}, "Amsterdam": {"ru": "Амстердам"}, "Marseille": {"ru": "Марсель"},
    "Bordeaux": {"ru": "Бордо"}, "Nantes": {"ru": "Нант"}, "Rennes": {"ru": "Ренн"}, "Geneva": {"fr": "Genève", "de": "Genf", "ru": "Женева"},
    "Milan": {"fr": "Milan", "de": "Mailand", "ru": "Милан"}, "Zurich": {"fr": "Zurich", "de": "Zürich", "ru": "Цюрих"}, "Basel": {"ru": "Базель"},
    "Toulouse": {"ru": "Тулуза"}, "Nice": {"ru": "Ницца"}, "Dijon": {"ru": "Дижон"}}
# (scheduled, city, platform, state, delay_min)  state: ok | late | cancel | sched
SVC = [("14:44", "Lille", "2", "ok", 0), ("14:46", "Brussels", "4", "ok", 0), ("14:52", "London", "1", "late", 3), ("14:55", "Strasbourg", "3", "ok", 0),
       ("14:58", "Berlin", "5", "sched", 0), ("15:02", "Luxembourg", "2", "sched", 0), ("15:05", "Cologne", "4", "sched", 0), ("15:10", "Lyon", "1", "cancel", 0),
       ("15:14", "Amsterdam", "6", "late", 6), ("15:18", "Marseille", "3", "sched", 0), ("15:22", "Bordeaux", "2", "sched", 0), ("15:26", "Nantes", "5", "cancel", 0),
       ("15:30", "Rennes", "4", "sched", 0), ("15:34", "Geneva", "1", "sched", 0), ("15:38", "Milan", "6", "sched", 0), ("15:42", "Zurich", "3", "sched", 0),
       ("15:46", "Basel", "2", "sched", 0), ("15:50", "Toulouse", "5", "sched", 0), ("15:54", "Nice", "4", "sched", 0), ("15:58", "Dijon", "1", "sched", 0)]
PER = {(6, 2): 6, (8, 3): 9, (10, 4): 12, (2, 4): 10, (3, 6): 16}  # proposed rows per page (readability cap)
COMB = {(6, 2): 3, (8, 3): 7, (10, 4): 10}  # rows per list in combined mode
ROW_H, HEAD_H, COL_H, FOOT_H = 13, 15, 8, 7
STATUS = {"ok": 0x6DD59A, "late": 0xFFC65B, "sched": 0xB8CBDC, "cancel": 0xFF7A7A}


def theme(code):
    src = open(os.path.join(PACK, "themes", code.lower() + ".js"), encoding="utf8").read()
    g = lambda k: int(re.search(k + r":\s*0x([0-9A-Fa-f]{6})", src).group(1), 16)
    langs = re.search(r'langs:\s*\[([^\]]*)\]', src).group(1).replace('"', "").replace(" ", "").split(",")
    return dict(code=code, bg=g("bg"), text=g("text"), accent=g("accent"), muted=g("muted"), stripe=g("stripe"), lang=langs[0], rzd="rzd" in src, mono=code == "GBR")


def rgb(c): return (c >> 16 & 255, c >> 8 & 255, c & 255)
def font(px, cyr=False): return ImageFont.truetype(PTSANS if cyr else BARLOW, max(6, int(px)))
def city(name, lang): c = CITY.get(name, name); return c if isinstance(c, str) else c.get(lang, name)
def word(k, lang): return WORDS[k].get(lang, WORDS[k]["en"])


def text(img, K, x, y, s, px, maxw, col, align="l"):
    """Draws s at canvas px (x,y); squeezes (never stretches) by shrinking the size first, then, only as the last resort, truncating."""
    cyr = any("Ѐ" <= ch <= "ӿ" for ch in s); size = px * K
    f = font(size, cyr)
    while f.getlength(s) > maxw * K and size > px * K * 0.72: size -= 1; f = font(size, cyr)
    while f.getlength(s) > maxw * K and len(s) > 2: s = s[:-2] + "…" if not s.endswith("…") else s[:-2] + "…"; f = font(size, cyr)
    d = ImageDraw.Draw(img); w = f.getlength(s); X = x * K - (w if align == "r" else w / 2 if align == "c" else 0)
    d.text((X, y * K), s, font=f, fill=rgb(col) if isinstance(col, int) else col)


def pick(rows, mode, page, per):
    rows = [r for r in rows]; i = page * per; return rows[i:i + per], (len(rows) + per - 1) // per


def column(img, K, T, x0, y0, w, h, mode, page, extra_title=None, per=None):
    """One list column (a departures or an arrivals list) inside the canvas rectangle (x0,y0,w,h)."""
    lang = T["lang"]; d = ImageDraw.Draw(img)
    title = extra_title or word("arr" if mode == "arr" else "dep", lang)
    if T["rzd"]: d.rectangle([x0 * K, y0 * K, (x0 + w) * K, (y0 + HEAD_H) * K], fill=rgb(T["accent"])); tcol = 0xFFFFFF
    else: tcol = T["text"]
    text(img, K, x0 + 3, y0 + 1.2, title, 10.5, w * 0.6, tcol)
    text(img, K, x0 + w - 3, y0 + 1.2, "14:41", 10.5, w * 0.25, tcol, "r")
    if not T["rzd"]: d.rectangle([(x0 + 2) * K, (y0 + HEAD_H - 1) * K, (x0 + w - 2) * K, (y0 + HEAD_H - 1 + 0.7) * K], fill=rgb(T["accent"]))
    narrow = w < 190
    cols = [("Time", 0.02, 0.14), ("Destination" if mode == "dep" else "From", 0.17, 0.43 if not narrow else 0.40), ("Status", 0.62, 0.28), ("Pl.", 0.93, 0.06)]
    for lab, fx, fw in cols: text(img, K, x0 + w * fx, y0 + HEAD_H + 0.3, lab if lang == "en" else lab, 5.8, w * fw, T["muted"])
    top = y0 + HEAD_H + COL_H; per = per or int((h - HEAD_H - COL_H - FOOT_H) // ROW_H); RH = (h - HEAD_H - COL_H - FOOT_H) / per; f = min(RH / ROW_H, 1.2)
    rows, pages = pick(SVC, mode, page, per)
    for i, (t, c, pl, st, dl) in enumerate(rows):
        y = top + i * RH; canc = st == "cancel"
        if i % 2: d.rectangle([(x0 + 1) * K, y * K, (x0 + w - 1) * K, (y + RH) * K], fill=rgb(T["stripe"]))
        base = T["muted"] if canc else T["text"]; ty = y + 1.4 * f
        text(img, K, x0 + w * 0.02, ty, t, 8.6 * f, w * 0.14, base)
        name = city(c, lang) if mode == "dep" else city(c, lang)
        text(img, K, x0 + w * 0.17, ty, name, 8.6 * f, w * (0.40 if narrow else 0.43), base)
        if canc: d.line([(x0 + w * 0.17) * K, (y + ROW_H / 2) * K, (x0 + w * 0.17 + w * 0.2) * K, (y + RH * 0.58) * K], fill=rgb(STATUS["cancel"]), width=max(1, K))
        if canc: s, col = word("cancelled", lang), STATUS["cancel"]
        elif st == "late": s, col = "%s %s%02d" % (word("exp", lang), t[:3], int(t[3:]) + dl), STATUS["late"]
        elif st == "ok": s, col = word("ontime", lang), STATUS["ok"]
        else: s, col = word("sched", lang), STATUS["sched"]
        if T["mono"]: col = T["text"]
        text(img, K, x0 + w * 0.62, ty, s, 8.2 * f, w * 0.29, col)
        d.rounded_rectangle([(x0 + w * 0.925) * K, (y + 1.6 * f) * K, (x0 + w * 0.985) * K, (y + RH - 1.6 * f) * K], radius=K, fill=rgb(T["accent"]))
        text(img, K, x0 + w * 0.955, ty, pl, 7.8 * f, w * 0.05, 0x000000 if T["mono"] or T["code"] in ("FRA", "BEL", "IRL", "NEUTRAL") else 0xFFFFFF, "c")
    if pages > 1: text(img, K, x0 + w - 3, y0 + h - FOOT_H + 0.5, "%s %d/%d" % (word("page", lang), page + 1, pages), 5.8, w * 0.3, T["muted"], "r")
    return per


def board(code, wb, hb, mode, K=3, page=0):
    T = theme(code); W, H = wb * 60, hb * 60
    img = Image.new("RGB", (W * K, H * K), rgb(T["bg"]))
    if mode == "both":
        if wb >= 8:  # landscape: departures and arrivals side by side
            half = W // 2; a = column(img, K, T, 0, 0, half, H, "dep", page, per=COMB[(wb, hb)]); b = column(img, K, T, half, 0, half, H, "arr", page, per=COMB[(wb, hb)])
            ImageDraw.Draw(img).rectangle([half * K - 1, 4 * K, half * K + 1, (H - 4) * K], fill=rgb(T["muted"])); per = (a, b)
        else:        # small or portrait: stacked halves
            half = H // 2; a = column(img, K, T, 0, 0, W, half, "dep", page, per=PER[(wb, hb)] // 2); b = column(img, K, T, 0, half, W, half, "arr", page, per=PER[(wb, hb)] // 2); per = (a, b)
    else:
        per = column(img, K, T, 0, 0, W, H, mode, page, per=PER[(wb, hb)])
    return img, per


def sheet(items, cols, title, sub, out, pad=24, K=3, scale=1.0):
    """items: (label, image). Lays out in a grid under a title."""
    ims = [(l, i.resize((int(i.width * scale), int(i.height * scale)), Image.LANCZOS) if scale != 1 else i) for l, i in items]
    cw = max(i.width for _, i in ims); chh = max(i.height for _, i in ims); rows = (len(ims) + cols - 1) // cols
    S = Image.new("RGB", (pad + cols * (cw + pad), 90 + rows * (chh + 40 + pad)), (240, 243, 246)); d = ImageDraw.Draw(S)
    d.text((pad, 12), title, font=font(26), fill=(30, 36, 44)); d.text((pad, 50), sub, font=font(17), fill=(70, 78, 90))
    for n, (l, i) in enumerate(ims):
        x = pad + (n % cols) * (cw + pad); y = 90 + (n // cols) * (chh + 40 + pad)
        d.text((x, y), l, font=font(17), fill=(30, 36, 44)); S.paste(i, (x, y + 28)); d.rectangle([x - 1, y + 27, x + i.width, y + 28 + i.height], outline=(120, 128, 140))
    S.save(out); print("wrote", out, S.size)


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default=str(ROOT / "docs/evidence/design-proposals/level2-large-boards-v2")); o = Path(ap.parse_args().out); o.mkdir(parents=True, exist_ok=True)
    NOTE = "SIMULATED design preview (Pillow, pack palettes/words/font); not implemented, not an in-game screenshot. 1 block = 60 px; rows 13 px."
    # 1. every size, FRA departures
    sizes = [("6 x 2 landscape (360x120)", 6, 2), ("8 x 3 landscape (480x180)", 8, 3), ("10 x 4 landscape (600x240)", 10, 4)]
    items = []
    for l, w, h in sizes:
        im, per = board("FRA", w, h, "dep"); items.append(("%s: %d rows per page, %d services -> %d pages" % (l, per, len(SVC), -(-len(SVC) // per)), im))
    for l, w, h in [("2 x 4 portrait (120x240)", 2, 4), ("3 x 6 portrait (180x360)", 3, 6)]:
        im, per = board("FRA", w, h, "dep"); items.append(("%s: %d rows per page" % (l, per), im))
    sheet(items, 2, "Large boards: all five sizes (FRA theme, departures)", NOTE, o / "1_sizes.png", scale=0.9)
    # 2. modes at 8x3 and 10x4 and portrait
    items = []
    for code in ("FRA", "GBR"):
        for mode, nm in (("dep", "Departures"), ("arr", "Arrivals"), ("both", "Combined")):
            im, per = board(code, 10, 4, mode); items.append(("%s 10x4 %s" % (code, nm), im))
    for mode, nm in (("both", "Combined 6x2 (stacked)"),):
        im, per = board("DEU", 6, 2, mode); items.append(("DEU " + nm, im))
        im, per = board("DEU", 8, 3, mode); items.append(("DEU 8x3 Combined (side by side)", im))
    sheet(items, 2, "Modes: departures, arrivals and combined", NOTE, o / "2_modes.png", scale=0.9)
    # 3. every national theme at 10x4 combined
    items = [(c + " 10x4 combined", board(c, 10, 4, "both")[0]) for c in ORDER]
    sheet(items, 2, "All national themes (10 x 4, combined mode)", NOTE + " NLD is not in the shipped pack.", o / "3_themes_10x4.png", scale=0.9)
    # 4. portrait in several themes, two pages
    items = []
    for code in ("FRA", "GBR", "DEU", "RUS"):
        items.append((code + " 3x6 page 1", board(code, 3, 6, "dep", page=0)[0])); items.append((code + " 3x6 page 2", board(code, 3, 6, "dep", page=1)[0]))
    items += [("FRA 2x4 page 1", board("FRA", 2, 4, "dep", page=0)[0]), ("FRA 2x4 page 2", board("FRA", 2, 4, "dep", page=1)[0])]
    sheet(items, 4, "Portrait boards, paging, themes", NOTE, o / "4_portrait.png", scale=0.9)
    # 5. small themes at 6x2 and 8x3
    items = []
    for code in ORDER: items.append((code + " 8x3 departures", board(code, 8, 3, "dep")[0]))
    sheet(items, 3, "All themes at 8 x 3 (departures)", NOTE, o / "5_themes_8x3.png", scale=0.8)


if __name__ == "__main__":
    main()
