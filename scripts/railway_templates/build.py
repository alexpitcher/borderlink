#!/usr/bin/env python3
"""Generate reusable railway construction templates (schematics/railway/).

    python3 scripts/railway_templates/build.py            # write schematics/railway/*.nbt and *.schem
    python3 scripts/railway_templates/build.py --check    # regenerate in memory and compare byte for byte
    python3 scripts/railway_templates/build.py --preview  # build/preview/railway-templates.png (needs Pillow and NumPy)

Each template is written twice: a vanilla structure file (.nbt) for structure blocks and Create's Schematicannon, and a Sponge v2
schematic (.schem) for WorldEdit, which does not read structure files.
Physical blocks only: MTR rails, platforms-as-stops and signals are logical MTR data, placed afterwards with MTR's own tools.
Standard library only (a small NBT writer below), so CI needs nothing extra.

Conventions (track templates run along +z, 16 blocks long, origin = the north-west bottom corner):
  * y = 0 is the track bed (gravel); MTR rail nodes go at y = 1 on the marked track centre columns.
  * Station platforms are MTR platform blocks at rail level, so the platform surface is one block above the rail, with one empty
    column between the rail column and the platform edge: trains up to three blocks wide clear it.
  * Double track is at five-block centres.
"""
import argparse
import gzip
import io
import json
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "schematics" / "railway"
DATA_VERSION = 3465   # Minecraft 1.20.1
L = 16


# ------------------------------------------------------------------------------------------------ minimal NBT writer

def _s(b, text):
    raw = text.encode("utf-8")
    b.write(struct.pack(">H", len(raw)))
    b.write(raw)


def _payload(b, tag, value):
    if tag == 2:
        b.write(struct.pack(">h", value))
    elif tag == 3:
        b.write(struct.pack(">i", value))
    elif tag == 7:
        b.write(struct.pack(">i", len(value)))
        b.write(value)
    elif tag == 11:
        b.write(struct.pack(">i", len(value)))
        b.write(struct.pack(f">{len(value)}i", *value))
    elif tag == 8:
        _s(b, value)
    elif tag == 9:
        kind, items = value
        b.write(struct.pack(">bi", kind if items else 0, len(items)))
        for it in items:
            _payload(b, kind, it)
    elif tag == 10:
        for name, (t, v) in value.items():
            b.write(struct.pack(">b", t))
            _s(b, name)
            _payload(b, t, v)
        b.write(b"\x00")
    else:
        raise ValueError(tag)


def nbt_bytes(root, root_name=""):
    raw = io.BytesIO()
    raw.write(b"\x0a")
    _s(raw, root_name)
    _payload(raw, 10, root)
    out = io.BytesIO()
    with gzip.GzipFile(fileobj=out, mode="wb", mtime=0, filename="") as g:
        g.write(raw.getvalue())
    return out.getvalue()


def compound(d):
    return (10, d)


def i(v):
    return (3, v)


def s(v):
    return (8, v)


def ints(*vs):
    return (9, (3, list(vs)))


# ------------------------------------------------------------------------------------------------ templates

def _state_string(name, props):
    return name + ("[" + ",".join(f"{k}={v}" for k, v in props) + "]" if props else "")


def _varint(n):
    out = bytearray()
    while True:
        byte, n = n & 0x7F, n >> 7
        out.append(byte | (0x80 if n else 0))
        if not n:
            return bytes(out)


