#!/usr/bin/env python3
"""Generate the optional MTR Decoration Object pack with Pillow and the repository's Barlow typeface (PT Sans for Cyrillic)."""
import argparse
import json
import re
import tempfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

W, H = 128, 384
FLIP_TEXTURE_V = True  # OBJ V increases upwards; MTR image coordinates increase downwards.
ROOT = Path(__file__).resolve().parents[2]
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
CYRILLIC_FONT = ROOT / "assets-src/fonts/PTSans-Bold.ttf"   # Barlow has no Cyrillic glyphs
PACK = ROOT / "resourcepacks/borderlink-totems"
# Country: name, panel colour, flag dimensions, welcome (2 or 3 lines), border, second language.
C = {
    "fr": ("france", "14263C", (96, 64), ("Bienvenue", "en France"), ("Contrôle", "aux frontières"), ("Welcome", "to France")),
    "gb": ("united_kingdom", "131313", (108, 54), ("Welcome", "to the UK"), ("UK Border", "Control"), ("Bienvenue au", "Royaume-Uni")),
    "de": ("germany", "19334F", (100, 60), ("Willkommen", "in Deutschland"), ("Grenz-", "kontrolle"), ("Welcome", "to Germany")),
    "at": ("austria", "202A36", (96, 64), ("Willkommen", "in Österreich"), ("Grenz-", "kontrolle"), ("Welcome", "to Austria")),
    "be": ("belgium", "192638", (90, 78), ("Welkom", "Bienvenue"), ("Grens-", "controle"), ("Willkommen", "in Belgien")),
    "ie": ("ireland", "102C29", (108, 54), ("Fáilte", "go hÉirinn"), ("Border", "Control"), ("Welcome", "to Ireland")),
    "lu": ("luxembourg", "102A40", (100, 60), ("Wëllkomm", "zu Lëtzebuerg"), ("Grenz-", "kontroll"), ("Bienvenue au", "Luxembourg")),
    "ru": ("russia", "14244A", (96, 64), ("Добро", "пожаловать", "в Россию"), ("Пограничный", "контроль"), ("Welcome", "to Russia")),
    # the historical Soviet Union (SUN, #106): a dark crimson panel with gold, like the MPS station boards
    "su": ("soviet_union", "5A1519", (96, 48), ("Добро", "пожаловать", "в СССР"), ("Пограничный", "контроль СССР"), ("Welcome to", "the USSR")),
}
CYRILLIC = {"ru", "su"}
ACCENT = {"su": (230, 184, 58, 255)}   # keyline, flag frame and rule; the other totems use off-white
FLAG_JAVA = ROOT / "src/main/java/io/github/alexpitcher/borderlink/core/model/Flag.java"


