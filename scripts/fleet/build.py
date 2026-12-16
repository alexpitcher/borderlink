#!/usr/bin/env python3
"""Build resourcepacks/borderlink-fleet: BorderLink's original MTR 4 trains.

    python3 scripts/fleet/build.py            # write the pack
    python3 scripts/fleet/build.py --check    # regenerate in a temporary folder and compare with the committed pack (CI)

Each train's generator writes its own models and textures and returns its MTR vehicle entries; this script writes them into one
mtr_custom_resources.json. Design previews: `scripts/fleet/e320.py --preview`, `scripts/fleet/civity.py --preview --cls 196|197`.
"""
import argparse, json, shutil, sys, tempfile
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import civity
import e320
import hs2
import tram

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacks/borderlink-fleet"
DESCRIPTION = "BorderLink original fleet for MTR 4: Eurostar e320, Class 196, Class 197 and the Nottingham Citadis tram and the HS2 Class 895"


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2, ensure_ascii=False) + "\n").encode())


def generate(out):
    vehicles = e320.generate(out) + civity.generate(out, "196") + civity.generate(out, "197") + tram.generate(out) + hs2.generate(out)
    write_json(out / "assets/mtr/mtr_custom_resources.json", {"vehicles": vehicles})
    write_json(out / "pack.mcmeta", {"pack": {"pack_format": 15, "description": DESCRIPTION}})
    return vehicles


def check(out):
    def listing(folder):
        return {p.relative_to(folder) for p in folder.rglob("*") if p.is_file()}
    with tempfile.TemporaryDirectory() as tmp:
        exp = Path(tmp)
        generate(exp)
        changed = listing(exp) ^ listing(out)
        for path in listing(exp) - changed:
            if path.suffix == ".png":   # compare pixels: PNG bytes differ between platforms' zlib builds
                with Image.open(exp / path) as a, Image.open(out / path) as b:
                    if a.size != b.size or a.convert("RGBA").tobytes() != b.convert("RGBA").tobytes():
                        changed.add(path)
            elif (exp / path).read_bytes() != (out / path).read_bytes():
                changed.add(path)
        if changed:
            raise SystemExit("fleet pack differs from source: " + ", ".join(map(str, sorted(changed))))
    print(f"Verified the fleet pack in {out}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    if a.check:
        check(PACK)
    else:
        shutil.rmtree(PACK, ignore_errors=True)
        for v in generate(PACK):
            print(v["id"], v["length"], v["bogie1Position"], v["bogie2Position"])
