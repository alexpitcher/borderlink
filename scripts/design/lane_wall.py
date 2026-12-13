#!/usr/bin/env python3
"""Generates the checkpoint side-wall models (block borderlink:checkpoint_wall) and its texture, in one of three design concepts.

    python3 scripts/design/lane_wall.py A|B|C [--reader]     # writes runtime models/texture (and, with --reader, patches the reader's plinth)

The wall is built from the same materials as the e-gate booth (brushed steel, graphite, a thin glass pane, the cyan status line) and
sits on the same grid as the glass partition: a centre post plus an arm towards each connected neighbour (other wall pieces, a gate door
housing at its side, the reader on its front/back face). Collision/shape is the BlockConnecting one (unchanged); only the look differs.
Deterministic, stdlib + Pillow.
"""
import json, os, random, sys
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
RES = os.path.join(ROOT, "src", "main", "resources", "assets", "borderlink")

# swatches on a 32x32 sheet: name -> (x, y, w, h)
SW = {"steel": (0, 0, 8, 8), "graphite": (8, 0, 8, 8), "glass": (16, 0, 8, 8), "led": (24, 0, 8, 8), "steel_dark": (0, 8, 8, 8), "slot": (8, 8, 8, 8)}


def texture(path):
    rnd = random.Random(7)
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    for x in range(8):
        for y in range(8):
            v = 170 + (y % 2) * 5 + rnd.randint(-4, 4)       # brushed steel, horizontal grain
            im.putpixel((x, y), (v, v + 4, v + 10, 255))
            g = 52 + rnd.randint(-2, 2)                         # graphite
            im.putpixel((8 + x, y), (g, g + 2, g + 6, 255))
            im.putpixel((16 + x, y), (206, 230, 238, 62))     # glass: pale tint, ~24% alpha
            im.putpixel((24 + x, y), (96, 220, 236, 255))     # status line, same cyan as the reader deck
            d = 138 + rnd.randint(-3, 3)
            im.putpixel((x, 8 + y), (d, d + 3, d + 9, 255))   # shadowed steel
            im.putpixel((8 + x, 8 + y), (22, 24, 28, 255))    # slot / recess
    im.save(path)


def box(name, f, t, mat, sides="nsewud"):
    """A cuboid; every face samples the middle of its swatch (the swatches are uniform, so no UV stretching matters)."""
    x, y, w, h = SW[mat]
    uv = [(x + 2) / 2, (y + 2) / 2, (x + 6) / 2, (y + 6) / 2]   # model UVs are in 0-16 units whatever the sheet size (32 px here)
    names = {"n": "north", "s": "south", "e": "east", "w": "west", "u": "up", "d": "down"}
    return {"name": name, "from": [round(v, 3) for v in f], "to": [round(v, 3) for v in t],
            "faces": {names[c]: {"uv": uv, "texture": "#0"} for c in sides}}


