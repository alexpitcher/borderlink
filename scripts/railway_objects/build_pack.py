#!/usr/bin/env python3
"""Generate the optional BorderLink railway pack: MTR 4.0.5 Decoration Objects for gaps the modpack does not fill.

    python3 scripts/railway_objects/build_pack.py            # write resourcepacks/borderlink-railway
    python3 scripts/railway_objects/build_pack.py --check    # regenerate in a temporary folder and compare
    python3 scripts/railway_objects/build_pack.py --preview  # build/preview/railway-*.png (needs NumPy)

Overhead line equipment (mast with cantilever, contact and messenger wire spans) and hanging platform sector markers A-F.
Everything is drawn here: boxes in block units on a per-object texture, Pillow and the repository's Barlow font.
Units are blocks. Each object stands on the bottom of its Decoration Object block; +x points to the track.
"""
import argparse
import json
import math
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacks" / "borderlink-railway"
NS = "borderlink_railway"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
TEX = 128
NAVY, WHITE = (23, 58, 99, 255), (245, 247, 250, 255)
# 32 px colour cells in the bottom row of every texture
CELLS = {"steel": (0, 96), "concrete": (32, 96), "insulator": (64, 96), "wire": (96, 96), "navy": (0, 64), "white": (32, 64),
         "cream": (64, 64), "green": (96, 64), "roof": (64, 32), "perforated": (96, 32)}
CELL_COLOURS = {"steel": (128, 134, 140, 255), "concrete": (168, 166, 160, 255), "insulator": (124, 74, 46, 255),
                "wire": (58, 48, 40, 255), "navy": NAVY, "white": WHITE, "cream": (232, 224, 196, 255), "green": (34, 82, 58, 255),
                "roof": (70, 74, 80, 255), "perforated": (150, 156, 162, 255)}

CONTACT_Y, MESSENGER_Y, TRACK_X = 5.0, 6.1, 3.0  # contact wire 5 blocks above the rail; mast 3 blocks from the track centre


def cell(name):
    x, y = CELLS[name]
    return (x + 8, y + 8, x + 24, y + 24)  # sample the middle of the cell so filtering never bleeds


def box(x0, y0, z0, x1, y1, z1, mat, front=None, rot=None):
    """An axis-aligned box. `front` gives a texture rect for the +z and -z faces (read correctly from both sides).
    `rot` = (angle_deg, cx, cy) turns the box about the z axis in the x-y plane."""
    return {"b": (x0, y0, z0, x1, y1, z1), "mat": mat, "front": front, "rot": rot}


def faces(b):
    """Quads as (BL, BR, TR, TL) seen from outside, with their texture rect (u0, v0, u1, v1) in pixels, top-left origin."""
    x0, y0, z0, x1, y1, z1 = b["b"]
    q = {
        "south": [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
        "north": [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)],
        "east": [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)],
        "west": [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
        "up": [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)],
        "down": [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)],
    }
    out = []
    for name, quad in q.items():
        rect = b["front"] if b["front"] and name in ("south", "north") else cell(b["mat"])
        if b["rot"]:
            a, cx, cy = math.radians(b["rot"][0]), b["rot"][1], b["rot"][2]
            quad = [(cx + (x - cx) * math.cos(a) - (y - cy) * math.sin(a), cy + (x - cx) * math.sin(a) + (y - cy) * math.cos(a), z)
                    for x, y, z in quad]
        out.append((name, quad, rect))
    return out


def tube(xa, ya, xb, yb, r, mat):
    """A square tube of half-width r between two points in the x-y plane (z = 0)."""
    length = math.hypot(xb - xa, yb - ya)
    angle = math.degrees(math.atan2(yb - ya, xb - xa))
    return box(xa, ya - r, -r, xa + length, ya + r, r, mat, rot=(angle, xa, ya))


# ------------------------------------------------------------------------------------------------ objects

