#!/usr/bin/env python3
"""One-off, documented geometry/texture pass on the Blockbench sources (assets-src/blockbench): the checkpoint-cohesion design pass.
Run once from the repository root, then `python3 scripts/export_assets.py`. It edits the .bbmodel sources in place; the committed
sources remain the source of truth (this script is kept for traceability, not as a build step).

* glass partition: NOT touched by this pass (it stays its own block with its own design; partition() below is kept only as the record of an earlier experiment).
* gate housings (standard, compact, premium, wide): depth along the lane x0.6 about the leaf plane, thickness x0.85, ribs removed;
  indicator lenses follow the housing.  Leaves, collision and animation are untouched.
* reader: slimmer plinth, cabinet and deck.  The head (the screen the renderer draws on) is untouched.
"""
import base64, io, json, os, re
from PIL import Image

SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets-src", "blockbench")
KZ = 0.6          # housing depth along the lane; thickness is kept (the leaf stile and indicator lenses need it), the cap overhang is trimmed


def load(n): return json.load(open(os.path.join(SRC, n + ".bbmodel"), encoding="utf-8"))
def save(n, d): json.dump(d, open(os.path.join(SRC, n + ".bbmodel"), "w", encoding="utf-8"), indent=1); open(os.path.join(SRC, n + ".bbmodel"), "a").write("\n")


def set_box(e, f=None, t=None):
    if f: e["from"] = [round(v, 4) for v in f]
    if t: e["to"] = [round(v, 4) for v in t]


def edit_texture(doc, fn):
    src = doc["textures"][0]["source"]; pre = "data:image/png;base64,"
    im = Image.open(io.BytesIO(base64.b64decode(src[len(pre):]))).convert("RGBA"); fn(im)
    buf = io.BytesIO(); im.save(buf, "PNG", optimize=False)
    doc["textures"][0]["source"] = pre + base64.b64encode(buf.getvalue()).decode()


def partition():
    d = load("queue"); keep = []
    for e in d["elements"]:
        n = e["name"]
        if n == "partition_core/foot" or n.startswith("partition_arm/frost"): continue
        f, t = e["from"], e["to"]
        if n == "partition_core/post": set_box(e, [7.4, 0, 7.4], [8.6, 23.0, 8.6])
        elif n == "partition_core/cap": set_box(e, [7.3, 23.0, 7.3], [8.7, 23.4, 8.7])
        elif n == "partition_arm/pane": set_box(e, [7.75, 0.8, 0], [8.25, 22.6, 7.4])
        elif n == "partition_arm/top_rail": set_box(e, [7.55, 22.6, 0], [8.45, 23.0, 7.4])
        elif n == "partition_arm/bottom_rail": set_box(e, [7.55, 0, 0], [8.45, 0.8, 7.4])
        keep.append(e)
    d["elements"] = keep
    d["outliner"] = [o for o in d["outliner"]] if False else d["outliner"]
    def tex(im):
        for x in range(96, 104):
            for y in range(24, 32): im.putpixel((x, y), (206, 230, 236, 68))
    edit_texture(d, tex)
    d["outliner"] = prune_outliner(d["outliner"], {e["uuid"] for e in keep})
    save("queue", d)


def prune_outliner(items, uuids):
    out = []
    for i in items:
        if isinstance(i, str):
            if i in uuids: out.append(i)
        else:
            i = dict(i); i["children"] = prune_outliner(i.get("children", []), uuids); out.append(i)
    return out


HOUSING = re.compile(r"^(housing_[lr]|(compact|premium|wide)_[lr]|ind_.*|ind_open|ind_closed|ind_moving)(/|$)")


def housing(name):
    d = load(name); keep = []
    groups = {}
    for e in d["elements"]:                         # post width per housing group (name prefix before "/")
        if e["name"].endswith("/post"): groups[e["name"].split("/")[0]] = abs(e["to"][0] - e["from"][0])
    for e in d["elements"]:
        n = e["name"]
        if not HOUSING.match(n) or "leaf" in n.split("/")[0]:
            keep.append(e); continue
        if "rib" in n: continue
        grp = n.split("/")[0]
        f, t = e["from"], e["to"]
        for arr in (f, t):
            arr[2] = round(8 + (arr[2] - 8.75) * KZ, 4)
        w = groups.get(grp)
        short = n.split("/")[-1]
        if w and short in ("cap", "cap_lid", "cap_front_lens", "cap_back_lens"):     # trim the cap overhang to 0.3 px each side of the post
            left = f[0] < 8
            lo, hi = (0.0, w + 0.3) if left else (16 - w - 0.3, 16.0)
            if short == "cap_lid": lo, hi = (lo + 0.15, hi - 0.15) if left else (lo + 0.15, hi - 0.15)
            if short.endswith("lens"): lo, hi = (0.15, w + 0.15) if left else (16 - w - 0.15, 15.85)
            f[0], t[0] = round(lo, 4), round(hi, 4)
        keep.append(e)
    # indicator overlays sit on the lenses: give them the lens' x range (same family and side)
    lens = {}
    for e in keep:
        if e["name"].endswith("/cap_front_lens"):
            g = e["name"].split("/")[0]
            fam = "" if g.startswith("housing") else g[:-2] if g.endswith(("_l", "_r")) and g[:-2] in ("compact", "premium") else g
            lens[(fam, "l" if e["from"][0] < 8 else "r")] = (e["from"][0], e["to"][0], e["to"][2])
        if e["name"].endswith("/cap_back_lens"):
            g = e["name"].split("/")[0]
            fam = "" if g.startswith("housing") else g[:-2] if g.endswith(("_l", "_r")) and g[:-2] in ("compact", "premium") else g
            lens[(fam, "l" if e["from"][0] < 8 else "r", "back")] = e["from"][2]
    for e in keep:
        if e["name"].startswith("ind_"):
            m = re.match(r"ind_(?:(compact|premium|wide_[lr])_)?(?:open|closed|moving)/", e["name"])
            if not m: continue
            fam = m.group(1) or ""
            side = "l" if e["from"][0] < 8 else "r"
            if (fam, side) in lens:
                x0, x1, zf = lens[(fam, side)]
                e["from"][0], e["to"][0] = x0, x1
                if e["name"].endswith("front"): e["from"][2], e["to"][2] = round(zf, 4), round(zf + 0.06, 4)   # a clear 0.06 px skin in front of the lens (the coplanarity test needs > 0.05)
                else: zb = lens[(fam, side, "back")]; e["from"][2], e["to"][2] = round(zb - 0.06, 4), round(zb, 4)
    d["elements"] = keep
    d["outliner"] = prune_outliner(d["outliner"], {e["uuid"] for e in keep})
    save(name, d)


def reader():
    d = load("reader")
    for e in d["elements"]:
        n = e["name"]
        if n == "plinth/base": set_box(e, [4.4, 0, 5.0], [11.6, 0.6, 12.6])
        elif n == "cabinet/body": set_box(e, [5.6, 0.6, 5.6], [10.4, 14.2, 11.6])
        elif n == "cabinet/panel": set_box(e, [6.0, 2.2, 11.6], [10.0, 9.0, 11.75])
        elif n == "deck/slab": set_box(e, [3.8, 14.2, 4.6], [12.2, 15.0, 14.4])
    save("reader", d)


if __name__ == "__main__":
    housing("gate"); housing("gate_variants"); reader()
