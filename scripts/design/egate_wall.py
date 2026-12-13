#!/usr/bin/env python3
"""Generates the e-gate assembly side wall (block borderlink:egate_wall): its six models (entry/mid/exit x left/right), blockstate and texture.
Editable source of that art (run from the repository root; deterministic, Pillow only).

Authored for travel towards +z (south) with the wall on the LEFT of the lane, so the lane lies to the west and the wall's inner face is x=0;
the right-hand wall is its mirror image (inner face x=16). The blockstate rotates the models for the other directions of travel.
Dimensions follow the gate housing: the wall base and glass line run continuously between the two housings; the end pieces carry a steel
post (2.2 px deep, up to 23.6 px) in the housing's brushed steel and graphite cap.
"""
import json, os, random
from PIL import Image

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "borderlink")
SW = {"steel": (0, 0), "graphite": (8, 0), "glass": (16, 0), "led": (24, 0), "steel_dark": (0, 8)}
NAMES = {"n": "north", "s": "south", "e": "east", "w": "west", "u": "up", "d": "down"}


def texture(path):
    rnd = random.Random(11)
    im = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    for x in range(8):
        for y in range(8):
            v = 172 + (y % 2) * 5 + rnd.randint(-4, 4); im.putpixel((x, y), (v, v + 4, v + 10, 255))
            g = 50 + rnd.randint(-2, 2); im.putpixel((8 + x, y), (g, g + 2, g + 6, 255))
            im.putpixel((16 + x, y), (206, 230, 238, 60))
            im.putpixel((24 + x, y), (96, 220, 236, 255))
            d = 138 + rnd.randint(-3, 3); im.putpixel((x, 8 + y), (d, d + 3, d + 9, 255))
    im.save(path)


def box(name, f, t, mat, sides="nsewud", mirror=False):
    if mirror: f, t = [16 - t[0], f[1], f[2]], [16 - f[0], t[1], t[2]]
    x, y = SW[mat]
    uv = [(x + 2) / 2, (y + 2) / 2, (x + 6) / 2, (y + 6) / 2]    # model UVs are 0-16 whatever the sheet size
    return {"name": name, "from": [round(v, 3) for v in f], "to": [round(v, 3) for v in t], "faces": {NAMES[c]: {"uv": uv, "texture": "#0"} for c in sides}}


def wall(part, mirror):
    z0 = 2.2 if part == "entry" else 0.0
    z1 = 13.8 if part == "exit" else 16.0
    m = lambda *a, **k: box(*a, mirror=mirror, **k)
    els = [m("base", [0, 0, 0], [4, 5, 16], "graphite", "nsewu"),
           m("status_line", [-0.04, 2.3, 0], [0, 2.9, 16], "led", "w" if not mirror else "e"),
           m("lip", [0.2, 5, 0], [3.8, 5.6, 16], "steel"),
           m("glass", [1.2, 5.6, z0], [1.7, 21, z1], "glass"),
           m("rail", [0.4, 21, 0], [3.4, 22.2, 16], "steel"),
           m("rail_step", [0.9, 22.2, 0], [2.9, 22.8, 16], "steel_dark")]
    if part == "entry":
        els += [m("post", [0, 5, 0], [4, 23.6, 2.2], "steel"), m("post_cap", [0, 23.6, 0], [4, 24, 2.2], "graphite")]
    if part == "exit":
        els += [m("post", [0, 5, 13.8], [4, 23.6, 16], "steel"), m("post_cap", [0, 23.6, 13.8], [4, 24, 16], "graphite")]
    if mirror:   # the status line faces the lane, which is now on the +x side
        for e in els:
            if e["name"] == "status_line": e["from"][0], e["to"][0] = 16.0, 16.04
    return els


def main():
    models = os.path.join(RES, "models", "block")
    texture(os.path.join(RES, "textures", "block", "egate_wall.png"))
    for part in ("entry", "mid", "exit"):
        for side, mirror in (("left", False), ("right", True)):
            d = {"render_type": "minecraft:translucent", "textures": {"0": "borderlink:block/egate_wall", "particle": "borderlink:block/egate_wall"}, "elements": wall(part, mirror)}
            with open(os.path.join(models, f"egate_wall_{part}_{side}.json"), "w") as f: json.dump(d, f, indent=2); f.write("\n")
    rot = {"south": 0, "west": 90, "north": 180, "east": 270}
    variants = {}
    for facing, y in rot.items():
        for left in ("true", "false"):
            for part in ("entry", "mid", "exit"):
                v = {"model": f"borderlink:block/egate_wall_{part}_{'left' if left == 'true' else 'right'}"}
                if y: v["y"] = y
                variants[f"facing={facing},left={left},part={part}"] = v
    with open(os.path.join(RES, "blockstates", "egate_wall.json"), "w") as f: json.dump({"variants": variants}, f, indent=2); f.write("\n")


if __name__ == "__main__":
    main()