def mast():
    """Steel mast on a concrete base with a cantilever reaching the track centre at TRACK_X."""
    parts = [
        box(-0.35, 0.0, -0.35, 0.35, 0.3, 0.35, "concrete"),
        box(-0.15, 0.3, -0.12, 0.15, 7.0, 0.12, "steel"),                         # H-section mast, simplified
        box(-0.2, 6.95, -0.15, 0.2, 7.05, 0.15, "steel"),                         # cap
        box(0.15, MESSENGER_Y - 0.05, -0.12, 0.45, MESSENGER_Y + 0.05, 0.12, "insulator"),
        box(0.45, MESSENGER_Y - 0.04, -0.04, TRACK_X + 0.2, MESSENGER_Y + 0.04, 0.04, "steel"),   # top tube
        box(0.15, 4.85, -0.12, 0.45, 4.95, 0.12, "insulator"),
        tube(0.45, 4.9, TRACK_X - 0.6, MESSENGER_Y, 0.035, "steel"),             # stay
        box(TRACK_X - 0.65, CONTACT_Y + 0.05, -0.03, TRACK_X - 0.59, MESSENGER_Y, 0.03, "steel"),  # dropper to registration
        box(TRACK_X - 0.65, CONTACT_Y + 0.02, -0.03, TRACK_X + 0.05, CONTACT_Y + 0.08, 0.03, "steel"),  # registration arm
        box(TRACK_X - 0.04, MESSENGER_Y - 0.12, -0.06, TRACK_X + 0.04, MESSENGER_Y - 0.04, 0.06, "steel"),  # messenger clamp
    ]
    return parts


def span(length):
    """Contact and messenger wires along z for `length` blocks, centred on the block, with droppers every 2 blocks."""
    h = length / 2
    parts = [
        box(-0.025, CONTACT_Y - 0.025, -h, 0.025, CONTACT_Y + 0.025, h, "wire"),
        box(-0.025, MESSENGER_Y - 0.13, -h, 0.025, MESSENGER_Y - 0.08, h, "wire"),
    ]
    z = -h + 1.0
    while z < h:
        parts.append(box(-0.012, CONTACT_Y + 0.025, z - 0.012, 0.012, MESSENGER_Y - 0.13, z + 0.012, "wire"))
        z += 2.0
    return parts


def sector(letter):
    """A double-sided platform sector sign hanging from the ceiling of its block."""
    panel = (0, 0, 64, 64)
    return [
        box(-0.35, 0.2, -0.03, 0.35, 0.9, 0.03, "navy", front=panel),
        box(-0.25, 0.9, -0.012, -0.22, 1.0, 0.012, "steel"),
        box(0.22, 0.9, -0.012, 0.25, 1.0, 0.012, "steel"),
    ]


ROOF_PITCH, ROOF_BACK, ROOF_TOP = 6.0, -1.9, 3.36   # roof falls by ROOF_PITCH degrees from the back gutter (x, top) towards the edge
VALANCE_X = 2.24                                      # the valance's back face; the boards stand 0.03 in front of it


def roof_top(x):
    """Height of the roof deck's upper surface above the platform at `x`."""
    return ROOF_TOP - (x - ROOF_BACK) * math.tan(math.radians(ROOF_PITCH))


def canopy(length=4):
    """A British platform canopy section along z: cast columns at the back, a roof sloping down to the platform edge (+x), and the
    fretted valance of pointed boards hanging from the roof's edge. Sections join end to end every `length` blocks."""
    h = length / 2
    top = roof_top(VALANCE_X + 0.03)                  # the valance's top meets the roof's upper surface
    roof_len = (VALANCE_X + 0.03 - ROOF_BACK) / math.cos(math.radians(ROOF_PITCH))
    parts = [
        box(-1.6, 0.0, -0.12, -1.36, 3.2, 0.12, "green"),                      # column
        box(-1.7, 0.0, -0.2, -1.26, 0.15, 0.2, "green"),                        # base
        box(-1.75, 3.15, -0.18, -1.21, 3.3, 0.18, "green"),                     # capital
        tube(-1.48, 2.6, -0.6, 3.25, 0.05, "green"),                            # bracket towards the edge
        box(ROOF_BACK, ROOF_TOP - 0.06, -h, ROOF_BACK + roof_len, ROOF_TOP, h, "roof", rot=(-ROOF_PITCH, ROOF_BACK, ROOF_TOP)),  # roof deck
        box(ROOF_BACK, ROOF_TOP - 0.06, -h, ROOF_BACK + 0.15, ROOF_TOP + 0.39, h, "green"),           # back gutter beam
        box(VALANCE_X - 0.06, top - 0.3, -h, VALANCE_X, top, h, "cream"),       # valance rail behind the boards
    ]
    n = int(length * 4)
    w = length / n
    for i in range(n):
        z0 = -h + i * w
        parts.append(box(VALANCE_X, top - 0.54, z0 + 0.01, VALANCE_X + 0.03, top, z0 + w - 0.01, "cream"))                # board
        parts.append(box(VALANCE_X, top - 0.66, z0 + w * 0.3, VALANCE_X + 0.03, top - 0.54, z0 + w * 0.7, "cream"))    # pointed tip
    return parts


