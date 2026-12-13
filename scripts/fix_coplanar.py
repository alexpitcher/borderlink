#!/usr/bin/env python3
"""Removes z-fighting from the Blockbench sources.

Two cuboids that put a face on (or within 0.05 px of) the same plane, facing the same way, over an overlapping area are drawn at the same depth, so the GPU
alternates between them as the camera moves (visible flicker on pillars and frames). This tool finds those pairs (also near-coplanar ones) per runtime model
(using the `borderlink.outputs` include patterns, as the exporter does) and pushes the smaller cuboid's face to EPS (0.05 px,
about 1/320 of a block: invisible, but enough for the depth buffer). Rotated elements are skipped. Idempotent.

    python3 scripts/fix_coplanar.py            # fix assets-src/blockbench/*.bbmodel in place
    python3 scripts/fix_coplanar.py --check    # exit 1 if any coplanar overlap remains (no writes)

Then run `python3 scripts/export_assets.py` to regenerate the runtime models. `AssetValidationTest` also fails on any overlap.
"""
import fnmatch, glob, itertools, json, os, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
EPS = 0.05   # px; 1/320 of a block, enough for a 24-bit depth buffer out to ~60 blocks
TOL = EPS - 0.001
DIRS = {"west": (0, -1), "east": (0, 1), "down": (1, -1), "up": (1, 1), "north": (2, -1), "south": (2, 1)}


def plane(e, f):
    a, s = DIRS[f]
    return (e["to"] if s > 0 else e["from"])[a]


def rect(e, f):
    a, _ = DIRS[f]
    return [(e["from"][i], e["to"][i]) for i in range(3) if i != a]


def overlap(r1, r2):
    w = min(r1[0][1], r2[0][1]) - max(r1[0][0], r2[0][0])
    h = min(r1[1][1], r2[1][1]) - max(r1[1][0], r2[1][0])
    return max(w, 0) * max(h, 0)


def volume(e):
    return (e["to"][0] - e["from"][0]) * (e["to"][1] - e["from"][1]) * (e["to"][2] - e["from"][2])


def has_face(e, f):
    face = e.get("faces", {}).get(f)
    return face is not None and face.get("texture") is not None


def conflicts(els):
    out = []
    for a, b in itertools.combinations(els, 2):
        if a.get("rotation") not in (None, [0, 0, 0]) or b.get("rotation") not in (None, [0, 0, 0]):
            continue
        for f in DIRS:
            if has_face(a, f) and has_face(b, f) and abs(plane(a, f) - plane(b, f)) < TOL and overlap(rect(a, f), rect(b, f)) > 0.001:
                out.append((a, b, f))
    return out


def groups(doc):
    """Element sets that are drawn together: each runtime model, plus every overlay model (gate indicators, leaves) on top of the housing."""
    outs = doc.get("borderlink", {}).get("outputs", {})
    def pick(spec):
        pats = spec.get("include", [])
        return [e for e in doc["elements"] if any(fnmatch.fnmatch(e.get("name", ""), p) for p in pats)]
    for out, spec in outs.items():
        yield out, pick(spec)
        if out.startswith(("gate_indicator", "gate_leaf")) and "gate_door" in outs:
            seen = {id(e) for e in pick(outs["gate_door"])}
            yield out + "+gate_door", pick(outs["gate_door"]) + [e for e in pick(spec) if id(e) not in seen]


def main():
    check = "--check" in sys.argv
    bad = 0
    only = [a for a in sys.argv[1:] if not a.startswith("--")]    # optional: bbmodel file names to restrict to (e.g. reader.bbmodel)
    for path in sorted(glob.glob(os.path.join(ROOT, "assets-src", "blockbench", "*.bbmodel"))):
        if only and os.path.basename(path) not in only:
            continue
        doc = json.load(open(path))
        changed = 0
        for out, els in groups(doc):
            for _ in range(40):
                cs = conflicts(els)
                if not cs:
                    break
                if check:
                    bad += len(cs)
                    break
                a, b, f = cs[0]
                small, big = (a, b) if volume(a) <= volume(b) else (b, a)
                ax, s = DIRS[f]
                target = round(plane(big, f) + s * EPS, 3)   # the smaller cuboid's face ends up EPS in front of the bigger one's
                if s > 0:
                    small["to"][ax] = target
                else:
                    small["from"][ax] = target
                changed += 1
            else:
                raise SystemExit(f"{path}: {out} did not converge")
        if changed and not check:
            with open(path, "w") as fh:
                json.dump(doc, fh, indent=1)
                fh.write("\n")
            print(f"{os.path.basename(path)}: {changed} faces pushed out by {EPS}")
    if check and bad:
        print(f"{bad} coplanar same-direction overlaps remain")
        sys.exit(1)


if __name__ == "__main__":
    main()
