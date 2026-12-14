#!/usr/bin/env python3
"""Generate the optional BorderLink station advertising pack for Tianjin Metro's PIDS (pids_tianjin_ads.json).

    python3 scripts/station_ads/build_pack.py            # write resourcepacks/borderlink-station-ads
    python3 scripts/station_ads/build_pack.py --check    # regenerate in a temporary folder and compare
    python3 scripts/station_ads/build_pack.py --preview  # build/preview/station-ads.png contact sheet

Tianjin Metro reads assets/tjmetro/pids_tianjin_ads.json from every resource pack and merges the categories, so this pack
adds its own two categories beside the addon's. Images are 512x281 (the addon's 1.82 aspect ratio). Everything is drawn here
with Pillow and the repository's Barlow font: original flat illustrations, fictional places (the example countries Aurelia
and Borealis) and a fictional brand. Usage: see docs/guides/station-advertising.md.
"""
import argparse
import json
import math
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacks" / "borderlink-station-ads"
NS = "borderlink_ads"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
W, H, K = 512, 281, 3   # drawn at 3x, reduced with LANCZOS

NAVY, OFFWHITE, MUTED = (23, 58, 99), (245, 247, 250), (190, 205, 224)


def font(px):
    return ImageFont.truetype(str(FONT), px * K, layout_engine=ImageFont.Layout.BASIC)


def canvas(bg):
    im = Image.new("RGB", (W * K, H * K), bg)
    return im, ImageDraw.Draw(im)


def finish(im):
    return im.resize((W, H), Image.LANCZOS)


def s(*v):
    return [x * K for x in v]


def text_block(d, x, y, head, colour=OFFWHITE, width=270):
    """The headline only, up to two lines, as large as fits `width`. The PIDS shows the poster at about half a block and
    scrolls the advert's text beneath it, so the poster carries no small print (found on a real client)."""
    lines = head.split("\n")
    for size in range(52, 20, -1):
        f = font(size)
        if all(d.textlength(line, font=f) <= width * K for line in lines):
            break
    yy = y * K
    for line in lines:
        d.text((x * K, yy), line, font=f, fill=colour)
        yy += int(size * 1.12 * K)


def brand_strip(d, colour, label):
    d.rectangle(s(0, H - 30, W, H), fill=colour)
    d.text((16 * K, (H - 24) * K), label, font=font(18), fill=OFFWHITE)


# ------------------------------------------------------------------------------------------------ posters

def passport_ready():
    im, d = canvas(NAVY)
    d.rounded_rectangle(s(318, 46, 438, 206), 10 * K, fill=(16, 42, 74), outline=OFFWHITE, width=5 * K)
    d.ellipse(s(348, 82, 408, 142), outline=OFFWHITE, width=5 * K)
    d.ellipse(s(366, 82, 390, 142), outline=OFFWHITE, width=3 * K)
    d.line(s(348, 112, 408, 112), fill=OFFWHITE, width=3 * K)
    d.line(s(346, 172, 410, 172), fill=OFFWHITE, width=6 * K)
    for x0 in (452, 486):   # e-gate leaves
        d.rounded_rectangle(s(x0, 96, x0 + 14, 206), 4 * K, fill=(80, 170, 120))
    text_block(d, 24, 70, "Passport\nready?")
    brand_strip(d, (12, 30, 54), "BorderLink travel information")
    return finish(im)


def kiosk_renew():
    im, d = canvas((18, 92, 104))
    d.rounded_rectangle(s(330, 40, 440, 216), 12 * K, fill=(235, 240, 244))
    d.rounded_rectangle(s(344, 56, 426, 122), 6 * K, fill=(18, 60, 80))
    d.rounded_rectangle(s(356, 70, 380, 104), 3 * K, outline=(120, 220, 200), width=3 * K)
    d.line(s(390, 78, 414, 78), fill=(120, 220, 200), width=3 * K)
    d.line(s(390, 92, 408, 92), fill=(120, 220, 200), width=3 * K)
    d.rectangle(s(356, 140, 414, 146), fill=(60, 70, 80))
    d.rectangle(s(366, 216, 404, 236), fill=(200, 208, 214))
    text_block(d, 24, 70, "Renew in\nminutes")
    brand_strip(d, (10, 64, 72), "BorderLink travel information")
    return finish(im)