def bench():
    """A two-seat British platform bench: perforated steel seat and back on a steel frame with armrests, along z."""
    seat, back = (0, 0, 64, 16), (0, 16, 64, 32)
    parts = [box(-0.22, 0.42, -0.9, 0.22, 0.47, 0.9, "perforated"),
             box(0.16, 0.5, -0.9, 0.2, 0.95, 0.9, "perforated", front=None, rot=(-8, 0.18, 0.5))]
    for z in (-0.88, 0.0, 0.88):
        parts += [box(-0.2, 0.0, z - 0.03, -0.16, 0.42, z + 0.03, "steel"), box(0.12, 0.0, z - 0.03, 0.16, 0.5, z + 0.03, "steel")]
        if z != 0.0:
            parts.append(box(-0.22, 0.62, z - 0.03, 0.2, 0.66, z + 0.03, "steel"))   # armrest
            parts.append(box(-0.2, 0.47, z - 0.03, -0.16, 0.62, z + 0.03, "steel"))
    return parts


def help_point():
    """A station help point: a slim column with 'Help point', an information button and an emergency button, facing -z."""
    return [box(-0.2, 0.0, -0.12, 0.2, 1.55, 0.12, "navy", front=(0, 0, 32, 64)),
            box(-0.24, 0.0, -0.16, 0.24, 0.06, 0.16, "steel"),
            box(-0.22, 1.55, -0.14, 0.22, 1.6, 0.14, "steel")]


def help_point_art(im, d):
    """The help point's face, in the top-left 32 x 64 px (the colour cells below stay intact)."""
    small = ImageFont.truetype(str(FONT), 5, layout_engine=ImageFont.Layout.BASIC)
    font = ImageFont.truetype(str(FONT), 8, layout_engine=ImageFont.Layout.BASIC)
    d.rectangle((0, 0, 31, 63), NAVY)
    d.rectangle((2, 3, 29, 17), WHITE)
    d.text((16, 7), "Help", font=font, fill=NAVY, anchor="mm")
    d.text((16, 14), "point", font=font, fill=NAVY, anchor="mm")
    d.ellipse((10, 21, 21, 32), (0, 150, 70, 255)); d.text((16, 27), "i", font=font, fill=WHITE, anchor="mm")
    d.text((16, 35), "Information", font=small, fill=WHITE, anchor="mm")
    d.ellipse((10, 39, 21, 50), (215, 30, 35, 255)); d.text((16, 45), "!", font=font, fill=WHITE, anchor="mm")
    d.text((16, 53), "Emergency", font=small, fill=WHITE, anchor="mm")
    d.rectangle((11, 56, 20, 61), (20, 20, 24, 255))


def perforated_art(im, d):
    x0, y0 = CELLS["perforated"]
    for y in range(y0 + 2, y0 + 31, 3):
        for x in range(x0 + 2, x0 + 31, 3):
            d.point((x, y), (90, 96, 102, 255))


def texture(art=None):
    im = Image.new("RGBA", (TEX, TEX), (0, 0, 0, 255))
    d = ImageDraw.Draw(im)
    for name, (x, y) in CELLS.items():
        d.rectangle((x, y, x + 31, y + 31), CELL_COLOURS[name])
    if art:
        art(im, d)
    return im


def sector_art(letter):
    def draw(im, d):
        d.rectangle((0, 0, 63, 63), NAVY)
        d.rectangle((2, 2, 61, 61), outline=WHITE, width=2)
        font = ImageFont.truetype(str(FONT), 52, layout_engine=ImageFont.Layout.BASIC)
        d.text((32, 34), letter, font=font, fill=WHITE, anchor="mm")
    return draw