class Template:
    def __init__(self, name, width, height, length=L):
        self.name, self.size = name, (width, height, length)
        self.blocks = {}

    def put(self, x, y, z, block, **props):
        self.blocks[(x, y, z)] = (block, tuple(sorted(props.items())))

    def fill(self, x0, y0, z0, x1, y1, z1, block, **props):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.put(x, y, z, block, **props)

    def nbt(self):
        palette, index, blocks = [], {}, []
        for pos in sorted(self.blocks, key=lambda p: (p[1], p[2], p[0])):
            state = self.blocks[pos]
            if state not in index:
                index[state] = len(palette)
                name, props = state
                entry = {"Name": s(name)}
                if props:
                    entry["Properties"] = compound({k: s(str(v)) for k, v in props})
                palette.append(entry)
            blocks.append({"pos": ints(*pos), "state": i(index[state])})
        return nbt_bytes({
            "DataVersion": i(DATA_VERSION),
            "size": ints(*self.size),
            "palette": (9, (10, palette)),
            "blocks": (9, (10, blocks)),
            "entities": (9, (10, [])),
        })

    def schem(self):
        """Sponge schematic v2, the format WorldEdit 7 reads and writes; index = x + z * width + y * width * length."""
        w, h, length = self.size
        palette = {"minecraft:air": 0}
        data = bytearray()
        for y in range(h):
            for z in range(length):
                for x in range(w):
                    state = self.blocks.get((x, y, z))
                    key = _state_string(*state) if state else "minecraft:air"
                    data += _varint(palette.setdefault(key, len(palette)))
        return nbt_bytes({
            "Version": i(2),
            "DataVersion": i(DATA_VERSION),
            "Width": (2, w), "Height": (2, h), "Length": (2, length),
            "Offset": (11, [0, 0, 0]),
            "PaletteMax": i(len(palette)),
            "Palette": compound({k: i(v) for k, v in palette.items()}),
            "BlockData": (7, bytes(data)),
            "BlockEntities": (9, (10, [])),
        }, "Schematic")


BED, KERB, DECK, WALL, LAMP = "minecraft:gravel", "minecraft:smooth_stone", "minecraft:polished_andesite", "minecraft:stone_bricks", "minecraft:sea_lantern"
PLATFORM = "mtr:platform"


def track_bed(t, x0, x1):
    t.fill(x0, 0, 0, x1, 0, L - 1, BED)


