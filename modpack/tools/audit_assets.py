#!/usr/bin/env python3
"""Static audit of the pinned third-party mods for missing models, textures, tag entries and loot-table items (#27).

It reads the jars listed in modpack/third-party.json (downloaded once, SHA-1 verified, cached under build/audit-cache) and checks
resource references only. It never launches Minecraft and never modifies a jar. The checks are heuristic and say so:

  model-parent / model-texture  a model refers to a parent or texture that is in no audited jar (minecraft: is not checked)
  blockstate-model              a blockstate refers to a model that is in no audited jar
  item-model                    a lang-registered item.<ns>.<name> has no assets/<ns>/models/item/<name>.json
  block-item-model              the same for block.<ns>.<name> (some blocks legitimately have no item: treat as an upper bound)
  tag-entry                     a tag lists <ns>:<name> that the audited jars of <ns> do not define (name found in no lang key,
                                blockstate, item model or loot table of that namespace)
  loot-item                     a loot table drops <ns>:<name> that the audited jars of <ns> do not define

Usage:
  python3 modpack/tools/audit_assets.py                       # all mods (about 790 MB to download once)
  python3 modpack/tools/audit_assets.py --only trafficcraft Saro metro_deco
  python3 modpack/tools/audit_assets.py --only MTR-forge --details 20
  python3 modpack/tools/audit_assets.py --json build/audit.json
"""
import argparse
import hashlib
import json
import re
import sys
import urllib.request
import zipfile
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / "build" / "audit-cache"


def fetch(entry):
    CACHE.mkdir(parents=True, exist_ok=True)
    name = Path(entry["path"]).name
    dest = CACHE / name
    want = entry["hashes"]["sha1"]
    if dest.exists() and hashlib.sha1(dest.read_bytes()).hexdigest() == want:
        return dest
    last = None
    for url in entry["downloads"]:
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "borderlink-audit/1"})
            with urllib.request.urlopen(req, timeout=600) as r:
                data = r.read()
            if hashlib.sha1(data).hexdigest() != want:
                last = f"hash mismatch from {url}"
                continue
            dest.write_bytes(data)
            return dest
        except Exception as e:  # noqa: BLE001 - report and try the next mirror
            last = f"{url}: {e}"
    raise RuntimeError(f"cannot fetch {name}: {last}")


def split_id(ref, default_ns):
    ref = ref.strip()
    if ":" in ref:
        ns, path = ref.split(":", 1)
        return ns, path
    return default_ns, ref


def load_json(z, name):
    try:
        return json.loads(z.read(name).decode("utf-8-sig"))
    except Exception:  # noqa: BLE001 - malformed upstream JSON is itself a finding, counted by the caller
        return None


