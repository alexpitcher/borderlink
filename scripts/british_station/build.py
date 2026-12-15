#!/usr/bin/env python3
"""Generate BorderLink's British fare-line blocks (#152): London Underground-style and National Rail-style ticket gates, smartcard
validators and ticket machines. Models, blockstates, item models and textures are drawn here (boxes in 1/16 block units, Pillow,
the repository's Barlow font). No operator logo, roundel, Oyster or GBR mark is reproduced; the look is the generic British one.

    python3 scripts/british_station/build.py            # write into src/main/resources/assets/borderlink
    python3 scripts/british_station/build.py --check    # regenerate in memory and compare
    python3 scripts/british_station/build.py --preview  # also render each block with scripts/preview into build/british-preview

Gates face north: the passenger walks from the south (z = 16) to the north (z = 0). The cabinet stands on the west edge, the paddles
close the aisle across the middle of the block. Function (MTR fares) is in compat/mtr/BritishFareBlocks.java.
"""
import argparse, io, json, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/borderlink"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
T = "borderlink:block/british/"

GATES = {   # id: (style, kind)
    "lu_gate_entry": ("lu", "entry"), "lu_gate_exit": ("lu", "exit"), "lu_gate_bidirectional": ("lu", "both"),
    "lu_gate_wide": ("lu", "wide"), "nr_gate_entry": ("nr", "entry"), "nr_gate_exit": ("nr", "exit"), "nr_gate_wide": ("nr", "wide"),
}
VALIDATORS = ("lu_card_validator", "nr_card_validator")
MACHINES = ("lu_ticket_machine", "nr_ticket_machine")


def box(frm, to, tex, faces="nesw ud", rot=None, uv=None):
    x1, y1, z1 = frm
    x2, y2, z2 = to
    auto = {"north": [16 - x2, 16 - y2, 16 - x1, 16 - y1], "south": [x1, 16 - y2, x2, 16 - y1], "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1],
            "west": [z1, 16 - y2, z2, 16 - y1], "up": [x1, z1, x2, z2], "down": [x1, 16 - z2, x2, 16 - z1]}
    names = {"n": "north", "e": "east", "s": "south", "w": "west", "u": "up", "d": "down"}
    out = {"from": list(frm), "to": list(to), "faces": {}}
    for k in faces:
        if k in names:
            f = names[k]
            t = tex.get(f, tex.get("*")) if isinstance(tex, dict) else tex
            out["faces"][f] = {"uv": (uv or {}).get(f) or [max(0, min(16, v)) for v in auto[f]], "texture": t}
    if rot:
        out["rotation"] = rot
    return out


# ------------------------------------------------------------------------------------------------ gates