def platform(t, x0, x1, edge_x, edge_facing):
    """A platform from x0 to x1 at rail level (y = 1); the MTR platform edge block at edge_x faces the track."""
    t.fill(x0, 0, 0, x1, 0, L - 1, KERB)
    t.fill(x0, 1, 0, x1, 1, L - 1, DECK)
    for z in range(L):
        t.put(edge_x, 1, z, PLATFORM, facing=edge_facing, door_type="none", side=1)
    for z in (3, 11):
        t.put((x0 + x1) // 2 if x1 - x0 >= 2 else x0, 1, z, LAMP)


def side_platform():
    """Single track with a 4-wide side platform on its east side. Rail centre column x = 1."""
    t = Template("platform_side", 7, 2)
    track_bed(t, 0, 2)
    platform(t, 3, 6, 3, "west")
    return t, {"rail_x": [1], "note": "side platform, 4 wide, east of the track"}


def island_platform():
    """Two tracks either side of a 5-wide island platform. Rail centre columns x = 1 and x = 9 (8 apart, round the island)."""
    t = Template("platform_island", 11, 2)
    track_bed(t, 0, 2)
    track_bed(t, 8, 10)
    platform(t, 3, 7, 3, "west")
    for z in range(L):
        t.put(7, 1, z, PLATFORM, facing="east", door_type="none", side=1)
    return t, {"rail_x": [1, 9], "note": "island platform, 5 wide, between two tracks"}


def tunnel_double():
    """Double-track tunnel at five-block centres: 10 wide inside, 6 high above rail level, lit every 8 blocks. A train up to three
    blocks wide keeps one block from each wall."""
    t = Template("tunnel_double", 12, 8)
    t.fill(0, 0, 0, 11, 0, L - 1, WALL)            # invert
    track_bed(t, 1, 10)
    t.fill(0, 1, 0, 0, 7, L - 1, WALL)             # side walls
    t.fill(11, 1, 0, 11, 7, L - 1, WALL)
    t.fill(0, 7, 0, 11, 7, L - 1, WALL)            # roof: 6 clear above rail level (y = 1..6)
    for z in (3, 11):
        t.put(6, 6, z, LAMP)
    return t, {"rail_x": [3, 8], "note": "double-track tunnel, 10 wide x 6 high clear above rail level"}


def viaduct_single():
    """Single-track viaduct, deck 7 wide 8 blocks above the ground on a pier in the middle of the segment. A train up to three blocks
    wide keeps one block from each parapet."""
    t = Template("viaduct_single", 7, 11)
    t.fill(0, 8, 0, 6, 8, L - 1, "minecraft:smooth_stone")   # deck
    t.fill(1, 9, 0, 5, 9, L - 1, BED)                          # ballast; rail nodes at y = 10
    for x in (0, 6):
        t.fill(x, 9, 0, x, 10, L - 1, "minecraft:stone_brick_wall")  # parapets
    t.fill(2, 0, 6, 4, 7, 9, "minecraft:stone_bricks")         # pier
    return t, {"rail_x": [3], "rail_y": 10, "note": "single-track viaduct, deck 8 above ground, pier at z = 6..9"}


def embankment_single():
    """Single track on a 4-high embankment with 1:1 grassed sides, 11 wide at the foot and 5 wide at the top."""
    t = Template("embankment_single", 11, 5)
    for y in range(4):
        t.fill(y, y, 0, 10 - y, y, L - 1, "minecraft:dirt")
        for x in (y, 10 - y):
            t.fill(x, y, 0, x, y, L - 1, "minecraft:grass_block", snowy="false")
    t.fill(3, 4, 0, 7, 4, L - 1, BED)                          # ballast; rail nodes at y = 5
    return t, {"rail_x": [5], "rail_y": 5, "note": "single-track embankment, 4 high, 1:1 grassed sides"}


def cutting_double():
    """Double-track cutting between 5-high stone-brick retaining walls with a coping, same track layout as the tunnel."""
    t = Template("cutting_double", 12, 7)
    t.fill(0, 0, 0, 11, 0, L - 1, WALL)
    track_bed(t, 1, 10)
    for x in (0, 11):
        t.fill(x, 1, 0, x, 5, L - 1, WALL)
        t.fill(x, 6, 0, x, 6, L - 1, "minecraft:smooth_stone_slab", type="bottom", waterlogged="false")
    return t, {"rail_x": [3, 8], "note": "double-track cutting, retaining walls 5 above rail level, 10 wide inside"}


def platform_shelter():
    """A 3x6 waiting shelter for the platform deck, open towards the track (west, -x): glass back and ends, slab roof, bench.
    On platform_side it goes at x = 4..6, behind the edge column, so the yellow line stays clear."""
    t = Template("platform_shelter", 3, 4, 6)
    for x, z in ((0, 0), (2, 0), (0, 5), (2, 5)):
        t.fill(x, 0, z, x, 2, z, "minecraft:dark_oak_log", axis="y")
    t.fill(2, 0, 1, 2, 2, 4, "minecraft:glass")                # back
    for z in (0, 5):
        t.fill(1, 0, z, 1, 2, z, "minecraft:glass")            # ends
    t.fill(0, 3, 0, 2, 3, 5, "minecraft:dark_oak_slab", type="bottom", waterlogged="false")
    for z in range(1, 5):
        t.put(1, 0, z, "minecraft:dark_oak_stairs", facing="east", half="bottom", shape="straight", waterlogged="false")
    return t, {"rail_x": [], "note": "platform shelter, open to the west, stands on the platform deck"}


def viaduct_arch():
    """Single-track brick arch viaduct: one 12-wide semicircular span (radius 6) with 2-block piers at both ends, so segments laid end to
    end make a continuous viaduct on 4-block piers. Original design (a generic Victorian masonry viaduct, not a copy of any real bridge).
    Brick arch rings in stone brick, spandrels in brick, 7 wide, deck 10 above the ground, parapets 2 high, rail nodes at y = 12."""
    t = Template("viaduct_arch", 7, 13)
    centre_z, centre_y, radius = 8.0, 3.0, 6.0
    for z in range(L):
        for y in range(10):
            d2 = (z + 0.5 - centre_z) ** 2 + (y + 0.5 - centre_y) ** 2
            inside = z in range(2, 14) and (y < 3 or d2 <= radius ** 2)
            if inside:
                continue
            ring = y >= 3 and d2 <= (radius + 1.2) ** 2 and z in range(1, 15)
            t.fill(0, y, z, 6, y, z, "minecraft:stone_bricks" if ring else "minecraft:bricks")
    t.fill(0, 10, 0, 6, 10, L - 1, "minecraft:smooth_stone")        # deck
    t.fill(1, 11, 0, 5, 11, L - 1, BED)                              # ballast; rail nodes at y = 12
    for x in (0, 6):
        t.fill(x, 11, 0, x, 12, L - 1, "minecraft:stone_brick_wall")  # parapets
    return t, {"rail_x": [3], "rail_y": 12, "note": "single-track brick arch viaduct, 12 m span, deck 10 above ground"}


def bridge_truss():
    """Single-track through-truss bridge, 16 long: two Warren trusses 8 apart, deck at y = 0, rail nodes at y = 2 on x = 4, 5 blocks
    clear above the rail between the trusses. Original design. Place it between abutments or piers; it carries only physical blocks."""
    t = Template("bridge_truss", 9, 9)
    CHORD, BARS = "minecraft:polished_andesite", "minecraft:iron_bars"
    t.fill(0, 0, 0, 8, 0, L - 1, "minecraft:smooth_stone")           # deck
    t.fill(2, 1, 0, 6, 1, L - 1, BED)                                  # ballast; rail nodes at y = 2
    for x in (0, 8):
        t.fill(x, 1, 0, x, 1, L - 1, CHORD)                            # lower chord
        t.fill(x, 8, 0, x, 8, L - 1, CHORD)                            # upper chord
        for z in (0, 5, 10, 15):
            t.fill(x, 2, z, x, 7, z, BARS)                             # verticals
        for z0, z1, up in ((0, 5, True), (5, 10, False), (10, 15, True)):
            steps = 5
            for k in range(steps + 1):                                 # Warren diagonal, drawn as a 4-connected line
                z = z0 + k if up else z1 - k
                y = 2 + round(5 * k / steps)
                t.put(x, y, z, BARS)
                if k < steps:
                    t.put(x, y, z + 1 if up else z - 1, BARS)
    for z in (0, 15):
        t.fill(1, 8, z, 7, 8, z, CHORD)                                # end portals
    return t, {"rail_x": [4], "rail_y": 2, "note": "single-track through-truss bridge, trusses 8 apart, 5 clear above rail"}


TEMPLATES = [side_platform, island_platform, tunnel_double, viaduct_single, embankment_single, cutting_double, platform_shelter,
             viaduct_arch, bridge_truss]


def _file_stem(t):
    return f"{t.name}_{t.size[2]}" if t.size[2] == L else t.name


def build():
    out, index = {}, {}
    for t, meta in (f() for f in TEMPLATES):
        out[_file_stem(t) + ".nbt"] = (t.nbt(), meta, t)
        out[_file_stem(t) + ".schem"] = (t.schem(), meta, t)
        index[_file_stem(t)] = {"size": list(t.size), "rail_x": meta["rail_x"], "rail_y": meta.get("rail_y", 1), "note": meta["note"]}
        check_clearance(t, meta)
    out["index.json"] = (json.dumps(index, indent=2, sort_keys=True).encode() + b"\n", {}, None)
    return out


def check_clearance(t, meta):
    """A train up to three blocks wide and four high on each rail column must find the space above the rail empty (templates with rails only)."""
    for rx in meta["rail_x"]:
        for (x, y, z), (block, _) in t.blocks.items():
            if abs(x - rx) <= 1 and meta.get("rail_y", 1) <= y < meta.get("rail_y", 1) + 4:
                raise SystemExit(f"{t.name}: {block} at {x},{y},{z} is inside the train clearance of rail column x={rx}")


def write():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, (data, meta, t) in build().items():
        (OUT / name).write_bytes(data)
        if name.endswith(".nbt"):
            print(f"{_file_stem(t)}: {t.size[0]}x{t.size[1]}x{t.size[2]}, {len(t.blocks)} blocks, rail x={meta['rail_x']}")


def check():
    built = build()
    on_disk = {p.name for p in OUT.iterdir() if p.suffix in (".nbt", ".schem", ".json")}
    problems = sorted(set(built) ^ on_disk)
    problems += [n for n, (data, _, _) in built.items() if n in on_disk and (OUT / n).read_bytes() != data]
    if problems:
        raise SystemExit("railway templates differ from the generator: " + ", ".join(problems))
    print(f"Verified {len(built)} files in {OUT}")


COLOURS = {BED: (128, 118, 110), KERB: (170, 170, 168), DECK: (150, 152, 152), WALL: (120, 120, 116), LAMP: (220, 236, 232),
           PLATFORM: (230, 196, 40), "minecraft:smooth_stone": (168, 168, 166), "minecraft:stone_brick_wall": (126, 126, 122),
           "minecraft:stone_bricks": (122, 122, 118), "minecraft:dirt": (134, 96, 67), "minecraft:grass_block": (96, 140, 70),
           "minecraft:smooth_stone_slab": (168, 168, 166), "minecraft:dark_oak_log": (66, 46, 30), "minecraft:glass": (196, 222, 232),
           "minecraft:dark_oak_slab": (72, 50, 32), "minecraft:dark_oak_stairs": (92, 64, 40),
           "minecraft:bricks": (150, 86, 70), "minecraft:iron_bars": (110, 114, 120)}


def preview():
    import numpy as np
    from PIL import Image
    sys.path.insert(0, str(ROOT / "scripts/preview"))
    import preview as pv
    tiles = []
    for name, (_, meta, t) in build().items():
        if not name.endswith(".nbt"):
            continue
        faces = []
        for (x, y, z), (block, _) in t.blocks.items():
            el = {"from": [x * 16, y * 16, z * 16], "to": [x * 16 + 16, y * 16 + 16, z * 16 + 16],
                  "faces": {f: {"color": COLOURS[block]} for f in ("north", "south", "east", "west", "up", "down")}}
            faces += pv.place({"elements": [el], "textures": {}}, extra=True)
        length, rail_y = t.size[2], meta.get("rail_y", 1)
        for rx in meta["rail_x"]:   # where the MTR rail goes, drawn as a thin dark strip
            el = {"from": [rx * 16 + 4, rail_y * 16, 0], "to": [rx * 16 + 12, rail_y * 16 + 2, length * 16],
                  "faces": {f: {"color": (40, 34, 30)} for f in ("north", "south", "east", "west", "up", "down")}}
            faces += pv.place({"elements": [el], "textures": {}}, extra=True)
        pts = np.array([c for f in faces for c in (f["o"], f["o"] + f["u"], f["o"] + f["v"], f["o"] + f["u"] + f["v"])])
        lo, hi = pts.min(0), pts.max(0)
        row = []
        for d in ((0, 0, -1), (-1, 0, 0), (-1, 0.9, -1.2)):
            row.append(pv.render(faces, pv.camera(d), 360, False, (lo + hi) / 2, max(np.linalg.norm(hi - lo) / 2 * 1.02, 4.0), bg=(217, 224, 231)))
        tile = Image.new("RGB", (1080, 380), (217, 224, 231))
        for k, img in enumerate(row):
            tile.paste(img, (k * 360, 20))
        from PIL import ImageDraw
        ImageDraw.Draw(tile).text((8, 4), f"{name}  {t.size[0]}x{t.size[1]}x{t.size[2]}  ({meta['note']})", fill=(30, 30, 30))
        tiles.append(tile)
    sheet = Image.new("RGB", (1080, 380 * len(tiles)), (217, 224, 231))
    for k, tile in enumerate(tiles):
        sheet.paste(tile, (0, k * 380))
    out = ROOT / "build/preview/railway-templates.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--preview", action="store_true")
    a = ap.parse_args()
    preview() if a.preview else check() if a.check else write()
