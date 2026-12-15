#!/usr/bin/env python3
"""Structural tests for the generated sign-objects pack (no Minecraft needed). Usage: python3 scripts/signs/test_objects.py
Checks: ids unique and every texture/model exists; OBJ indices and UVs valid; every object's texture matches its model's atlas layout;
double-faced signs carry a correct back face (left/right arrows mirrored, ahead/down identical); a sign's two faces never both point the same screen side;
modular rows have no frame at their seams; names are unique, searchable (country code first) and localisation lists are complete."""
import json, sys
from pathlib import Path
from PIL import Image, ImageChops
sys.path.insert(0, str(Path(__file__).parent))
import build_objects as B

pack = B.PACK
res = json.loads((pack / "assets/mtr/mtr_custom_resources.json").read_text(encoding="utf-8"))["objects"]
lang = json.loads((pack / "assets/mtr/lang/en_us.json").read_text(encoding="utf-8"))
ids = [o["id"] for o in res]; assert len(ids) == len(set(ids)) == 592, len(ids)
names = [lang[o["name"]] for o in res]; assert len(set(names)) == len(names), "duplicate display names"
assert all(n.split(" · ")[0] in {c.upper() for c in B.C} for n in names), "every name starts with its country code"
models = {}
for m in B.MODELS:
    lines = (pack / f"assets/{B.NS}/models/{m}.obj").read_text().splitlines()
    nv = sum(l.startswith("v ") for l in lines); nt = sum(l.startswith("vt ") for l in lines)
    for l in lines:
        if l.startswith("vt "):
            u, v = map(float, l.split()[1:]); assert 0 <= u <= 1 and 0 <= v <= 1, (m, l)
        if l.startswith("f "):
            for tri in l.split()[1:]:
                a, b, c = map(int, tri.split("/")); assert 1 <= a <= nv and 1 <= b <= nt and 1 <= c <= 6, (m, l)
    assert "usemtl default.png" in lines, m + ": MTR needs the default.png material to pick textureResource"
    models[m] = len(lines)
W = {"gantry06": 6, "gantry08": 8, "gantry10": 10}
for o in res:
    tex = pack / "assets" / o["textureResource"].replace(":", "/", 1); assert tex.exists(), tex
    mk = o["modelResource"].split("/")[-1][:-4]; assert (pack / "assets" / o["modelResource"].replace(":", "/", 1)).exists()
    im = Image.open(tex)
    if mk in W: assert im.size == (2 * W[mk] * B.GANTRY_PPB + 8, B.GANTRY_PPB), (tex, im.size)
    if mk == "tile": assert im.size == (B.MOD_PPB + 8, B.MOD_PPB), tex
    if mk == "row": assert im.size == (4 * B.MOD_PPB + 8, B.MOD_PPB), tex
# arrows on both faces: left/right differ between faces, and the back of "left" equals the front of "right" (same layout, same words)
for code in ("fr", "gb", "ru"):
    for word in ("exit", "departures"):
        fl, _ = B.gantry_texture(code, 6, word, "left"); fr, _ = B.gantry_texture(code, 6, word, "right"); fa, _ = B.gantry_texture(code, 6, word, "ahead")
        w = 6 * B.GANTRY_PPB
        half = lambda im, i: im.crop((i * w, 0, (i + 1) * w, B.GANTRY_PPB)).convert("RGB")
        same = lambda a, b: ImageChops.difference(a, b).getbbox() is None
        assert same(half(fl, 1), half(fr, 0)) and same(half(fr, 1), half(fl, 0)), f"{code} {word}: the back of 'left' must be the front of 'right'"
        assert not same(half(fl, 0), half(fl, 1)), f"{code} {word}: left sign must differ front/back"
        assert same(half(fa, 0), half(fa, 1)), f"{code} {word}: 'ahead' reads the same from both faces"
# modular rows: nothing drawn on the left/right/top edge columns/rows (full bleed), so butted rows show no doubled frame
bg = {c: B.rgb(B.C[c][0]) for c in B.C}
for code in B.C:
    for word in ("passports", "exit"):
        tex, _ = B.row_texture(code, word, "right"); r = tex.convert("RGB").crop((0, 0, 4 * B.MOD_PPB, B.MOD_PPB))
        for x in (0, 1, 4 * B.MOD_PPB - 1): assert all(r.getpixel((x, y)) == bg[code] for y in range(0, B.MOD_PPB - 6)), (code, word, "frame at the side seam")
        assert all(r.getpixel((x, 0)) == bg[code] for x in range(4 * B.MOD_PPB)), (code, word, "frame on the top seam")
print(f"sign object tests passed: {len(res)} objects, {len(B.MODELS)} models")