def luggage():
    im, d = canvas((32, 36, 44))
    amber = (242, 176, 30)
    d.rounded_rectangle(s(338, 78, 446, 214), 14 * K, fill=amber)
    d.rounded_rectangle(s(370, 50, 414, 82), 8 * K, outline=amber, width=7 * K)
    for x in (366, 418):
        d.rectangle(s(x - 3, 92, x + 3, 200), fill=(196, 136, 14))
    d.ellipse(s(348, 210, 366, 228), fill=(20, 20, 24))
    d.ellipse(s(418, 210, 436, 228), fill=(20, 20, 24))
    text_block(d, 24, 70, "Keep your\nluggage with you")
    brand_strip(d, (20, 22, 28), "BorderLink travel information")
    return finish(im)


def old_town():
    im, d = canvas((242, 162, 108))
    for i in range(H):   # sunset gradient
        t = i / H
        d.line(s(0, i, W, i), fill=(int(240 - 40 * t), int(150 - 30 * t), int(110 + 40 * t)), width=K)
    d.ellipse(s(372, 60, 432, 120), fill=(255, 224, 150))
    sil = (70, 46, 72)
    for x, w, h, roof in ((250, 40, 90, "gable"), (288, 30, 120, "spire"), (316, 46, 80, "gable"), (360, 34, 140, "dome"),
                         (392, 50, 96, "gable"), (440, 30, 110, "spire"), (468, 44, 84, "gable")):
        y = H - 26 - h
        d.rectangle(s(x, y, x + w, H - 26), fill=sil)
        if roof == "gable":
            d.polygon(s(x - 2, y, x + w / 2, y - 18, x + w + 2, y), fill=sil)
        elif roof == "spire":
            d.polygon(s(x + 4, y, x + w / 2, y - 46, x + w - 4, y), fill=sil)
        else:
            d.pieslice(s(x, y - w / 2, x + w, y + w / 2), 180, 360, fill=sil)
    text_block(d, 24, 66, "Aurelia\nold town", colour=(255, 255, 255), width=220)
    brand_strip(d, (70, 46, 72), "Visit Aurelia")
    return finish(im)


def coffee():
    im, d = canvas((236, 226, 210))
    brown = (96, 62, 40)
    d.rounded_rectangle(s(340, 104, 430, 206), 14 * K, fill=brown)
    d.ellipse(s(418, 126, 458, 176), outline=brown, width=9 * K)
    d.ellipse(s(326, 200, 444, 222), fill=(206, 192, 172))
    for i, x in enumerate((360, 384, 408)):   # steam
        pts = [(x + 6 * math.sin(t / 6 + i), 92 - t) for t in range(0, 48, 2)]
        d.line([(px * K, py * K) for px, py in pts], fill=(150, 120, 96), width=4 * K, joint="curve")
    text_block(d, 24, 70, "Northbound\nCoffee", colour=brown)
    brand_strip(d, brown, "Northbound Coffee")
    return finish(im)


def night_train():
    im, d = canvas((14, 22, 52))
    for x, y, r in ((300, 40, 2), (340, 70, 1.5), (420, 30, 2), (470, 80, 1.5), (380, 110, 1.5), (250, 90, 1), (490, 46, 1)):
        d.ellipse(s(x - r, y - r, x + r, y + r), fill=(240, 240, 255))
    d.ellipse(s(420, 44, 468, 92), fill=(250, 240, 200))
    d.ellipse(s(436, 38, 480, 86), fill=(14, 22, 52))
    d.rectangle(s(230, 222, W, 228), fill=(60, 66, 90))      # rail
    d.rounded_rectangle(s(250, 176, 500, 222), 10 * K, fill=(40, 56, 110))
    d.polygon(s(226, 222, 250, 176, 264, 176, 264, 222), fill=(40, 56, 110))
    for x in range(276, 490, 30):
        d.rounded_rectangle(s(x, 186, x + 20, 200), 2 * K, fill=(255, 214, 120))
    text_block(d, 24, 66, "Sleep your way\nto Borealis", width=200)
    brand_strip(d, (8, 12, 34), "Borealis night trains")
    return finish(im)