def gate(style, kind, open_):
    wide = kind == "wide"
    tex = {"particle": T + f"{style}_cabinet", "cab": T + f"{style}_cabinet", "top": T + f"{style}_cabinet_top",
           "end_in": T + ("end_both" if kind in ("both", "wide") else "end_exit" if kind == "exit" else "end_entry"),
           "end_out": T + ("end_both" if kind in ("both", "wide") else "end_no_entry"),
           "reader": T + f"{style}_reader", "paddle": T + (f"{style}_paddle_glass" if (wide or style == "nr") else "lu_paddle"),
           "side": T + (f"{style}_cabinet_side_wide" if wide else f"{style}_cabinet_side")}
    cab = 2.5 if wide else 3
    h = 12 if (wide or style == "nr") else 10
    els = [
        box([0, 0, 1], [cab, 14, 15], {"*": "#cab", "north": "#end_out", "south": "#end_in", "east": "#side", "up": "#top"}),
        box([0.25, 14, 10.5], [cab - 0.25, 14.6, 14.5], {"*": "#cab", "up": "#reader"}, rot={"angle": 22.5, "axis": "x", "origin": [1.5, 14, 12.5]}),
        box([0, 0, 0.5], [cab + 0.5, 0.75, 15.5], "#cab"),
        box([15, 0, 6], [16, 14, 10], {"*": "#cab", "up": "#top"}),   # far-side housing the second paddle folds into
    ]
    if kind in ("both", "wide"):
        els.append(box([0.25, 14, 1.5], [cab - 0.25, 14.6, 5.5], {"*": "#cab", "up": "#reader"}, rot={"angle": -22.5, "axis": "x", "origin": [1.5, 14, 3.5]}))
    reach = 15 - cab
    if not open_:
        els.append(box([cab, 2, 7.5], [cab + reach / 2 - 0.1, 2 + h, 8.5], "#paddle"))
        els.append(box([15 - reach / 2 + 0.1, 2, 7.5], [15, 2 + h, 8.5], "#paddle"))
    else:   # folded back along the aisle walls
        els.append(box([cab, 2, 8.5], [cab + 1, 2 + h, 8.5 + reach / 2], "#paddle"))
        els.append(box([14, 2, 8.5], [15, 2 + h, 8.5 + reach / 2], "#paddle"))
    m = {"textures": tex, "elements": els, "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]}}}
    if wide or style == "nr":
        m["render_type"] = "minecraft:translucent"
    return m


# ------------------------------------------------------------------------------------------------ validator and ticket machines

def validator(style):
    return {"textures": {"particle": T + f"{style}_cabinet", "post": T + f"{style}_cabinet", "head": T + f"{style}_validator_head",
                         "face": T + f"{style}_validator_face"},
            "elements": [box([6.5, 0, 6.5], [9.5, 12, 9.5], "#post"), box([5.5, 0, 5.5], [10.5, 0.75, 10.5], "#post"),
                         box([4.5, 12, 5.5], [11.5, 19, 10.5], {"*": "#head", "south": "#face"}, uv={"south": [0, 0, 16, 16]}),
                         box([5, 19, 6], [11, 19.5, 10], "#head", uv={"*": [0, 0, 16, 16]})]}


def machine(style):
    return {"textures": {"particle": T + f"{style}_machine_body", "body": T + f"{style}_machine_body", "front": T + f"{style}_machine_front",
                         "top": T + f"{style}_machine_top"},
            "elements": [box([1, 0, 4], [15, 26, 15], {"*": "#body", "south": "#front", "up": "#top"},
                             uv={"south": [0, 0, 16, 16], "east": [0, 0, 16, 16], "west": [0, 0, 16, 16]}),
                         box([1, 26, 3], [15, 28, 15], {"*": "#body", "up": "#top"}, uv={k: [0, 0, 16, 2] for k in ("north", "south", "east", "west")})]}


# ------------------------------------------------------------------------------------------------ textures

COL = {"lu": {"cab": (150, 156, 162), "cab_dark": (112, 118, 124), "top": (58, 62, 66), "accent": (220, 36, 31)},
       "nr": {"cab": (62, 68, 76), "cab_dark": (44, 48, 54), "top": (132, 138, 146), "accent": (0, 94, 184)}}


def font(px):
    return ImageFont.truetype(str(FONT), px, layout_engine=ImageFont.Layout.BASIC)   # raqm (Linux wheels) lays text out differently


def solid(c, noise=6, size=16):
    im = Image.new("RGBA", (size, size), tuple(c) + (255,))
    d = ImageDraw.Draw(im)
    for y in range(0, size, 4):
        d.line([(0, y), (size - 1, y)], fill=tuple(min(255, v + noise) for v in c) + (255,))
    return im


def cabinet(style):
    c = COL[style]
    im = solid(c["cab"])
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 1], fill=c["cab_dark"] + (255,))
    d.rectangle([0, 14, 15, 15], fill=c["cab_dark"] + (255,))
    return im


def cabinet_side(style, wide=False):
    k = 8
    c = COL[style]
    im = cabinet(style).resize((16 * k, 16 * k), Image.NEAREST)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 6 * k, 16 * k, 7 * k], fill=c["accent"] + (255,))   # a coloured band along the aisle side
    if wide:   # accessible gate: white wheelchair pictogram on blue
        d.rounded_rectangle([5 * k, 8.5 * k, 11 * k, 14.5 * k], radius=k, fill=(0, 94, 184, 255))
        w = (255, 255, 255, 255)
        d.ellipse([7.3 * k, 9.1 * k, 8.3 * k, 10.1 * k], fill=w)
        d.line([(7.8 * k, 10.3 * k), (7.8 * k, 12 * k), (9.4 * k, 12 * k), (9.9 * k, 13.6 * k)], fill=w, width=int(0.6 * k))
        d.arc([6.3 * k, 11 * k, 9.3 * k, 14 * k], 60, 330, fill=w, width=int(0.5 * k))
    return im.resize((16, 16), Image.LANCZOS)