OBJECTS = {
    "ohle_mast": ("Overhead line mast with cantilever", mast(), texture(), "80868C"),
    "ohle_span_8": ("Overhead contact wire, 8 blocks", span(8), texture(), "3A3028"),
    "ohle_span_16": ("Overhead contact wire, 16 blocks", span(16), texture(), "3A3028"),
    **{f"sector_{c.lower()}": (f"Platform sector {c}", sector(c), texture(sector_art(c)), "173A63") for c in "ABCDEF"},
    "platform_canopy": ("British platform canopy with valance, 4 blocks", canopy(4), texture(), "E8E0C4"),
    "platform_bench": ("British platform bench, 2 seats", bench(), texture(perforated_art), "969CA2"),
    "help_point": ("Station help point", help_point(), texture(help_point_art), "173A63"),
}


# ------------------------------------------------------------------------------------------------ writing

def obj_text(parts):
    lines = ["# generated by scripts/railway_objects/build_pack.py", "g object",
             # MTR 4.0.5 drops faces without a material group; only "default.png" maps to the object's textureResource
             "usemtl default.png"]
    vi = vt = 0
    for p in parts:
        for _, quad, (u0, v0, u1, v1) in faces(p):
            for x, y, z in quad:
                lines.append("v %g %g %g" % (round(x, 5), round(y, 5), round(z, 5)))
            # OBJ v runs upwards; the manifest asks MTR to flip it (flipTextureV), as for the totems
            for u, v in ((u0, v1), (u1, v1), (u1, v0), (u0, v0)):
                lines.append("vt %g %g" % (round(u / TEX, 6), round(1 - v / TEX, 6)))
            lines.append("f %d/%d %d/%d %d/%d %d/%d" % (vi + 1, vt + 1, vi + 2, vt + 2, vi + 3, vt + 3, vi + 4, vt + 4))
            vi += 4
            vt += 4
    return "\n".join(lines) + "\n"


def generate(out):
    ns = out / "assets" / NS
    (ns / "models").mkdir(parents=True, exist_ok=True)
    (ns / "textures").mkdir(parents=True, exist_ok=True)
    (out / "assets/mtr/lang").mkdir(parents=True, exist_ok=True)
    objects, lang = [], {}
    for oid, (name, parts, tex, colour) in OBJECTS.items():
        (ns / "models" / f"{oid}.obj").write_bytes(obj_text(parts).encode())
        tex.save(ns / "textures" / f"{oid}.png")
        key = f"object.{NS}.{oid}"
        objects.append({"id": f"borderlink_{oid}", "name": key, "color": colour,
                        "modelResource": f"{NS}:models/{oid}.obj", "textureResource": f"{NS}:textures/{oid}.png",
                        "flipTextureV": True})
        lang[key] = name
    meta = {"pack": {"pack_format": 15, "description": "BorderLink railway equipment (optional, MTR decorations)"}}
    for path, data in ((out / "assets/mtr/mtr_custom_resources.json", {"objects": objects}),
                       (out / "assets/mtr/lang/en_us.json", lang), (out / "pack.mcmeta", meta)):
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
                    if a.size != b.size or a.convert("RGBA").tobytes() != b.convert("RGBA").tobytes():
                        changed.add(path)
            elif (exp / path).read_bytes() != (out / path).read_bytes():
                changed.add(path)
        if changed:
            raise SystemExit("railway pack differs from source: " + ", ".join(map(str, sorted(changed))))
    print(f"Verified {len(OBJECTS)} objects in {out}")