CATEGORIES = {
    "borderlink_travel": ("Travel information", "Passport, e-gate and station advice", "173A63",
                          [("passport_ready", passport_ready, "Passport ready? Open it at the photo page before the e-gates."),
                           ("kiosk_renew", kiosk_renew, "Renew your passport in minutes at the self-service kiosks."),
                           ("luggage", luggage, "Keep your luggage with you at all times.")]),
    "borderlink_city": ("Aurelia and Borealis", "Fictional local and travel adverts", "1F7A5C",
                        [("old_town", old_town, "Visit Aurelia old town, ten minutes from the station."),
                         ("coffee", coffee, "Northbound Coffee: hot drinks to take on board."),
                         ("night_train", night_train, "Night trains to Borealis every evening.")]),
}


def generate(out):
    tex = out / "assets" / NS / "textures" / "advertisements"
    tex.mkdir(parents=True, exist_ok=True)
    (out / "assets" / "tjmetro").mkdir(parents=True, exist_ok=True)
    (out / "assets" / NS / "lang").mkdir(parents=True, exist_ok=True)
    ads, lang = {}, {}
    for cid, (name, desc, colour, items) in CATEGORIES.items():
        entries = []
        for aid, draw, text in items:
            draw().save(tex / f"{aid}.png")
            key = f"advertisement.{NS}.{aid}"
            lang[key] = text
            entries.append({"image": f"{NS}:textures/advertisements/{aid}.png", "text": key, "url": None})
        lang[f"advertisement.{NS}.{cid}.name"] = name
        lang[f"advertisement.{NS}.{cid}.description"] = desc
        ads[cid] = {"name": f"advertisement.{NS}.{cid}.name", "description": f"advertisement.{NS}.{cid}.description",
                    "color": colour, "advertisements": entries}
    meta = {"pack": {"pack_format": 15, "description": "BorderLink station adverts for Tianjin Metro PIDS (optional)"}}
    for path, data in ((out / "assets/tjmetro/pids_tianjin_ads.json", ads), (out / "assets" / NS / "lang/en_us.json", lang),
                       (out / "pack.mcmeta", meta)):
        path.write_bytes(json.dumps(data, indent=2, ensure_ascii=False).encode())


def check(out):
    def listing(folder):
        return {p.relative_to(folder) for p in folder.rglob("*") if p.is_file()}
    with tempfile.TemporaryDirectory() as tmp:
        exp = Path(tmp)
        generate(exp)
        changed = listing(exp) ^ listing(out)
        for path in listing(exp) - changed:
            if path.suffix == ".png":
                with Image.open(exp / path) as a, Image.open(out / path) as b:
                    if a.size != b.size or a.convert("RGB").tobytes() != b.convert("RGB").tobytes():
                        changed.add(path)
            elif (exp / path).read_bytes() != (out / path).read_bytes():
                changed.add(path)
        if changed:
            raise SystemExit("station ads pack differs from source: " + ", ".join(map(str, sorted(changed))))
    print(f"Verified {sum(len(c[3]) for c in CATEGORIES.values())} adverts in {out}")


def preview():
    items = [draw() for c in CATEGORIES.values() for _, draw, _ in c[3]]
    sheet = Image.new("RGB", (2 * W + 30, 3 * H + 40), (217, 224, 231))
    for i, im in enumerate(items):
        sheet.paste(im, (10 + (i // 3) * (W + 10), 10 + (i % 3) * (H + 10)))
    out = ROOT / "build/preview/station-ads.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--preview", action="store_true")
    a = ap.parse_args()
    if a.preview:
        preview()
    elif a.check:
        check(PACK)
    else:
        generate(PACK)
        print(f"wrote {PACK}")