def end(kind):
    """The cabinet end the passenger faces: a green arrow (this way) or a red 'no entry' disc, with IN / OUT."""
    k = 8
    im = Image.new("RGBA", (16 * k, 16 * k), (30, 32, 36, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([2 * k, 2 * k, 14 * k, 9 * k], fill=(10, 10, 12, 255))
    if kind != "no_entry":
        d.polygon([(8 * k, 3 * k), (12.5 * k, 6 * k), (9.5 * k, 6 * k), (9.5 * k, 8.3 * k), (6.5 * k, 8.3 * k), (6.5 * k, 6 * k), (3.5 * k, 6 * k)],
                  fill=(40, 220, 90, 255))
    else:
        d.ellipse([4.5 * k, 2.6 * k, 11.5 * k, 8.6 * k], fill=(235, 40, 40, 255))
        d.rectangle([5.8 * k, 5.1 * k, 10.2 * k, 6.1 * k], fill=(255, 255, 255, 255))
    label = {"entry": "IN", "exit": "OUT", "both": "IN  OUT", "no_entry": ""}[kind]
    if label:
        d.text((8 * k, 12 * k), label, font=font(int(2.6 * k)), fill=(230, 230, 230, 255), anchor="mm")
    return im.resize((16, 16), Image.LANCZOS)


def reader(style):
    """The card reader pad: a yellow (LU) or blue (NR) disc with the generic contactless waves."""
    k = 8
    c = (255, 204, 0) if style == "lu" else (0, 120, 200)
    im = Image.new("RGBA", (16 * k, 16 * k), (40, 42, 46, 255))
    d = ImageDraw.Draw(im)
    d.ellipse([1.5 * k, 1.5 * k, 14.5 * k, 14.5 * k], fill=c + (255,))
    ink = (30, 30, 30, 255) if style == "lu" else (255, 255, 255, 255)
    for r in (2.0, 3.4, 4.8):
        d.arc([(6 - r) * k, (8 - r) * k, (6 + r) * k, (8 + r) * k], -50, 50, fill=ink, width=int(0.7 * k))
    return im.resize((16, 16), Image.LANCZOS)


def paddle_lu():
    im = Image.new("RGBA", (16, 16), (205, 32, 38, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 1], fill=(240, 240, 240, 255))
    d.rectangle([0, 0, 0, 15], fill=(160, 20, 24, 255)); d.rectangle([15, 0, 15, 15], fill=(160, 20, 24, 255))
    return im


def paddle_glass(style):
    im = Image.new("RGBA", (16, 16), (170, 205, 225, 110))
    d = ImageDraw.Draw(im)
    frame = (90, 96, 104, 255)
    for r in ([0, 0, 15, 0], [0, 15, 15, 15], [0, 0, 0, 15], [15, 0, 15, 15]):
        d.rectangle(r, fill=frame)
    d.line([(2, 3), (6, 1)], fill=(255, 255, 255, 140))
    if style == "lu":
        d.rectangle([0, 7, 15, 8], fill=(205, 32, 38, 255))
    return im


def validator_face(style):
    k = 8
    im = reader(style).resize((16 * k, 16 * k), Image.NEAREST)
    d = ImageDraw.Draw(im)
    d.rectangle([3 * k, 0.5 * k, 13 * k, 2.2 * k], fill=(20, 20, 20, 255))
    d.ellipse([4 * k, 0.9 * k, 5 * k, 1.9 * k], fill=(40, 220, 90, 255))
    return im.resize((16, 16), Image.LANCZOS)


def machine_front(style):
    """The machine front: header, touch screen, card reader, coin and note slots, ticket tray."""
    k = 16
    W = 16 * k
    lu = style == "lu"
    im = Image.new("RGBA", (W, W), ((40, 62, 120) if lu else COL["nr"]["cab"]) + (255,))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, W, 2.4 * k], fill=((220, 36, 31) if lu else (0, 94, 184)) + (255,))
    d.text((W / 2, 1.2 * k), "Tickets" if lu else "Tickets and travel", font=font(int(1.4 * k)), fill=(255, 255, 255, 255), anchor="mm")
    d.rounded_rectangle([2 * k, 3.4 * k, 14 * k, 9.4 * k], radius=k // 2, fill=(14, 16, 20, 255))
    d.rectangle([2.6 * k, 4 * k, 13.4 * k, 8.8 * k], fill=(40, 110, 170, 255))
    for i, t in enumerate(("Single", "Return", "Top up")):
        d.rounded_rectangle([3.2 * k, (4.5 + i * 1.4) * k, 9.6 * k, (5.6 + i * 1.4) * k], radius=k // 4, fill=(235, 240, 245, 255))
        d.text((6.4 * k, (5.05 + i * 1.4) * k), t, font=font(int(0.8 * k)), fill=(20, 30, 50, 255), anchor="mm")
    d.ellipse([10.3 * k, 5 * k, 12.9 * k, 7.6 * k], fill=((255, 204, 0) if lu else (0, 120, 200)) + (255,))
    d.rectangle([2.6 * k, 10.4 * k, 6 * k, 11 * k], fill=(10, 10, 10, 255))      # card slot
    d.rectangle([9 * k, 10.2 * k, 13.4 * k, 11.2 * k], fill=(10, 10, 10, 255))   # note slot
    d.ellipse([7 * k, 10.2 * k, 8 * k, 11.2 * k], fill=(10, 10, 10, 255))       # coin slot
    d.rounded_rectangle([4 * k, 12.6 * k, 12 * k, 15 * k], radius=k // 3, fill=(20, 22, 26, 255))   # ticket tray
    return im.resize((64, 64), Image.LANCZOS)


def textures():
    out = {}
    for s in ("lu", "nr"):
        out[f"{s}_cabinet"] = cabinet(s)
        out[f"{s}_cabinet_side"] = cabinet_side(s)
        out[f"{s}_cabinet_side_wide"] = cabinet_side(s, True)
        out[f"{s}_cabinet_top"] = solid(COL[s]["top"], 4)
        out[f"{s}_reader"] = reader(s)
        out[f"{s}_paddle_glass"] = paddle_glass(s)
        out[f"{s}_validator_head"] = solid((255, 204, 0) if s == "lu" else (0, 94, 184), 8)
        out[f"{s}_validator_face"] = validator_face(s)
        out[f"{s}_machine_body"] = solid((40, 62, 120) if s == "lu" else COL["nr"]["cab_dark"], 6)
        out[f"{s}_machine_top"] = solid((40, 42, 46), 4)
        out[f"{s}_machine_front"] = machine_front(s)
    out["lu_paddle"] = paddle_lu()
    for k in ("entry", "exit", "both", "no_entry"):
        out["end_" + k] = end(k)
    return out


def blockstate(name, gate_):
    v = {}
    for f in ("north", "east", "south", "west"):
        y = {"north": 0, "east": 90, "south": 180, "west": 270}[f]
        for st in (("closed", "pending", "open") if gate_ else (None,)):
            m = {"model": f"borderlink:block/british/{name}" + ("_open" if st == "open" else "")}
            if y:
                m["y"] = y
            v[f"facing={f}" + (f",gate={st}" if st else "")] = m
    return {"variants": v}


def files():
    out = {}
    j = lambda o: (json.dumps(o, indent=1) + "\n").encode()
    for name, (style, kind) in GATES.items():
        out[f"models/block/british/{name}.json"] = j(gate(style, kind, False))
        out[f"models/block/british/{name}_open.json"] = j(gate(style, kind, True))
        out[f"blockstates/{name}.json"] = j(blockstate(name, True))
    for name in VALIDATORS:
        out[f"models/block/british/{name}.json"] = j(validator(name[:2]))
        out[f"blockstates/{name}.json"] = j(blockstate(name, False))
    for name in MACHINES:
        out[f"models/block/british/{name}.json"] = j(machine(name[:2]))
        out[f"blockstates/{name}.json"] = j(blockstate(name, False))
    for name in list(GATES) + list(VALIDATORS) + list(MACHINES):
        out[f"models/item/{name}.json"] = j({"parent": f"borderlink:block/british/{name}"})
    for k, im in textures().items():
        b = io.BytesIO()
        im.save(b, "PNG", optimize=True)
        out[f"textures/block/british/{k}.png"] = b.getvalue()
    return out


def preview():
    sys.path.insert(0, str(ROOT / "scripts" / "preview"))
    import preview as pv
    dest = ROOT / "build" / "british-preview"
    dest.mkdir(parents=True, exist_ok=True)
    shots = []
    for name in list(GATES) + ["lu_gate_entry_open", "lu_gate_wide_open", "nr_gate_entry_open"] + list(VALIDATORS) + list(MACHINES):
        out = dest / f"{name}.png"
        sys.argv = ["preview.py", f"block/british/{name}", "--views", "iso_se,iso_nw,front", "--out", str(out), "--size", "300", "--frame"]
        pv.main()
        shots.append(out)
    ims = [Image.open(p) for p in shots]
    sheet = Image.new("RGB", (max(i.width for i in ims), sum(i.height for i in ims)), (34, 36, 41))
    y = 0
    for i in ims:
        sheet.paste(i, (0, y)); y += i.height
    sheet.save(dest / "sheet.png")
    print("preview sheet", dest / "sheet.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--preview", action="store_true")
    a = ap.parse_args()
    fs = files()
    if a.check:
        def same(k, v):
            have = RES / k
            if not have.exists():
                return False
            if k.endswith(".png"):   # compare pixels: PNG bytes differ between platforms' zlib builds
                with Image.open(have) as a, Image.open(io.BytesIO(v)) as b:
                    return a.size == b.size and a.convert("RGBA").tobytes() == b.convert("RGBA").tobytes()
            return have.read_bytes() == v
        bad = [k for k, v in fs.items() if not same(k, v)]
        if bad:
            sys.exit(f"stale British station assets: {bad[:5]}; rerun scripts/british_station/build.py")
        print(f"{len(fs)} British station files match")
    else:
        for k, v in fs.items():
            (RES / k).parent.mkdir(parents=True, exist_ok=True)
            (RES / k).write_bytes(v)
        print(f"wrote {len(fs)} files")
        if a.preview:
            preview()
