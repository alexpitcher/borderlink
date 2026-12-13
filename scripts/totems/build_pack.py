#!/usr/bin/env python3
"""Builds the optional BorderLink national totems pack (MTR 4.0.5 "objects": a model + a texture, placed with MTR's decoration tool).
One shared master model (1 x 3 blocks, 2 px / 0.125 block thick) and a 128x384 texture per country and variant (welcome, border).
Everything is drawn here with Pillow + DejaVu Sans (stdlib-style, deterministic); flags are simple geometric drawings.
Usage: build_pack.py <out_dir>"""
import json, os, sys
from PIL import Image, ImageDraw, ImageFont

W, H = 128, 384
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_R = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
# country: (alpha-3 id, panel colour, flag kind, welcome (l1,l2), border (l1,l2), footer)
C = {
    "fr": ("france", "14263C", "fr", ("Bienvenue", "en France"), ("Contrôle", "aux frontières"), "Welcome to France"),
    "gb": ("united_kingdom", "131313", "uk", ("Welcome", "to the UK"), ("UK Border", "Control"), "Bienvenue au Royaume-Uni"),
    "de": ("germany", "19334F", "de", ("Willkommen", "in Deutschland"), ("Grenz-", "kontrolle"), "Welcome to Germany"),
    "at": ("austria", "202A36", "at", ("Willkommen", "in Österreich"), ("Grenz-", "kontrolle"), "Welcome to Austria"),
    "be": ("belgium", "192638", "be", ("Welkom", "Bienvenue"), ("Grens-", "controle"), "Willkommen in Belgien"),
    "ie": ("ireland", "102C29", "ie", ("Fáilte", "go hÉirinn"), ("Border", "Control"), "Welcome to Ireland"),
    "lu": ("luxembourg", "102A40", "lu", ("Wëllkomm", "zu Lëtzebuerg"), ("Grenz-", "kontroll"), "Bienvenue au Luxembourg"),
}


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
    elif kind == "uk":
        d.rectangle([0, 0, w, h], fill=(1, 33, 105))
        for a, b in (((0, 0), (w, h)), ((0, h), (w, 0))): d.line([a, b], fill=(255, 255, 255), width=max(2, h // 5))
        for a, b in (((0, 0), (w, h)), ((0, h), (w, 0))): d.line([a, b], fill=(200, 16, 46), width=max(1, h // 12))
        d.rectangle([0, h * .35, w, h * .65], fill=(255, 255, 255)); d.rectangle([w * .5 - h * .15, 0, w * .5 + h * .15, h], fill=(255, 255, 255))
        d.rectangle([0, h * .42, w, h * .58], fill=(200, 16, 46)); d.rectangle([w * .5 - h * .08, 0, w * .5 + h * .08, h], fill=(200, 16, 46))
    return f


def fit(d, text, size, maxw, path=FONT):
    while size > 6:
        f = ImageFont.truetype(path, size)
        if d.textlength(text, font=f) <= maxw: return f
        size -= 1
    return ImageFont.truetype(path, 6)


def centred(d, y, text, font, fill):
    d.text(((W - d.textlength(text, font=font)) / 2, y), text, font=font, fill=fill)


def totem(code, variant):
    name, col, fk, welcome, border, foot = C[code]
    im = Image.new("RGBA", (W, H), rgb(col)); d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W - 1, H - 1], outline=(245, 247, 250, 255), width=2)          # keyline frame
    d.rectangle([0, H - 20, W, H], fill=(10, 12, 16, 255))                              # plinth band (lowest 20 px)
    fl = flag(fk, 96, 64).convert("RGBA"); fx = (W - 98) // 2
    d.rectangle([fx - 1, 27, fx + 98, 94], fill=(245, 247, 250, 255)); im.paste(fl, (fx + 1, 29))
    lines = welcome if variant == "welcome" else border
    y = 120
    for i, t in enumerate(lines):
        f = fit(d, t, 24 if i == 0 else 18, W - 14); centred(d, y, t, f, (255, 255, 255, 255)); y += f.size + 8
    d.line([20, y + 6, W - 20, y + 6], fill=(245, 247, 250, 255), width=2)
    if variant == "border":                                                              # passport pictogram: the BorderLink eligibility cue
        px, py = W // 2 - 20, y + 24
        d.rounded_rectangle([px, py, px + 40, py + 54], 4, outline=(245, 247, 250, 255), width=3)
        d.ellipse([px + 11, py + 12, px + 29, py + 30], outline=(245, 247, 250, 255), width=3)
        d.line([px + 8, py + 42, px + 32, py + 42], fill=(245, 247, 250, 255), width=3)
    else:
        f = fit(d, foot, 13, W - 14, FONT_R); centred(d, y + 22, foot, f, (205, 214, 226, 255))
    return im


def obj():
    """Master model: a box 1 x 3 blocks, 0.125 deep, centred on the block in x/z, standing on y=0. Front (z+) and back (z-) carry the
    texture; the four narrow sides use a texel column of the plinth/keyline so they never stretch artwork. Units are blocks."""
    x0, x1, y1, z = -0.5, 0.5, 3.0, 0.0625
    v = [(x0, 0, z), (x1, 0, z), (x1, y1, z), (x0, y1, z), (x0, 0, -z), (x1, 0, -z), (x1, y1, -z), (x0, y1, -z)]
    vt = [(0, 0), (1, 0), (1, 1), (0, 1), (0.001, 0.001), (0.01, 0.001), (0.01, 0.01), (0.001, 0.01)]
    out = ["# BorderLink national totem master (generated by scripts/totems/build_pack.py)", "o totem"]
    out += ["v %g %g %g" % p for p in v] + ["vt %g %g" % p for p in vt]
    out += ["vn 0 0 1", "vn 0 0 -1", "vn 1 0 0", "vn -1 0 0", "vn 0 1 0", "vn 0 -1 0"]
    out += ["f 1/1/1 2/2/1 3/3/1 4/4/1",            # front
            "f 6/1/2 5/2/2 8/3/2 7/4/2",            # back
            "f 2/5/3 6/6/3 7/7/3 3/8/3", "f 5/5/4 1/6/4 4/7/4 8/8/4",
            "f 4/5/5 3/6/5 7/7/5 8/8/5", "f 1/5/6 5/6/6 6/7/6 2/8/6"]
    return "\n".join(out) + "\n"


def main(out):
    ns = os.path.join(out, "assets", "borderlink_totems")
    os.makedirs(os.path.join(ns, "textures", "totem"), exist_ok=True); os.makedirs(os.path.join(ns, "models"), exist_ok=True)
    os.makedirs(os.path.join(out, "assets", "mtr", "lang"), exist_ok=True)
    open(os.path.join(ns, "models", "totem.obj"), "w").write(obj())
    objects, lang = [], {}
    for code in C:
        for variant in ("welcome", "border"):
            totem(code, variant).save(os.path.join(ns, "textures", "totem", f"{code}_{variant}.png"))
            oid = f"borderlink_totem_{code}_{variant}"
            objects.append({"id": oid, "name": f"object.borderlink_totems.{code}_{variant}", "color": C[code][1],
                            "modelResource": "borderlink_totems:models/totem.obj",
                            "textureResource": f"borderlink_totems:textures/totem/{code}_{variant}.png"})
            lang[f"object.borderlink_totems.{code}_{variant}"] = f"{C[code][0].replace('_', ' ').title()} {variant} totem"
    json.dump({"objects": objects}, open(os.path.join(out, "assets", "mtr", "mtr_custom_resources.json"), "w"), indent=2)
    json.dump(lang, open(os.path.join(out, "assets", "mtr", "lang", "en_us.json"), "w"), indent=2, ensure_ascii=False)
    json.dump({"pack": {"pack_format": 15, "description": "BorderLink national totems (optional, MTR decorations)"}}, open(os.path.join(out, "pack.mcmeta"), "w"), indent=2)
    print("wrote", len(objects), "totems to", out)


if __name__ == "__main__":
    main(sys.argv[1])