def preview():
    import numpy as np
    sys.path.insert(0, str(ROOT / "scripts/preview"))
    import preview as pv

    def quads(parts, tex, at=(0, 0, 0)):
        model = {"textures": {"0": "x"}, "_tex": tex}
        for p in parts:
            for name, (bl, br, tr, tl), (u0, v0, u1, v1) in faces(p):
                bl, br, tr, tl = (np.array(c, float) * 16 + np.array(at, float) * 16 for c in (bl, br, tr, tl))
                yield {"o": tl, "u": tr - tl, "v": bl - tl, "model": model, "tex": "#0",
                       "uv": [u0 * 16 / TEX, v0 * 16 / TEX, u1 * 16 / TEX, v1 * 16 / TEX], "rot": 0, "alpha": None, "color": None,
                       "glow": False, "shade": {"up": 1.0, "down": 0.5, "east": 0.6, "west": 0.6}.get(name, 0.8)}

    def person(x, z):
        # a two-block player stand-in for scale
        return box(x - 0.3, 0, z - 0.15, x + 0.3, 1.8, z + 0.15, "white")

    out = ROOT / "build" / "preview"
    out.mkdir(parents=True, exist_ok=True)
    bg = (217, 224, 231)
    # an electrified track: masts on alternate sides would be usual; here one side, three masts 16 blocks apart
    scene = []
    t = texture()
    for z in (-16, 0, 16):
        scene += list(quads(OBJECTS["ohle_mast"][1], t, (-TRACK_X, 0, z)))
    for z in (-8, 8):
        scene += list(quads(OBJECTS["ohle_span_16"][1], t, (0, 0, z)))
    scene += list(quads([box(-0.8, -0.1, -24, 0.8, 0, 24, "concrete")], t))   # track bed
    scene += list(quads([person(1.8, 2)], t))
    views = [((1, 0.35, 0.9), "oblique"), ((0, 0, 1), "along the track"), ((1, 0, 0), "side")]
    sheet = Image.new("RGB", (540 * len(views), 560), bg)
    for i, (direction, _) in enumerate(views):
        im = pv.render(scene, pv.camera(direction), 540, False, np.array([0, 3.5 * 16, 0]), (5.5 if direction == (0, 0, 1) else 14) * 16, bg=bg)
        sheet.paste(im, (540 * i, 10))
    sheet.save(out / "railway-ohle.png")

    signs = Image.new("RGB", (6 * 200, 360), bg)
    for i, c in enumerate("ABCDEF"):
        parts = OBJECTS[f"sector_{c.lower()}"]
        scene = list(quads(parts[1], parts[2])) + list(quads([box(-0.6, 1.0, -0.6, 0.6, 1.1, 0.6, "concrete")], parts[2]))
        im = pv.render(scene, pv.camera((0.35, 0.1, 1) if i % 2 else (-0.35, 0.1, -1)), 360, False, np.array([0, 0.6 * 16, 0]), 0.9 * 16, bg=bg)
        signs.paste(im.crop((80, 0, 280, 360)), (200 * i, 0))
    signs.save(out / "railway-sectors.png")

    # a British platform: three canopy sections, benches and a help point, with a person for scale; +x is the platform edge
    plat = []
    for z in (-4, 0, 4):
        plat += list(quads(OBJECTS["platform_canopy"][1], texture(), (0, 0, z)))
    plat += list(quads(OBJECTS["platform_bench"][1], texture(perforated_art), (-0.6, 0, -2)))
    plat += list(quads(OBJECTS["platform_bench"][1], texture(perforated_art), (-0.6, 0, 2)))
    plat += list(quads(OBJECTS["help_point"][1], texture(help_point_art), (-0.9, 0, -0.75)))
    plat += list(quads([box(-2.5, -0.1, -6.5, 2.5, 0, 6.5, "concrete"), box(2.3, -0.08, -6.5, 2.5, 0.0, 6.5, "white"), person(0.8, 0.6)], texture()))
    sheet = Image.new("RGB", (560 * 3, 560), bg)
    for i, direction in enumerate(((1, 0.45, 0.8), (1, 0.05, 0), (-0.5, 0.25, -1))):
        im = pv.render(plat, pv.camera(direction), 560, False, np.array([0, 1.7 * 16, 0]), 7.5 * 16, bg=bg)
        sheet.paste(im, (560 * i, 0))
    sheet.save(out / "railway-platform.png")
    close = Image.new("RGB", (2 * 420, 420), bg)
    for i, (oid, tex) in enumerate((("platform_bench", texture(perforated_art)), ("help_point", texture(help_point_art)))):
        sc = list(quads(OBJECTS[oid][1], tex))
        close.paste(pv.render(sc, pv.camera((0.6, 0.3, -1)), 420, False, np.array([0, 0.75 * 16, 0]), 1.3 * 16, bg=bg), (420 * i, 0))
    close.save(out / "railway-platform-close.png")
    print(out / "railway-ohle.png", out / "railway-sectors.png", out / "railway-platform.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--preview", action="store_true")
    args = ap.parse_args()
    if args.preview:
        preview()
    elif args.check:
        check(PACK)
    else:
        generate(PACK)
        print(f"wrote {len(OBJECTS)} objects to {PACK}")
