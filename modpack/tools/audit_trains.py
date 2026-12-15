#!/usr/bin/env python3
"""Static audit of the MTR rolling-stock catalogue in the pinned mods (#149).

Reads every `assets/*/mtr_custom_resources.json` in the jars listed in modpack/third-party.json (cached and SHA-1 verified by
audit_assets.py, under build/audit-cache) and reports, per pack, how many vehicle entries

  - have no `description`,
  - have no `iso_3166:XX` tag (MTR's own region tag),
  - have a visible `name` that says no country/region (heuristic keyword table below; it is a lower bound on what a person would
    recognise, not proof that a name is wrong), and
  - carry an `iso_3166` tag that contradicts a region the name states.

It never launches Minecraft and never modifies a jar. Each entry is one car or variant (cab, trailer, livery), not one train.

Usage:
  python3 modpack/tools/audit_assets.py            # fills the cache
  python3 modpack/tools/audit_trains.py
  python3 modpack/tools/audit_trains.py --details 10
  python3 modpack/tools/audit_trains.py --json build/trains.json
"""
import argparse
import json
import re
import sys
import zipfile
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from audit_assets import CACHE, ROOT, fetch  # noqa: E402

# Unambiguous words only. A name that matches none is reported as "no region in the name".
REGIONS = {
    "GB": ["united kingdom", "britain", "british", "england", "london", "scotland", "wales", "uk"],
    "HK": ["hong kong"],
    "US": ["united states", "new york", "usa", "american", "chicago", "boston"],
    "JP": ["japan", "tokyo", "osaka", "shinkansen"],
    "FR": ["france", "french", "paris", "tgv", "ratp", "sncf", "idfm", "ouigo", "thalys"],
    "DE": ["germany", "german", "berlin", "munich"],
    "ES": ["spain", "spanish", "renfe", "rodalies", "madrid", "barcelona"],
    "RU": ["russia", "russian", "soviet", "ussr", "moscow"],
    "CN": ["china", "chinese", "beijing", "shanghai", "tianjin", "guangzhou", "shenzhen"],
    "SG": ["singapore"],
    "TW": ["taiwan", "taipei"],
    "KR": ["korea", "seoul"],
    "AU": ["australia", "sydney", "melbourne"],
    "IT": ["italy", "italian", "rome", "milan"],
    "CH": ["switzerland", "swiss"],
}


def regions_in(text):
    low = text.lower()
    return {code for code, words in REGIONS.items() if any(re.search(r"\b" + re.escape(w) + r"\b", low) for w in words)}


def iso_of(tags):
    return {t.split(":", 1)[1].upper() for t in tags or [] if t.lower().startswith("iso_3166:")}


def vehicles(jar):
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if n.startswith("assets/") and n.endswith("/mtr_custom_resources.json") and n.count("/") == 2:
                try:
                    data = json.loads(z.read(n).decode("utf-8-sig"))
                except ValueError:
                    continue
                for v in data.get("vehicles", []):
                    yield n.split("/")[1], v


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--details", type=int, default=0, help="list up to N example entries per finding")
    ap.add_argument("--json", help="write per-entry findings to this file")
    args = ap.parse_args()

    manifest = json.loads((ROOT / "modpack" / "third-party.json").read_text())
    rows, ids, per_entry = [], Counter(), []
    for e in (e for e in manifest if e["path"].startswith("mods/")):
        jar = fetch(e) if not (CACHE / Path(e["path"]).name).exists() else CACHE / Path(e["path"]).name
        entries = list(vehicles(jar))
        if not entries:
            continue
        stat = Counter()
        examples = {"no_desc": [], "no_iso": [], "no_region": [], "conflict": []}
        for _, v in entries:
            ids[v["id"]] += 1
            name = v.get("name", "")
            named, iso = regions_in(name), iso_of(v.get("tags"))
            flags = []
            if not (v.get("description") or "").strip():
                flags.append("no_desc")
            if not iso:
                flags.append("no_iso")
            if not named and not iso:
                flags.append("no_region")
            if named and iso and not (named & iso):
                flags.append("conflict")
            for f in flags:
                stat[f] += 1
                examples[f].append(f"{v['id']} | {name} | {sorted(iso)}")
            per_entry.append({"pack": Path(e["path"]).name, "id": v["id"], "name": name, "iso": sorted(iso), "flags": flags})
        rows.append((Path(e["path"]).name, len(entries), stat, examples))

    total = sum(r[1] for r in rows)
    print(f"{'pack':58} {'entries':>7} {'no desc':>8} {'no iso':>7} {'no region':>10} {'conflict':>9}")
    for name, n, s, _ in rows:
        print(f"{name[:58]:58} {n:7} {s['no_desc']:8} {s['no_iso']:7} {s['no_region']:10} {s['conflict']:9}")
    print(f"{'TOTAL':58} {total:7} {sum(r[2]['no_desc'] for r in rows):8} {sum(r[2]['no_iso'] for r in rows):7} "
          f"{sum(r[2]['no_region'] for r in rows):10} {sum(r[2]['conflict'] for r in rows):9}")
    dup = {i: c for i, c in ids.items() if c > 1}
    print(f"ids defined more than once: {len(dup)}")
    if args.details:
        for name, _, _, ex in rows:
            for k, lst in ex.items():
                if lst:
                    print(f"\n{name} {k} ({len(lst)}):")
                    for line in lst[: args.details]:
                        print("  ", line)
    if args.json:
        Path(args.json).write_text(json.dumps(per_entry, indent=1))


if __name__ == "__main__":
    main()
