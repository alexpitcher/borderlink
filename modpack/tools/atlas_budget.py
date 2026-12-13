#!/usr/bin/env python3
"""Block-atlas budget for a BorderLink client instance, measured from the files on disk (no game launch).

    python3 -I modpack/tools/atlas_budget.py --instance "<prism instance>/minecraft" [--client-jar minecraft-1.20.1-client.jar]
                                             [--json out.json] [--sweep] [--without <jar or pack name fragment> ...]

What it measures. Minecraft 1.20.1 builds `minecraft:textures/atlas/blocks.png-atlas` from every `atlases/blocks.json` in the resource stack
(vanilla's lists the `block/` and `item/` directories and a few singles). The stack is, lowest priority first: the vanilla client jar, the
mod jars (`mod_resources`), then the resource packs in the order of `options.txt`; the highest entry that has a texture wins, and its
`.png.mcmeta` is read from that same entry. Each winning sprite's size is its PNG size, or its animation frame size, rounded up to a multiple
of 2^mipmapLevels (the stitcher's rule). Their total area A is exact input data from the files.

What it does not measure. The stitched size is the smallest power-of-two width and height that the packing algorithm manages to fill, and the
packing waste is not modelled by the area figures, so "needs at least" is a lower bound from area alone. `simulated` re-runs Minecraft 1.20.1's Stitcher (ported here) on those exact sizes; `--validate-log` checks the port against every other atlas size the game logged. VRAM, load
time and frame rate are not measured. Atlas sources of type `unstitch`/`paletted_permutations` are counted but not sized. `--sweep` answers
"how much area would each source free if removed (with overrides re-resolved)", which is an attribution, not a promise that the atlas shrinks.

Standard library only. Read-only: it opens jars and zips for reading and writes nothing unless --json is given.
"""
import argparse, json, os, re, struct, sys, zipfile

CAPACITY = {"8192x8192": 8192 * 8192, "16384x8192": 16384 * 8192, "16384x16384": 16384 * 16384}


def pow2_ceil(n):
    p = 1
    while p < n:
        p <<= 1
    return p


def min_atlas(area, cap=16384):
    """Smallest (w, h) with both sides a power of two, w >= h, w <= cap, and w*h >= area: the least the atlas can be from area alone."""
    best = None
    w = 1
    while w <= cap:
        h = 1
        while h <= w:
            if w * h >= area and (best is None or w * h < best[0] * best[1] or (w * h == best[0] * best[1] and w - h < best[0] - best[1])):
                best = (w, h)
            h <<= 1
        w <<= 1
    return best


def read_options(mc):
    opts = {}
    try:
        for line in open(os.path.join(mc, "options.txt"), encoding="utf-8"):
            if ":" in line:
                k, v = line.rstrip("\n").split(":", 1)
                opts[k] = v
    except FileNotFoundError:
        pass
    return opts


def png_size(zf, name):
    with zf.open(name) as f:
        head = f.read(24)
    if head[:8] != b"\x89PNG\r\n\x1a\n" or head[12:16] != b"IHDR":
        return None
    return struct.unpack(">II", head[16:24])


def frame_size(w, h, meta):
    anim = (meta or {}).get("animation")
    if anim is None:
        return w, h, False
    fw, fh = anim.get("width", -1), anim.get("height", -1)
    if fw != -1 and fh != -1:
        return fw, fh, True
    if fw != -1:
        return fw, h, True
    if fh != -1:
        return w, fh, True
    m = min(w, h)
    return m, m, True


