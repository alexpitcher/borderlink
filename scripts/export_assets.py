#!/usr/bin/env python3
"""Export BorderLink's Blockbench sources to Minecraft runtime assets. Standard library only; fully deterministic.

    python3 scripts/export_assets.py            # write models + textures
    python3 scripts/export_assets.py --check    # fail if committed runtime assets differ from the sources (CI)

Source of truth: ``assets-src/blockbench/*.bbmodel`` (geometry, UVs and the embedded texture sheet). Runtime
output: ``src/main/resources/assets/borderlink/models/block/<name>.json`` and ``textures/block/<texture>.png``.
Each .bbmodel's ``borderlink.outputs`` lists the runtime models cut from it: element-name patterns (fnmatch) plus
``render_type`` and ``display`` options. One editable scene therefore yields the static model, animated parts, etc.
"""
import base64
import fnmatch
import glob
import json
import os
import struct
import sys
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "assets-src", "blockbench")
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "borderlink")
FACES = ("north", "east", "south", "west", "up", "down")


def num(v):
    v = round(float(v), 4)
    return int(v) if v == int(v) else v


def export_model(doc, opts):
    """One runtime model: the elements of ``doc`` whose names match any of ``opts['include']`` (fnmatch)."""
    res = doc["resolution"]["width"]
    scale = 16.0 / res
    tex = doc["borderlink"]["texture"]
    out = {}
    out["textures"] = {"0": f"borderlink:block/{tex}", "particle": f"borderlink:block/{tex}"}
    if "render_type" in opts:
        out["render_type"] = opts["render_type"]
    if "display" in opts:
        out["display"] = opts["display"]
    elements = []
    for el in doc["elements"]:
        if not any(fnmatch.fnmatchcase(el["name"], pat) for pat in opts["include"]):
            continue
        e = {"name": el["name"], "from": [num(c) for c in el["from"]], "to": [num(c) for c in el["to"]]}
        rot = el.get("rotation", [0, 0, 0])
        for axis, angle in zip("xyz", rot):
            if angle:
                e["rotation"] = {"angle": num(angle), "axis": axis, "origin": [num(c) for c in el["origin"]]}
        if opts.get("shade") is False:
            e["shade"] = False
        faces = {}
        for f in FACES:
            face = el["faces"][f]
            if face.get("texture") is None:
                continue
            faces[f] = {"uv": [num(c * scale) for c in face["uv"]], "texture": "#0"}
            if face.get("tint") is not None:
                faces[f]["tintindex"] = face["tint"]
        e["faces"] = faces
        elements.append(e)
    out["elements"] = elements
    return out


def render(doc, opts):
    return (json.dumps(export_model(doc, opts), indent=2) + "\n").encode("utf-8")


def texture_bytes(doc):
    src = doc["textures"][0]["source"]
    prefix = "data:image/png;base64,"
    if not src.startswith(prefix):
        raise SystemExit(f"{doc['name']}: texture is not an embedded PNG")
    return base64.b64decode(src[len(prefix):])


def rgba_png(size, pixels):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    rows = b"".join(b"\0" + bytes(c for pixel in row for c in pixel) for row in pixels)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
            + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


def reader_materials(doc):
    # Pixel regions from scripts/author/reader.py. LabPBR: XY/AO/height and smoothness/F0/porosity/emission.
    if doc["resolution"] != {"width": 128, "height": 128}:
        raise ValueError("Update reader material regions for the new atlas size")
    normal = [[(128, 128, 255, 255)] * 128 for _ in range(128)]
    spec = [[(58, 10, 0, 255)] * 128 for _ in range(128)]  # graphite
    for x0, y0, x1, y1, smooth, f0 in (
        (0, 0, 40, 40, 120, 230),   # brushed cabinet
        (0, 40, 64, 92, 105, 230),  # service panel
        (72, 0, 96, 16, 24, 8),     # rubber
        (96, 0, 120, 10, 220, 10),  # camera
        (64, 88, 88, 98, 180, 10),
        (64, 40, 128, 86, 202, 10),  # scanner
        (0, 92, 64, 128, 154, 10),   # screen
    ):
        for y in range(y0, y1):
            grain = (y * 17 + y * y * 3) % 11 - 5 if f0 == 230 else 0
            for x in range(x0, x1):
                spec[y][x] = (smooth + grain, f0, 0, 255)
                normal[y][x] = (128, 128 + grain, 255, 255)
    for x in range(8, 56):
        normal[66][x] = (128, 128, 204, 250)  # recessed service seam
        normal[65][x] = (128, 144, 255, 255)
        normal[67][x] = (128, 112, 255, 255)
    folder = os.path.join(ROOT, "resourcepacks", "borderlink-reader-lab", "assets", "borderlink", "textures", "block")
    return {os.path.join(folder, "reader_" + suffix + ".png"): rgba_png(128, pixels)
            for suffix, pixels in (("n", normal), ("s", spec))}


def main():
    check = "--check" in sys.argv
    problems, written = [], 0
    for path in sorted(glob.glob(os.path.join(SRC, "*.bbmodel"))):
        with open(path, encoding="utf-8") as f:
            doc = json.load(f)
        tex = doc["borderlink"]["texture"]
        targets = {os.path.join(OUT, "textures", "block", tex + ".png"): texture_bytes(doc)}
        if tex == "reader":
            targets.update(reader_materials(doc))
        for out_name, opts in doc["borderlink"]["outputs"].items():
            data = render(doc, opts)
            if not json.loads(data)["elements"]:
                problems.append(f"{os.path.relpath(path, ROOT)}: output {out_name} selects no elements")
            targets[os.path.join(OUT, "models", "block", out_name + ".json")] = data
        for target, data in targets.items():
            rel = os.path.relpath(target, ROOT)
            if check:
                if not os.path.exists(target) or open(target, "rb").read() != data:
                    problems.append(f"{rel} does not match {os.path.relpath(path, ROOT)} (run scripts/export_assets.py)")
            else:
                os.makedirs(os.path.dirname(target), exist_ok=True)
                with open(target, "wb") as f:
                    f.write(data)
                written += 1
    if check:
        if problems:
            print("\n".join(problems))
            return 1
        print("runtime assets match the Blockbench sources")
        return 0
    print(f"exported {written} files")
    return 0


if __name__ == "__main__":
    sys.exit(main())
