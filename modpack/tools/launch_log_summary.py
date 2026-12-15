#!/usr/bin/env python3
"""Group the WARN/ERROR lines of a Minecraft/Forge client log by the mod or pack that owns them (#27).

Reads a latest.log produced by modpack/tools/launch/ (or any Forge 1.20.1 client log) and prints, per owner, how many
warnings and errors it caused, then lists the data-reload errors (tags, loot tables) in full. It only reads a log; it never
launches the game. The owner is a heuristic keyed on the namespace or text in the message, so an "other" row is not proof
that nobody owns it.

Usage:
  python3 modpack/tools/launch_log_summary.py latest.log [--top 6]
"""
import argparse
import collections
import re

LINE = re.compile(r"\[[\d:]+\] \[([^/\]]+)/(WARN|ERROR)\]: (.*)")
OWNERS = (
    ("Correcting", "first-run config files rewritten"),
    ("Incorrect key", "first-run config files rewritten"),
    ("jta:", "British Transport Addon (jta)"),
    ("londonunderground:", "MTR London Underground Addon"),
    ("mtrfranceaddon", "MTR France Addon"),
    ("saros_road_signs_mod", "Saro's Road Signs"),
    ("trafficcraft", "TrafficCraft"),
    ("metro_deco", "Metro Deco"),
    ("renfe:", "MTR Renfe Addon"),
    ("tjmetro", "Tianjin Metro"),
    ("[JCM]", "JCM presets from resource packs"),
    ("duplicated id", "MTR ids duplicated across resource packs"),
    ("Invalid path in datapack", "stray files inside MTR resource packs"),
    ("DS_Store", "stray files inside resource packs"),
    ("does not exist, cannot add it to event", "MTR sound files a pack lists but does not ship"),
    ("is missing mods.toml file", "Forge library jars (launcher, harmless)"),
    ("uses unexpected schema", "Forge library jars (launcher, harmless)"),
    ("borderlink:", "BorderLink"),
)
BORDERLINK_PACK = re.compile(r"borderlink-(announcements|bta-fixes|menu|mtr-signs|pids|railway|station-ads|totems)")
DATA_ERRORS = re.compile(r"Couldn't load tag|Couldn't parse element|Parsing error loading")


def owner(msg):
    if BORDERLINK_PACK.search(msg):
        return "BorderLink"
    for key, name in OWNERS:
        if key in msg:
            return name
    return "other"


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("log")
    ap.add_argument("--top", type=int, default=6, help="example lines shown per owner")
    args = ap.parse_args()
    rows = []
    with open(args.log, encoding="utf-8", errors="replace") as fh:
        lines = fh.read().splitlines()
    for i, raw in enumerate(lines):
        m = LINE.match(raw)
        if m:
            rows.append((i, m.group(2), m.group(3)))
    by = collections.defaultdict(list)
    for r in rows:
        by[owner(r[2])].append(r)
    print(f"{len(rows)} WARN/ERROR lines ({sum(1 for r in rows if r[1] == 'ERROR')} errors)\n")
    for name, items in sorted(by.items(), key=lambda kv: -len(kv[1])):
        err = sum(1 for r in items if r[1] == "ERROR")
        print(f"{len(items):6}  {name}  ({err} errors)")
        shown = set()
        for _, _, msg in items:
            key = re.sub(r"\d+", "N", re.sub(r"'[^']*'", "'X'", msg))[:60]
            if key not in shown and len(shown) < args.top:
                shown.add(key)
                print(f"          e.g. {msg[:170]}")
    print("\nData-reload errors (tags and loot tables; they appear only once a world is loaded):")
    for i, level, msg in rows:
        if DATA_ERRORS.search(msg):
            print(f"  {msg[:200]}")
            if "Couldn't parse element" in msg:
                for nxt in lines[i + 1:i + 6]:
                    if "Exception" in nxt and not nxt.startswith("\tat"):
                        print(f"      {nxt[:200]}")
                        break


if __name__ == "__main__":
    main()