def round_mip(n, mip):
    q = 1 << mip
    return ((n + q - 1) // q) * q


def load_sources(mc, client_jar, mods_dir, packs_dir, pack_order):
    """[(kind, name, ZipFile)] lowest priority first."""
    srcs = [("vanilla", "vanilla", zipfile.ZipFile(client_jar))]
    for fn in sorted(os.listdir(mods_dir), key=str.lower):
        if fn.lower().endswith(".jar"):
            srcs.append(("mod", fn, zipfile.ZipFile(os.path.join(mods_dir, fn))))
    for entry in pack_order:
        if entry in ("vanilla", "mod_resources"):
            continue
        fn = entry[5:] if entry.startswith("file/") else entry
        path = os.path.join(packs_dir, fn)
        if os.path.isfile(path):
            srcs.append(("pack", fn, zipfile.ZipFile(path)))
        else:
            print(f"note: pack {fn!r} is in options.txt but not on disk; skipped", file=sys.stderr)
    return srcs


def atlas_sources(srcs, atlas="blocks"):
    """Directory prefixes and singles from every assets/*/atlases/<atlas>.json, plus a count of types this tool cannot size."""
    dirs, singles, filters, unsupported, perms = set(), set(), [], 0, []
    for _, _, z in srcs:
        for n in z.namelist():
            m = re.fullmatch(r"assets/([^/]+)/atlases/" + re.escape(atlas) + r"\.json", n)
            if not m:
                continue
            try:
                doc = json.loads(z.read(n).decode("utf-8-sig"))
            except Exception:
                continue
            for s in doc.get("sources", []):
                t = s.get("type", "").replace("minecraft:", "")
                if t == "directory":
                    dirs.add((s["source"].strip("/"), s.get("prefix", "")))
                elif t == "single":
                    r = s["resource"]
                    ns, path = r.split(":", 1) if ":" in r else ("minecraft", r)
                    singles.add((ns, path))
                elif t == "filter":
                    filters.append(s.get("pattern", {}))
                elif t == "paletted_permutations":
                    perms.append((s.get("textures", []), sorted(s.get("permutations", {}))))
                else:
                    unsupported += 1
    return dirs, singles, filters, unsupported, perms


def scan(srcs, dirs, singles, mip, perms=()):
    """per_source[i] = {sprite_id: (w, h, animated)} for textures that source defines and an atlas source would pick up."""
    per = []
    dir_prefixes = [(d + "/", pre) for d, pre in dirs]
    for _, _, z in srcs:
        names = set(z.namelist())
        mine = {}
        for n in names:
            if not n.endswith(".png") or not n.startswith("assets/"):
                continue
            parts = n.split("/", 3)
            if len(parts) < 4 or parts[2] != "textures":
                continue
            ns, rel = parts[1], parts[3][:-4]
            sid = None
            for d, pre in dir_prefixes:
                if rel.startswith(d):
                    sid = f"{ns}:{pre}{rel[len(d):]}"
                    break
            if sid is None and (ns, rel) in singles:
                sid = f"{ns}:{rel}"
            is_perm_base = any(f"assets/{(t.split(':', 1)[0] if ':' in t else 'minecraft')}/textures/{(t.split(':', 1)[1] if ':' in t else t)}.png" == n for tl, _ in perms for t in tl)
            if sid is None and not is_perm_base:
                continue
            if sid is None:
                sid = f"{ns}:{rel}#base"   # read for its size only; not an atlas sprite itself
            sz = png_size(z, n)
            if sz is None:
                continue
            meta = None
            if n + ".mcmeta" in names:
                try:
                    meta = json.loads(z.read(n + ".mcmeta").decode("utf-8-sig"))
                except Exception:
                    meta = None
            w, h, anim = frame_size(sz[0], sz[1], meta)
            mine[sid] = (round_mip(w, mip), round_mip(h, mip), anim, w, h)
            # a paletted_permutations source makes one sprite per permutation from each listed base texture, same size as the base
            for textures, suffixes in perms:
                for tex in textures:
                    tns, tpath = tex.split(":", 1) if ":" in tex else ("minecraft", tex)
                    if f"assets/{tns}/textures/{tpath}.png" == n:
                        for suf in suffixes:
                            mine[f"{tns}:{tpath}_{suf}"] = (round_mip(w, mip), round_mip(h, mip), anim, w, h)
        per.append({k: v for k, v in mine.items() if not k.endswith("#base")})
    return per


def resolve(per, excluded=()):
    """winner per sprite id: the highest-priority non-excluded source. Returns {sid: (index, (w, h, anim, rw, rh))}."""
    win = {}
    for i, mine in enumerate(per):
        if i in excluded:
            continue
        for sid, v in mine.items():
            win[sid] = (i, v)
    return win


def area(win):
    return sum(v[0] * v[1] for _, v in win.values())



class _Region:
    """net.minecraft.client.renderer.texture.Stitcher.Region (Minecraft 1.20.1), ported."""
    __slots__ = ("x", "y", "w", "h", "subs", "held")

    def __init__(self, x, y, w, h):
        self.x, self.y, self.w, self.h, self.subs, self.held = x, y, w, h, None, False

    def add(self, w, h):
        if self.held:
            return False
        if w <= self.w and h <= self.h:
            if w == self.w and h == self.h:
                self.held = True
                return True
            if self.subs is None:
                self.subs = [_Region(self.x, self.y, w, h)]
                k, l = self.w - w, self.h - h
                if l > 0 and k > 0:
                    if max(self.h, k) >= max(self.w, l):
                        self.subs.append(_Region(self.x, self.y + h, w, l))
                        self.subs.append(_Region(self.x + w, self.y, k, self.h))
                    else:
                        self.subs.append(_Region(self.x + w, self.y, k, h))
                        self.subs.append(_Region(self.x, self.y + h, self.w, l))
                elif k == 0:
                    self.subs.append(_Region(self.x, self.y + h, w, l))
                elif l == 0:
                    self.subs.append(_Region(self.x + w, self.y, k, h))
            for r in self.subs:
                if r.add(w, h):
                    return True
        return False


def stitch(sprites, max_size=32768):
    """Minecraft 1.20.1's Stitcher on already mip-rounded sizes. sprites: iterable of (w, h, "ns:path"). Returns (width, height), or None if it
    would not fit in max_size x max_size (the game throws StitcherException). Order: height desc, width desc, then ResourceLocation order (path, namespace)."""
    items = sorted(sprites, key=lambda t: (-t[1], -t[0], t[2].split(":", 1)[1], t[2].split(":", 1)[0]))
    sys.setrecursionlimit(10000)
    regions, sx, sy = [], 0, 0
    for w, h, _ in items:
        if any(r.add(w, h) for r in regions):
            continue
        i, j = pow2_ceil(sx), pow2_ceil(sy)
        k, l = pow2_ceil(sx + w), pow2_ceil(sy + h)
        fx, fy = k <= max_size, l <= max_size
        if not fx and not fy:
            return None
        gx, gy = fx and i != k, fy and j != l
        right = gx if (gx ^ gy) else (fx and i <= j)
        if right:
            if sy == 0:
                sy = l
            r = _Region(sx, 0, k - sx, sy)
            sx = k
        else:
            r = _Region(0, sy, sx, l - sy)
            sy = l
        r.add(w, h)
        regions.append(r)
    return pow2_ceil(sx), pow2_ceil(sy)


def sprites_of(win, mip=4):
    """Stitcher input: every winning sprite plus the 16x16 missing-texture sprite that Minecraft adds to every atlas."""
    q = 1 << mip
    miss = ((16 + q - 1) // q) * q
    return [(v[0], v[1], sid) for sid, (i, v) in win.items()] + [(miss, miss, "minecraft:missingno")]


def validate_log(srcs, log_path, base_mip):
    """Re-stitch every atlas this tool can size and compare with the 'Created: WxHxM atlas' lines the game logged."""
    print(f"\nstitcher port vs the game's own log ({log_path}):")
    print(f"{'atlas':44} {'logged':>12} {'simulated':>12}  result")
    ok = bad = 0
    for line in open(log_path, encoding="utf-8", errors="replace"):
        m = re.search(r"Created: (\d+)x(\d+)x(\d+) (\S+?)\.png-atlas", line)
        if not m:
            continue
        w, h, mip, name = int(m.group(1)), int(m.group(2)), int(m.group(3)), m.group(4)
        ns, path = name.split(":", 1) if ":" in name else ("minecraft", name)
        atlas = path.split("/")[-1]
        dirs, singles, _, unsupported, perms = atlas_sources(srcs, atlas)
        if ns != "minecraft" or (not dirs and not singles) or unsupported:
            why = "no atlases/" + atlas + ".json in the resource stack" if not dirs and not singles else "atlas source type this tool does not model (e.g. unstitch)"
            print(f"{name:44} {f'{w}x{h}':>12} {'-':>12}  not sized ({why})")
            continue
        per = scan(srcs, dirs, singles, mip, perms)
        sim = stitch(sprites_of(resolve(per), mip))
        good = sim == (w, h)
        ok += good
        bad += not good
        print(f"{name:44} {f'{w}x{h}':>12} {f'{sim[0]}x{sim[1]}':>12}  {'MATCH' if good else 'DIFFERENT'}")
    print(f"{ok} atlases reproduced exactly, {bad} different")
    return ok, bad


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--instance", required=True, help="the Prism instance's minecraft folder")
    ap.add_argument("--client-jar", help="vanilla client jar (default: search the Prism libraries folder next to the instances folder)")
    ap.add_argument("--mip", type=int, help="mipmapLevels (default: options.txt, else 4)")
    ap.add_argument("--without", action="append", default=[], help="drop every source whose name contains this text (repeatable)")
    ap.add_argument("--drop-over", type=int, action="append", default=[], metavar="PX", help="what-if: leave out every sprite whose larger side is over PX (repeatable). Shows how concentrated the area is; not a recommendation")
    ap.add_argument("--sweep", action="store_true", help="leave-one-out: area freed by removing each mod/pack on its own")
    ap.add_argument("--json", help="also write the full result here")
    ap.add_argument("--max-texture-size", type=int, default=32768, help="GL texture size limit the game sees (RTX 5080: 32768; Apple Silicon: 16384)")
    ap.add_argument("--validate-log", help="a latest.log of this instance: re-stitch the other atlases and compare with what the game logged")
    a = ap.parse_args()
    mc = a.instance
    opts = read_options(mc)
    mip = a.mip if a.mip is not None else int(opts.get("mipmapLevels", 4))
    pack_order = json.loads(opts["resourcePacks"]) if "resourcePacks" in opts else []
    client = a.client_jar
    if not client:
        lib = os.path.join(mc, "..", "..", "..", "libraries", "com", "mojang", "minecraft", "1.20.1", "minecraft-1.20.1-client.jar")
        client = os.path.normpath(lib)
    srcs = load_sources(mc, client, os.path.join(mc, "mods"), os.path.join(mc, "resourcepacks"), pack_order)
    dirs, singles, filters, unsupported, perms = atlas_sources(srcs)
    per = scan(srcs, dirs, singles, mip, perms)
    excluded = {i for i, (_, n, _) in enumerate(srcs) if any(w.lower() in n.lower() for w in a.without)}
    win = resolve(per, excluded)
    total = area(win)
    print(f"instance: {mc}\nmipmapLevels: {mip}; sources: {len(srcs)} ({sum(1 for s in srcs if s[0]=='mod')} mods, {sum(1 for s in srcs if s[0]=='pack')} packs); "
          f"atlas directories: {sorted(d for d, _ in dirs)}; singles: {len(singles)}; unsized atlas source entries: {unsupported}; filters ignored: {len(filters)}")
    if excluded:
        print("excluded:", ", ".join(srcs[i][1] for i in sorted(excluded)))
    n_sprites = len(win)
    print(f"\nwinning sprites: {n_sprites:,}   total area after mip rounding: {total:,} px   ({total / (16384 * 16384):.1%} of 16384x16384)")
    mn = min_atlas(total)
    print(f"from area alone the atlas needs at least {mn[0]}x{mn[1]} (packing waste not modelled)")
    for k, v in CAPACITY.items():
        print(f"  area / {k}: {total / v:.1%}")
    sim = stitch(sprites_of(win, mip), a.max_texture_size)
    print(f"simulated stitch (Stitcher port, texture limit {a.max_texture_size}): " + (f"{sim[0]}x{sim[1]}  ({sim[0] * sim[1]:,} px, area uses {total / (sim[0] * sim[1]):.1%} of it)" if sim else "DOES NOT FIT: the game would throw StitcherException"))
    for lim in a.drop_over:
        kept = {sid: iv for sid, iv in win.items() if max(iv[1][0], iv[1][1]) <= lim}
        ar = area(kept)
        st = stitch(sprites_of(kept, mip), a.max_texture_size)
        print(f"  what-if sprites over {lim} px left out: {len(win) - len(kept):,} sprites, {total - ar:,} px ({(total - ar) / total:.1%} of the area) -> simulated " + (f"{st[0]}x{st[1]}" if st else "no fit"))
    if a.validate_log:
        validate_log(srcs, a.validate_log, mip)

    # attribution of the winning area
    by_src = {}
    for sid, (i, v) in win.items():
        d = by_src.setdefault(i, [0, 0, 0])
        d[0] += 1
        d[1] += v[0] * v[1]
        d[2] += v[4] > 0 and v[2]
    shadowed = {}
    for i, mine in enumerate(per):
        shadowed[i] = sum(1 for sid in mine if sid in win and win[sid][0] != i)
    rows = sorted(by_src.items(), key=lambda kv: -kv[1][1])
    print(f"\n{'source':58} {'kind':7} {'sprites':>8} {'area px':>13} {'share':>6} {'anim':>5} {'shadowed':>8}")
    for i, (n, ar, an) in rows:
        print(f"{srcs[i][1][:58]:58} {srcs[i][0]:7} {n:>8,} {ar:>13,} {ar / total:>6.1%} {int(an):>5} {shadowed[i]:>8}")

    # by namespace
    ns_area = {}
    for sid, (i, v) in win.items():
        ns = sid.split(":", 1)[0]
        d = ns_area.setdefault(ns, [0, 0])
        d[0] += 1
        d[1] += v[0] * v[1]
    print(f"\n{'namespace':34} {'sprites':>8} {'area px':>13} {'share':>6}")
    for ns, (n, ar) in sorted(ns_area.items(), key=lambda kv: -kv[1][1])[:25]:
        print(f"{ns[:34]:34} {n:>8,} {ar:>13,} {ar / total:>6.1%}")

    # sprite size histogram and the biggest sprites
    hist = {}
    for _, (i, v) in win.items():
        key = max(v[0], v[1])
        hist[key] = hist.get(key, 0) + 1
    print("\nlargest side (mip-rounded px) -> sprites, area")
    for k in sorted(hist):
        ar = sum(v[0] * v[1] for _, (i, v) in win.items() if max(v[0], v[1]) == k)
        print(f"  {k:>5}: {hist[k]:>7,}   {ar:>13,} px  {ar / total:>6.1%}")
    print("\n20 largest sprites by area:")
    for sid, (i, v) in sorted(win.items(), key=lambda kv: -(kv[1][1][0] * kv[1][1][1]))[:20]:
        print(f"  {v[0]}x{v[1]} {'anim ' if v[2] else '     '}{sid}   [{srcs[i][1]}]")

    result = {"mip": mip, "sources": [{"kind": k, "name": n} for k, n, _ in srcs], "excluded": sorted(srcs[i][1] for i in excluded),
              "sprites": n_sprites, "area": total, "min_atlas_from_area": list(mn), "simulated_atlas": list(sim) if sim else None, "max_texture_size": a.max_texture_size,
              "by_source": [{"name": srcs[i][1], "kind": srcs[i][0], "sprites": n, "area": ar, "shadowed": shadowed[i]} for i, (n, ar, an) in rows],
              "by_namespace": [{"namespace": ns, "sprites": n, "area": ar} for ns, (n, ar) in sorted(ns_area.items(), key=lambda kv: -kv[1][1])]}

    if a.sweep:
        print("\nleave-one-out (each source removed on its own, overrides re-resolved):")
        print(f"{'source':58} {'kind':7} {'area freed':>13} {'freed':>6}  needs at least   simulated")
        sweep, sims = [], {}
        for i in range(len(srcs)):
            if i in excluded or srcs[i][0] == "vanilla":
                continue
            ar = area(resolve(per, excluded | {i}))
            sweep.append((total - ar, i, ar))
        for freed, i, ar in sorted(sweep, reverse=True):
            if freed == 0:
                continue
            m2 = min_atlas(ar)
            st = stitch(sprites_of(resolve(per, excluded | {i}), mip), a.max_texture_size)
            sims[i] = st
            print(f"{srcs[i][1][:58]:58} {srcs[i][0]:7} {freed:>13,} {freed / total:>6.1%}  {f'{m2[0]}x{m2[1]}':>14}   {f'{st[0]}x{st[1]}' if st else 'no fit'}")
        result["sweep"] = [{"name": srcs[i][1], "kind": srcs[i][0], "freed": f, "area_after": ar, "min_atlas": list(min_atlas(ar)), "simulated": list(sims[i]) if sims.get(i) else None} for f, i, ar in sorted(sweep, reverse=True) if f]
    if a.json:
        json.dump(result, open(a.json, "w", encoding="utf-8"), indent=2)
        print("\nwrote", a.json)


if __name__ == "__main__":
    main()