class Jar:
    def __init__(self, label, path):
        self.label = label
        self.z = zipfile.ZipFile(path)
        self.names = set(self.z.namelist())
        self.namespaces = {n.split("/")[1] for n in self.names if n.startswith(("assets/", "data/")) and n.count("/") >= 2}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--only", nargs="*", default=[], help="substrings of jar names to audit (default: every mod)")
    ap.add_argument("--details", type=int, default=0, help="list up to N example findings per jar and check")
    ap.add_argument("--json", help="write the full findings to this file")
    args = ap.parse_args()

    manifest = json.loads((ROOT / "modpack" / "third-party.json").read_text())
    entries = [e for e in manifest if e["path"].startswith("mods/")]
    # Cross-jar references (an add-on using MTR's models) need the providers indexed too, so --only audits the named jars but
    # resolves against them plus every jar already in the cache; run once without --only to fill the cache for a complete picture.
    jars = []
    for e in entries:
        name = Path(e["path"]).name
        selected = not args.only or any(s.lower() in name.lower() for s in args.only)
        if not selected and not (CACHE / name).exists():
            continue
        try:
            jars.append(Jar(name, fetch(e)))
        except RuntimeError as err:
            print("SKIP", err, file=sys.stderr)
    # The pack's own data (BorderLink ships e.g. the replaceable_plants tag) counts as a provider too.
    own = ROOT / "src" / "main" / "resources"

    models, textures, defined = set(), set(), defaultdict(set)  # defined[ns] = names that exist as something
    for j in jars:
        for n in j.names:
            parts = n.split("/")
            if len(parts) < 4:
                continue
            kind, ns, rest = parts[0], parts[1], "/".join(parts[2:])
            if kind == "assets" and rest.startswith("models/") and n.endswith(".json"):
                models.add((ns, rest[len("models/"):-5]))
                if rest.startswith("models/item/"):
                    defined[ns].add(rest[len("models/item/"):-5])
            elif kind == "assets" and rest.startswith("textures/") and n.endswith(".png"):
                textures.add((ns, rest[len("textures/"):-4]))
            elif kind == "assets" and rest.startswith("blockstates/") and n.endswith(".json"):
                defined[ns].add(rest[len("blockstates/"):-5])
            elif kind == "data" and "/loot_tables/blocks/" in n and n.endswith(".json"):
                defined[ns].add(n.rsplit("/", 1)[1][:-5])
            elif kind == "assets" and rest == "lang/en_us.json":
                data = load_json(j.z, n)
                if isinstance(data, dict):
                    for k in data:
                        m = re.match(r"^(item|block)\.([^.]+)\.(.+)$", k)
                        if m and "." not in m.group(3):
                            defined[m.group(2)].add(m.group(3))
    for p in own.rglob("*.png"):
        rel = p.relative_to(own).parts
        if rel[0] == "assets":
            textures.add((rel[1], "/".join(rel[3:])[:-4]))
    for p in own.rglob("*.json"):
        rel = p.relative_to(own).parts
        if rel[0] == "assets" and len(rel) > 3 and rel[2] == "models":
            models.add((rel[1], "/".join(rel[3:])[:-5]))
            if rel[3] == "item":
                defined[rel[1]].add("/".join(rel[4:])[:-5])

    report = {}
    for j in jars:
        if args.only and not any(s.lower() in j.label.lower() for s in args.only):
            continue
        f = defaultdict(list)
        counts = defaultdict(int)
        for n in sorted(j.names):
            parts = n.split("/")
            if len(parts) < 4 or not n.endswith(".json"):
                continue
            kind, ns, rest = parts[0], parts[1], "/".join(parts[2:])
            if kind == "assets" and rest.startswith("models/"):
                counts["models"] += 1
                data = load_json(j.z, n)
                if not isinstance(data, dict):
                    f["malformed-json"].append(n)   # Minecraft reads JSON leniently: trailing text is tolerated, so this is a hint, not an error
                    continue
                parent = data.get("parent")
                if parent:
                    pns, ppath = split_id(parent, "minecraft")
                    if pns != "minecraft" and not ppath.startswith("builtin/") and (pns, ppath) not in models:
                        f["model-parent"].append(f"{n} -> {parent}")
                for key, tex in (data.get("textures") or {}).items():
                    if isinstance(tex, str) and not tex.startswith("#"):
                        tns, tpath = split_id(tex, "minecraft")
                        if tns != "minecraft" and (tns, tpath) not in textures:
                            f["model-texture"].append(f"{n} [{key}] -> {tex}")
            elif kind == "assets" and rest.startswith("blockstates/"):
                counts["blockstates"] += 1
                data = load_json(j.z, n)
                if not isinstance(data, dict):
                    f["malformed-json"].append(n)
                    continue
                refs = []
                for v in (data.get("variants") or {}).values():
                    refs += v if isinstance(v, list) else [v]
                for part in data.get("multipart") or []:
                    a = part.get("apply")
                    refs += a if isinstance(a, list) else [a]
                for r in refs:
                    if isinstance(r, dict) and "model" in r:
                        mns, mpath = split_id(r["model"], "minecraft")
                        if mns != "minecraft" and (mns, mpath) not in models:
                            f["blockstate-model"].append(f"{n} -> {r['model']}")
            elif kind == "assets" and rest == "lang/en_us.json":
                data = load_json(j.z, n)
                if isinstance(data, dict):
                    for k in data:
                        m = re.match(r"^(item|block)\.([^.]+)\.([^.]+)$", k)
                        if m and m.group(2) == "minecraft":
                            continue   # a rename of a vanilla entry (MTR does this), not an entry of this mod
                        if m and (m.group(2), "item/" + m.group(3)) not in models:
                            f["item-model" if m.group(1) == "item" else "block-item-model"].append(f"{m.group(2)}:{m.group(3)}")
                            counts["lang-" + m.group(1) + "s"] += 0
                        if m:
                            counts["lang-" + m.group(1) + "s"] += 1
            elif kind == "data" and rest.startswith(("tags/blocks/", "tags/items/")):   # other registries cannot be judged from resources
                data = load_json(j.z, n)
                if not isinstance(data, dict):
                    continue
                counts["tags"] += 1
                for v in data.get("values", []):
                    if isinstance(v, dict) and v.get("required") is False:
                        continue   # optional entry (a mod that may be absent), not a defect
                    ref = v["id"] if isinstance(v, dict) else v
                    if ref.startswith("#"):
                        continue
                    ens, ename = split_id(ref, "minecraft")
                    if ens == "minecraft" or ens not in {x for jj in jars for x in jj.namespaces}:
                        continue
                    if ename not in defined[ens]:
                        f["tag-entry"].append(f"{n} -> {ref}")
            elif kind == "data" and rest.startswith("loot_tables/"):
                data = load_json(j.z, n)
                if not isinstance(data, dict):
                    continue
                counts["loot_tables"] += 1
                stack = [data]
                while stack:
                    o = stack.pop()
                    if isinstance(o, dict):
                        if o.get("type", "").endswith(":item") and isinstance(o.get("name"), str):
                            ens, ename = split_id(o["name"], "minecraft")
                            if ens != "minecraft" and ens in {x for jj in jars for x in jj.namespaces} and ename not in defined[ens]:
                                f["loot-item"].append(f"{n} -> {o['name']}")
                        stack.extend(o.values())
                    elif isinstance(o, list):
                        stack.extend(o)
        report[j.label] = {"counts": dict(counts), "findings": {k: sorted(set(v)) for k, v in f.items()}}

    print(f"{'jar':58} {'models':>7} {'states':>6} {'items':>5} {'item-model':>10} {'block-item':>10} {'model-ref':>9} {'tag':>4} {'loot':>4}")
    for label, r in report.items():
        c, fi = r["counts"], r["findings"]
        refs = sum(len(fi.get(k, [])) for k in ("model-parent", "model-texture", "blockstate-model"))
        print(f"{label[:58]:58} {c.get('models', 0):>7} {c.get('blockstates', 0):>6} {c.get('lang-items', 0):>5} "
              f"{len(fi.get('item-model', [])):>10} {len(fi.get('block-item-model', [])):>10} {refs:>9} {len(fi.get('tag-entry', [])):>4} {len(fi.get('loot-item', [])):>4}")
        if args.details:
            for kind, items in fi.items():
                for it in items[:args.details]:
                    print(f"    {kind}: {it}")
    if args.json:
        Path(args.json).parent.mkdir(parents=True, exist_ok=True)
        Path(args.json).write_text(json.dumps(report, indent=1, sort_keys=True))


if __name__ == "__main__":
    main()