def concept(c):
    """-> (core elements, arm elements, reader plinth height). The arm runs from the cell centre to the north edge (z 8 -> 0)."""
    if c == "A":   # plinth and frame: continuous graphite base, recessed glass, slim steel edging, stepped top
        core = [box("base", [6.4, 0, 6.4], [9.6, 3.6, 9.6], "graphite"), box("post", [7.2, 3.6, 7.2], [8.8, 22.4, 8.8], "steel"),
                box("cap", [7.0, 22.4, 7.0], [9.0, 22.8, 9.0], "steel_dark"), box("cap2", [7.4, 22.8, 7.4], [8.6, 23.2, 8.6], "steel")]
        arm = [box("base", [6.4, 0, 0], [9.6, 3.6, 8], "graphite", "nsewu"), box("lip", [7.1, 3.6, 0], [8.9, 4.2, 8], "steel"),
               box("glass", [7.75, 4.2, 0], [8.25, 21.4, 8], "glass"), box("rail", [7.1, 21.4, 0], [8.9, 22.4, 8], "steel"),
               box("rail_step", [7.4, 22.4, 0], [8.6, 22.8, 8], "steel_dark")]
        return core, arm, 3.6
    if c == "B":   # cassette: tall graphite service base with a status line, glass above, bevelled steel cap (mirrors the booth's dark lower body)
        core = [box("base", [6.2, 0, 6.2], [9.8, 7.0, 9.8], "graphite"), box("band", [6.0, 7.0, 6.0], [10.0, 7.6, 10.0], "steel"),
                box("post", [7.2, 7.6, 7.2], [8.8, 22.0, 8.8], "steel"), box("cap", [6.9, 22.0, 6.9], [9.1, 22.6, 9.1], "steel_dark"),
                box("cap2", [7.3, 22.6, 7.3], [8.7, 23.0, 8.7], "steel")]
        arm = [box("base", [6.2, 0, 0], [9.8, 7.0, 8], "graphite", "nsewu"), box("led", [6.15, 3.2, 0], [6.2, 3.8, 8], "led", "w"),
               box("led2", [9.8, 3.2, 0], [9.85, 3.8, 8], "led", "e"), box("band", [6.0, 7.0, 0], [10.0, 7.6, 8], "steel"),
               box("glass", [7.75, 7.6, 0], [8.25, 21.4, 8], "glass"), box("rail", [6.9, 21.4, 0], [9.1, 22.0, 8], "steel_dark"),
               box("rail_step", [7.3, 22.0, 0], [8.7, 22.4, 8], "steel")]
        return core, arm, 7.0
    if c == "C":   # frameless fin: low kick-plate, near full-height glass, tapered steel fins at the cell centre, thin edge rail
        core = [box("kick", [6.8, 0, 6.8], [9.2, 2.4, 9.2], "graphite"), box("fin", [7.0, 2.4, 7.0], [9.0, 8, 9.0], "steel"),
                box("fin2", [7.2, 8, 7.2], [8.8, 17, 8.8], "steel"), box("fin3", [7.4, 17, 7.4], [8.6, 22.8, 8.6], "steel_dark"),
                box("cap", [7.1, 22.8, 7.1], [8.9, 23.2, 8.9], "graphite")]
        arm = [box("kick", [7.0, 0, 0], [9.0, 2.4, 8], "graphite", "nsewu"), box("glass", [7.8, 2.4, 0], [8.2, 22.4, 8], "glass"),
               box("rail", [7.5, 22.4, 0], [8.5, 22.8, 8], "steel"), box("rail_cap", [7.2, 22.8, 0], [8.8, 23.2, 8], "graphite")]
        return core, arm, 2.4
    raise SystemExit("concept A, B or C")


def write(name, elements, translucent=False):
    d = {"textures": {"0": "borderlink:block/checkpoint_wall", "particle": "borderlink:block/checkpoint_wall"}, "elements": elements}
    if translucent: d["render_type"] = "minecraft:translucent"
    json.dump(d, open(os.path.join(RES, "models", "block", name + ".json"), "w"), indent=2); open(os.path.join(RES, "models", "block", name + ".json"), "a").write("\n")


def main():
    c = sys.argv[1].upper()
    core, arm, ph = concept(c)
    texture(os.path.join(RES, "textures", "block", "checkpoint_wall.png"))
    write("checkpoint_wall_core", core)
    # the glass pane is the only translucent part: keep it in a separate model so the solid parts stay opaque
    solid = [e for e in arm if e["name"] != "glass"]; glass = [e for e in arm if e["name"] == "glass"]
    write("checkpoint_wall_arm", solid)
    write("checkpoint_wall_arm_glass", glass, True)
    write("checkpoint_wall_item", core + [e for e in arm if e["to"][2] <= 8], True)
    if "--reader" in sys.argv:   # the reader stands on the same continuous graphite base as the wall
        p = os.path.join(RES, "models", "block", "gate_reader.json"); d = json.load(open(p))
        for e in d["elements"]:
            if e["name"] == "plinth/base": e["from"] = [6.4 if c != "B" else 6.2, 0, 0]; e["to"] = [9.6 if c != "B" else 9.8, ph, 16]
        json.dump(d, open(p, "w"), indent=2); open(p, "a").write("\n")
    print("concept", c)


if __name__ == "__main__":
    main()
