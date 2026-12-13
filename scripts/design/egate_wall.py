#!/usr/bin/env python3
"""Writes the blockstate of the e-gate assembly side wall (block borderlink:egate_wall). The six wall models are cut from the single
Blockbench scene assets-src/blockbench/egate_booth.bbmodel (scripts/author/booth.py) by scripts/export_assets.py; this only maps
facing/left/part onto them. Models are authored for travel towards +z (south) with the wall on the left; the blockstate turns them.
"""
import json, os

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "borderlink")
def main():
    rot = {"south": 0, "west": 90, "north": 180, "east": 270}
    variants = {}
    for facing, y in rot.items():
        for left in ("true", "false"):
            for part in ("entry", "mid", "exit"):
                v = {"model": f"borderlink:block/egate_wall_{part}_{'left' if left == 'true' else 'right'}"}
                if y: v["y"] = y
                variants[f"facing={facing},left={left},part={part}"] = v
    # the scanner piece: models authored in the reader frame (travel north, lane on the west for the right-hand wall), so a different turn table
    rot_n = {"north": 0, "east": 90, "south": 180, "west": 270}
    for facing, y in rot_n.items():
        for left in ("true", "false"):
            v = {"model": "borderlink:block/egate_wall_scan_" + ("east" if left == "true" else "west")}
            if y: v["y"] = y
            variants[f"facing={facing},left={left},part=scan"] = v
    # shared dividers: one column serving two lanes (see ItemEGateAssembly); entry/mid are symmetric and authored in the wall frame, the scanner divider in the reader frame
    for facing, y in rot.items():
        for left in ("true", "false"):
            for part, mdl in (("div_entry", "egate_wall_div_entry"), ("div_mid", "egate_wall_div_mid")):
                v = {"model": "borderlink:block/" + mdl}
                if y: v["y"] = y
                variants[f"facing={facing},left={left},part={part}"] = v
    for facing, y in rot_n.items():
        for left in ("true", "false"):
            v = {"model": "borderlink:block/egate_wall_div_scan"}
            if y: v["y"] = y
            variants[f"facing={facing},left={left},part=div_scan"] = v
    with open(os.path.join(RES, "blockstates", "egate_wall.json"), "w") as f: json.dump({"variants": variants}, f, indent=2); f.write("\n")


if __name__ == "__main__":
    main()
