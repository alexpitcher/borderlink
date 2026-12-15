#!/usr/bin/env python3
"""Builds a stand-in for the runtime BTA completion pack (compat/bta) from its recipe, for measurement only (atlas_trim.py).

The completion pack is generated while the game runs, so a file-based audit cannot see it. This writes a jar with what it serves:
the PNGs the recipe copies from the legacy jar or the installed BTA jar (under their served names) and the models it serves (copied,
cloned, rotated, inline, or with the fixes' texture patches). Copy the result into the instance's mods folder as zz-bta-completion.jar
before running atlas_trim.py, and delete it afterwards. BorderLink's own textures ("own" entries) are not included.

  python3 modpack/tools/atlas_completion_standin.py src/main/resources/data/borderlink/bta_completion.json \
      <instance>/borderlink/bta-legacy/<legacy jar> <instance>/mods/<BTA beta.3 jar> <out.jar>
"""
import json
import sys
import zipfile

recipe, legacy_p, bta_p, out_p = sys.argv[1:5]
r = json.load(open(recipe, encoding="utf-8"))
legacy, bta = zipfile.ZipFile(legacy_p), zipfile.ZipFile(bta_p)
out = zipfile.ZipFile(out_p, "w", zipfile.ZIP_STORED)
pngs = models = skipped = 0


def resolve(path, depth=0):
    """Bytes of a recipe path: its own recipe entry, else the legacy jar, else the installed BTA jar."""
    spec = r["assets"].get(path)
    if spec is None:
        for src in (legacy, bta):
            try:
                return src.read(path)
            except KeyError:
                pass
        return None
    if "copy" in spec:
        src = legacy if spec.get("from") == "legacy" else bta
        try:
            return src.read(spec["copy"])
        except KeyError:
            return None
    if "json" in spec:
        return json.dumps(spec["json"]).encode()
    if depth < 6 and ("clone" in spec or "rotate" in spec):
        base = resolve(spec.get("clone") or spec.get("rotate"), depth + 1)
        if base is None:
            return None
        d = json.loads(base.decode("utf-8-sig", "replace"))
        d.setdefault("textures", {}).update(spec.get("textures") or {})
        return json.dumps(d).encode()
    return None


for path, spec in r["assets"].items():
    data = None
    if "clone" in spec or "rotate" in spec:
        data = resolve(path)
    elif "copy" in spec:
        src = legacy if spec.get("from") == "legacy" else bta
        try:
            data = src.read(spec["copy"])
        except KeyError:
            data = None
    elif "json" in spec:
        data = json.dumps(spec["json"]).encode()
    if data is None:
        skipped += 1
        continue
    fx = r["fixes"].get(path, {})
    if path.endswith(".json") and ("textures" in fx or "retex" in fx):
        d = json.loads(data.decode("utf-8-sig", "replace"))
        d.setdefault("textures", {}).update(fx.get("textures", {}))
        d["textures"].update({"retex%d" % i: v for i, v in enumerate(fx.get("retex", {}).values())})
        data = json.dumps(d).encode()
    out.writestr(path, data)
    pngs += path.endswith(".png")
    models += "/models/" in path
for i, (path, fx) in enumerate(r["fixes"].items()):
    if path not in r["assets"] and "textures" in fx:
        out.writestr(f"assets/zz/models/fixrefs/{i}.json", json.dumps({"textures": fx["textures"]}))
out.writestr("pack.mcmeta", json.dumps({"pack": {"pack_format": 15, "description": "stand-in"}}))
out.close()
print(f"pngs {pngs}, models {models}, skipped (clone/rotate/own, not modelled) {skipped}")
