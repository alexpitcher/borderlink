#!/usr/bin/env python3
"""Which block-atlas sprites does nothing refer to? (#28 follow-up: the atlas no longer fits a 16384 GPU limit)

Reuses atlas_budget's reading of the instance (vanilla jar, mod jars, resource packs) and adds a scan of every model JSON in every
source for the textures it names. A sprite no model, atlas single or particle file names is "unreferenced": the directory source
puts every PNG under textures/block and textures/item into the atlas whether or not anything draws it. Code can also load a
sprite by name (a block-entity renderer), which this cannot see, so unreferenced is a candidate for trimming, not proof.

    python3 -I modpack/tools/atlas_trim.py --instance <minecraft dir> --client-jar <1.20.1.jar> [--max-texture-size 16384]
        [--min-side 256] [--json out.json]

Read-only; standard library only.
"""
import argparse
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import atlas_budget as ab  # noqa: E402


def referenced(srcs):
    """Set of 'ns:path' sprite ids named by any model, particle file or atlas single in any source."""
    refs = set()

    def add(value, default_ns="minecraft"):
        if not isinstance(value, str) or value.startswith("#"):
            return
        ns, _, path = value.rpartition(":") if ":" in value else (default_ns, "", value)
        refs.add(f"{ns or default_ns}:{path}")

    for kind, name, zf in srcs:
        for n in zf.namelist():
            if not n.endswith(".json") or not n.startswith("assets/"):
                continue
            parts = n.split("/")
            if len(parts) < 4:
                continue
            ns = parts[1]
            if parts[2] == "models":
                try:
                    d = json.loads(zf.read(n).decode("utf-8-sig", "replace"))
                except Exception:
                    continue
                for v in (d.get("textures") or {}).values():
                    add(v)
                for ov in d.get("overrides") or []:
                    pass
            elif parts[2] == "particles":
                try:
                    d = json.loads(zf.read(n).decode("utf-8-sig", "replace"))
                except Exception:
                    continue
                for v in d.get("textures") or []:
                    add(v)
            elif parts[2] == "atlases":
                try:
                    d = json.loads(zf.read(n).decode("utf-8-sig", "replace"))
                except Exception:
                    continue
                for s in d.get("sources") or []:
                    if s.get("type", "").endswith("single") and "resource" in s:
                        add(s["resource"])
    return refs


def write_filter(path, sprite_ids):
    """One minecraft:filter source per namespace, matching exactly the listed sprite paths (the atlas id is the path under textures/ without .png)."""
    by_ns = {}
    for sid in sprite_ids:
        ns, _, p = sid.partition(":")
        by_ns.setdefault(ns, []).append(p)
    sources = []
    for ns in sorted(by_ns):
        alt = "|".join(re.escape(p) for p in sorted(by_ns[ns]))
        sources.append({"type": "minecraft:filter", "pattern": {"namespace": "^" + re.escape(ns) + "$", "path": "^(" + alt + ")$"}})
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump({"sources": sources}, fh, indent=2)
        fh.write("\n")
    print(f"wrote {path}: {len(sprite_ids)} sprites in {len(sources)} filters")


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--instance", required=True)
    ap.add_argument("--client-jar", required=True)
    ap.add_argument("--max-texture-size", type=int, default=16384)
    ap.add_argument("--min-side", type=int, default=256, help="only list unreferenced sprites with a larger side of at least this")
    ap.add_argument("--json")
    ap.add_argument("--emit-filter", metavar="FILE", help="write an atlases/blocks.json that filters these sprites out of the blocks atlas")
    a = ap.parse_args()
    mc = a.instance
    opts = ab.read_options(mc)
    mip = int(opts.get("mipmapLevels", 4))
    order = json.loads(opts["resourcePacks"]) if "resourcePacks" in opts else []
    srcs = ab.load_sources(mc, a.client_jar, os.path.join(mc, "mods"), os.path.join(mc, "resourcepacks"), order)
    dirs, singles, filters, unsupported, perms = ab.atlas_sources(srcs)
    win = ab.resolve(ab.scan(srcs, dirs, singles, mip, perms))
    refs = referenced(srcs)
    total = ab.area(win)
    unref = {sid: v for sid, v in win.items() if sid not in refs}
    unref_area = sum(v[1][0] * v[1][1] for v in unref.values())
    print(f"sprites {len(win):,}, area {total:,} px ({total / 2**28:.1%} of 16384x16384)")
    print(f"unreferenced by any model, particle or atlas single: {len(unref):,} sprites, {unref_area:,} px ({unref_area / total:.1%} of the atlas)")
    big = sorted(((v[1][0] * v[1][1], v[1][0], v[1][1], sid, srcs[v[0]][1]) for sid, v in unref.items() if max(v[1][0], v[1][1]) >= a.min_side), reverse=True)
    print(f"\nunreferenced sprites with a side >= {a.min_side}px: {len(big)} ({sum(b[0] for b in big):,} px)")
    by_src = {}
    for area, w, h, sid, src in big:
        by_src.setdefault(src, [0, 0])
        by_src[src][0] += 1
        by_src[src][1] += area
    for src, (n, ar) in sorted(by_src.items(), key=lambda kv: -kv[1][1]):
        print(f"  {n:4} sprites {ar:13,} px  {src}")
    print("\nlargest unreferenced:")
    for area, w, h, sid, src in big[:30]:
        print(f"  {w}x{h:<6} {sid}  [{src}]")
    kept = {sid: v for sid, v in win.items() if not (sid in unref and max(v[1][0], v[1][1]) >= a.min_side)}
    for label, w in (("as is", win), (f"without the {len(big)} large unreferenced sprites", kept)):
        t = ab.area(w)
        sim = ab.stitch(ab.sprites_of(w, mip), a.max_texture_size)
        print(f"\n{label}: {t:,} px ({t / 2**28:.1%} of 16384x16384); stitch at limit {a.max_texture_size}: {sim if sim else 'DOES NOT FIT'}")
    if a.emit_filter:
        write_filter(a.emit_filter, [b[3] for b in big])
    if a.json:
        json.dump({"unreferenced_large": [{"sprite": b[3], "w": b[1], "h": b[2], "source": b[4]} for b in big]}, open(a.json, "w"), indent=2)


if __name__ == "__main__":
    main()