def rgb(h): return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def flag(kind, w, h):
    f = Image.new("RGBA", (w, h)); d = ImageDraw.Draw(f)
    def bands(cols, vertical):
        for i, c in enumerate(cols):
            if vertical: d.rectangle([w * i // len(cols), 0, w * (i + 1) // len(cols), h], fill=c)
            else: d.rectangle([0, h * i // len(cols), w, h * (i + 1) // len(cols)], fill=c)
    if kind == "fr": bands([(0, 85, 164), (255, 255, 255), (239, 65, 53)], True)
    elif kind == "de": bands([(0, 0, 0), (221, 0, 0), (255, 206, 0)], False)
    elif kind == "at": bands([(237, 41, 57), (255, 255, 255), (237, 41, 57)], False)
    elif kind == "be": bands([(0, 0, 0), (253, 218, 36), (239, 51, 64)], True)
    elif kind == "ie": bands([(22, 155, 98), (255, 255, 255), (255, 136, 62)], True)
    elif kind == "lu": bands([(237, 41, 57), (255, 255, 255), (0, 161, 222)], False)
    elif kind == "ru": bands([(255, 255, 255), (0, 57, 166), (213, 43, 30)], False)
    elif kind == "su": soviet_flag(f)
    elif kind == "gb":
        # 60 x 30 construction grid. The red saltire is offset, not centred on white.
        f = Image.new("RGBA", (600, 300), "#012169")
        d = ImageDraw.Draw(f)
        red = "#C8102E"
        for y in (0, 300):
            d.line((0, y, 600, 300 - y), "white", 60)
        for y in (0, 300):
            d.polygon([(0, y), (300, 150), (300, 172), (0, y + 22)], red)
            d.polygon([(600, y), (300, 150), (300, 128), (600, y - 22)], red)
        for half, colour in ((50, "white"), (30, red)):
            d.rectangle((300 - half, 0, 299 + half, 299), colour)
            d.rectangle((0, 150 - half, 599, 149 + half), colour)
        return f.resize((w, h), Image.Resampling.LANCZOS)
    else:
        raise ValueError(f"Unknown flag: {kind}")
    return f


def soviet_flag(f):
    """The Soviet flag as the game draws it: the SUN preset's colours and Flag.java's 16x16 emblem mask and box, read from the source so there is one copy."""
    src = FLAG_JAVA.read_text(encoding="utf-8")
    mask = re.findall(r'"([.#]{16})"', src)
    ex, ey, ew, eh = (float(re.search(rf"EMBLEM_{n} = ([0-9.]+)", src).group(1)) for n in "XYWH")
    assert len(mask) == 16, "Flag.EMBLEM not found"
    w, h = f.size
    d = ImageDraw.Draw(f)
    d.rectangle([0, 0, w, h], fill=(204, 0, 0, 255))
    for y in range(h):
        v = (y + 0.5) / h
        if not 0 <= (v - ey) / eh < 1: continue
        row = mask[int((v - ey) / eh * 16)]
        for x in range(w):
            u = (x + 0.5) / w
            if 0 <= (u - ex) / ew < 1 and row[int((u - ex) / ew * 16)] == "#": f.putpixel((x, y), (255, 215, 0, 255))


def centred(d, y, text, maximum, fill="white", face=FONT):
    """Draws `text` centred at the largest size up to `maximum` that fits, and returns that size."""
    for size in range(maximum, 15, -1):
        font = ImageFont.truetype(str(face), size, layout_engine=ImageFont.Layout.BASIC)
        box = d.textbbox((W // 2, y), text, font=font, anchor="mm")
        if box[0] >= 7 and box[2] <= W - 7:
            d.text((W // 2, y), text, font=font, fill=fill, anchor="mm")
            return size
    raise ValueError(f"Split the line instead of shrinking below 16 px: {text}")


def totem(code, variant):
    _, col, dimensions, welcome, border, foot = C[code]
    im = Image.new("RGBA", (W, H), rgb(col)); d = ImageDraw.Draw(im)
    ink = ACCENT.get(code, (245, 247, 250, 255))
    d.rectangle([0, 0, W - 1, H - 1], outline=ink, width=2)                             # keyline frame
    d.rectangle([0, H - 20, W, H], fill=(10, 12, 16, 255))                              # plinth band (lowest 20 px)
    fl = flag(code, *dimensions)
    x, y = (W - fl.width) // 2, 73 - fl.height // 2
    d.rectangle((x - 2, y - 2, x + fl.width + 1, y + fl.height + 1), ink)
    im.paste(fl, (x, y))
    lines = welcome if variant == "welcome" else border
    face = CYRILLIC_FONT if code in CYRILLIC else FONT
    if len(lines) == 3:   # a long greeting split over three lines rather than shrunk below legibility
        for i, line in enumerate(lines):
            centred(d, 136 + i * 24, line, 22, face=face)
    else:
        first = centred(d, 147, lines[0], 25, face=face)
        second = 23 if variant == "border" else 21
        centred(d, 175, lines[1], second if first >= second else first, face=face)   # a shrunk first line pulls the second down with it
    d.line((18, 206, 109, 206), ACCENT.get(code, "#CEDBE9"), 2)
    if variant == "border":
        d.rounded_rectangle((37, 232, 90, 303), 5, outline="white", width=4)
        d.ellipse((48, 244, 79, 275), outline="white", width=3)
        d.ellipse((57, 244, 70, 275), outline="white", width=2)
        d.line((49, 259, 78, 259), "white", 2)
        d.line((50, 287, 77, 287), "white", 4)
    else:
        for i, line in enumerate(foot):
            centred(d, 243 + i * 23, line, 18, "#D3DEEC", face=face)
    return im


def obj():
    """Master model: a box 1 x 3 blocks, 0.125 deep, centred on the block in x/z, standing on y=0. Front (z+) and back (z-) carry the
    texture; the four narrow sides use a texel column of the plinth/keyline so they never stretch artwork. Units are blocks."""
    x0, x1, y1, z = -0.5, 0.5, 3.0, 0.0625
    v = [(x0, 0, z), (x1, 0, z), (x1, y1, z), (x0, y1, z), (x0, 0, -z), (x1, 0, -z), (x1, y1, -z), (x0, y1, -z)]
    vt = [(0, 0), (1, 0), (1, 1), (0, 1), (0.001, 0.001), (0.01, 0.001), (0.01, 0.01), (0.001, 0.01)]
    # MTR drops faces without a material group; the material name "default.png" selects the object's textureResource
    # (an empty or "_" name is MTR's plain white texture). Checked in MTR 4.0.5's ModelResourceLoader.
    out = ["# BorderLink national totem master (generated by scripts/totems/build_pack.py)", "g totem", "usemtl default.png"]
    out += ["v %g %g %g" % p for p in v] + ["vt %g %g" % p for p in vt]
    out += ["vn 0 0 1", "vn 0 0 -1", "vn 1 0 0", "vn -1 0 0", "vn 0 1 0", "vn 0 -1 0"]
    out += ["f 1/1/1 2/2/1 3/3/1 4/4/1",            # front
            "f 6/1/2 5/2/2 8/3/2 7/4/2",            # back
            "f 2/5/3 6/6/3 7/7/3 3/8/3", "f 5/5/4 1/6/4 4/7/4 8/8/4",
            "f 4/5/5 3/6/5 7/7/5 8/8/5", "f 1/5/6 5/6/6 6/7/6 2/8/6"]
    return "\n".join(out) + "\n"


def generate(out):
    ns = out / "assets/borderlink_totems"
    mtr = out / "assets/mtr"
    for folder in (ns / "textures/totem", ns / "models", mtr / "lang"):
        folder.mkdir(parents=True, exist_ok=True)
    (ns / "models/totem.obj").write_bytes(obj().encode())
    objects, lang = [], {}
    for code in C:
        for variant in ("welcome", "border"):
            totem(code, variant).save(ns / f"textures/totem/{code}_{variant}.png")
            oid = f"borderlink_totem_{code}_{variant}"
            objects.append({"id": oid, "name": f"object.borderlink_totems.{code}_{variant}", "color": C[code][1],
                            "modelResource": "borderlink_totems:models/totem.obj",
                            "flipTextureV": FLIP_TEXTURE_V,
                            "textureResource": f"borderlink_totems:textures/totem/{code}_{variant}.png"})
            lang[f"object.borderlink_totems.{code}_{variant}"] = f"{C[code][0].replace('_', ' ').title()} {variant} totem"
    metadata = {"pack": {"pack_format": 15, "description": "BorderLink national totems (optional, MTR decorations)"}}
    for path, data in ((mtr / "mtr_custom_resources.json", {"objects": objects}),
                       (mtr / "lang/en_us.json", lang), (out / "pack.mcmeta", metadata)):
        path.write_bytes(json.dumps(data, indent=2, ensure_ascii=False).encode())


def files(folder):
    return {p.relative_to(folder) for p in folder.rglob("*") if p.is_file()}


def check(out):
    with tempfile.TemporaryDirectory() as tmp:
        expected = Path(tmp)
        generate(expected)
        paths = files(expected)
        changed = paths ^ files(out)
        for path in paths - changed:
            if path.suffix == ".png":
                # PNG compression can differ across platforms. Compare the actual pixels.
                with Image.open(expected / path) as a, Image.open(out / path) as b:
                    if a.size != b.size or a.mode != b.mode or a.tobytes() != b.tobytes():
                        changed.add(path)
            elif (expected / path).read_bytes() != (out / path).read_bytes():
                changed.add(path)
        if changed:
            raise SystemExit("Totem pack differs from source: " + ", ".join(map(str, sorted(changed))))
    print(f"Verified {len(paths)} files in {out}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path, nargs="?", default=PACK)
    parser.add_argument("--check", action="store_true", help="Check the pack without rewriting it")
    args = parser.parse_args()
    if not args.check:
        generate(args.out)
    else:
        check(args.out)
