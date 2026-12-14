#!/usr/bin/env python3
"""Export BorderLink's Blockbench sources to Minecraft runtime assets. Standard library only; fully deterministic.

    python3 scripts/export_assets.py            # write models + textures
    python3 scripts/export_assets.py --check    # fail if committed runtime assets differ from the sources (CI)

Source of truth: ``assets-src/blockbench/*.bbmodel`` (geometry, UVs and the embedded texture sheet). Runtime
output: ``src/main/resources/assets/borderlink/models/block/<name>.json`` and ``textures/block/<texture>.png``.
Each .bbmodel's ``borderlink.outputs`` lists the runtime models cut from it: element-name patterns (fnmatch) plus
``render_type``, ``display`` and ``emissive`` (element patterns drawn at full brightness through Forge's per-face ``forge_data``) options. One editable scene therefore yields the static model, animated parts, etc.
"""
import base64
import fnmatch
import glob
import json
import os
import sys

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
        # lit parts (status lines, lamps, downlights): Forge's per-face light override keeps them at full brightness in the dark and under shaders
        glow = any(fnmatch.fnmatchcase(el["name"], pat) for pat in opts.get("emissive", ()))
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
            if glow:
                faces[f]["forge_data"] = {"block_light": 15, "sky_light": 15}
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


def main():
    check = "--check" in sys.argv
    problems, written = [], 0
    for path in sorted(glob.glob(os.path.join(SRC, "*.bbmodel"))):
        with open(path, encoding="utf-8") as f:
            doc = json.load(f)
        tex = doc["borderlink"]["texture"]
        targets = {os.path.join(OUT, "textures", "block", tex + ".png"): texture_bytes(doc)}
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
