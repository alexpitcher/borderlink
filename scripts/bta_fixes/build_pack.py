#!/usr/bin/env python3
"""Generate resourcepacks/borderlink-bta-fixes: original textures for the five textures that British Transport Addon 1.0.0-beta.3
references but does not ship (found by a Core load check: magenta/black squares in game).

    python3 scripts/bta_fixes/build_pack.py           # write the pack
    python3 scripts/bta_fixes/build_pack.py --check   # regenerate in a temporary folder and compare

The modpack enables this pack by default, because the addon itself is in the pack. Original art (Pillow, Barlow); no addon files copied.
"""
import argparse, json, sys, tempfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacks" / "borderlink-bta-fixes"
FONT = ROOT / "assets-src" / "fonts" / "Barlow-SemiBold.ttf"


def way_out(direction):
    """A London-style 'Way out' panel: black lettering and arrow on yellow."""
    k = 4
    im = Image.new("RGBA", (64 * k, 16 * k), (255, 210, 0, 255))
    d = ImageDraw.Draw(im)
    f = ImageFont.truetype(str(FONT), 11 * k)
    text_x = 20 * k if direction == "left" else 4 * k
    d.text((text_x, 8 * k), "Way out", font=f, fill=(0, 0, 0, 255), anchor="lm")
    y, ax = 8 * k, (9 * k if direction == "left" else 55 * k)
    s = -1 if direction == "left" else 1
    d.line([(ax - 6 * k * s, y), (ax + 6 * k * s, y)], fill=(0, 0, 0, 255), width=2 * k)
    d.polygon([(ax + 7 * k * s, y), (ax + 2 * k * s, y - 4 * k), (ax + 2 * k * s, y + 4 * k)], fill=(0, 0, 0, 255))
    return im.resize((64, 16), Image.LANCZOS)


def platform_end():
    """Painted steel for the platform-end gate (the model samples its upper-left region)."""
    im = Image.new("RGBA", (16, 16), (86, 92, 98, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 0], fill=(120, 126, 132, 255))
    d.rectangle([0, 15, 15, 15], fill=(60, 64, 68, 255))
    return im


def stop_sign():
    """A railway hand-held stop disc: white-rimmed red disc with STOP, on opaque black (the addon draws this block solid, so
    transparent corners would show as noise)."""
    k = 8
    im = Image.new("RGBA", (16 * k, 16 * k), (16, 16, 18, 255))
    d = ImageDraw.Draw(im)
    d.ellipse([k // 2, k // 2, 16 * k - k // 2, 16 * k - k // 2], fill=(255, 255, 255, 255))
    d.ellipse([int(1.6 * k), int(1.6 * k), int(14.4 * k), int(14.4 * k)], fill=(200, 16, 46, 255))
    d.text((8 * k, 8 * k), "STOP", font=ImageFont.truetype(str(FONT), int(4.2 * k)), fill=(255, 255, 255, 255), anchor="mm")
    return im.resize((16, 16), Image.LANCZOS)


def black_concrete():
    im = Image.new("RGBA", (16, 16), (27, 27, 30, 255))
    px = im.load()
    for y in range(16):
        for x in range(16):
            if (x * 7 + y * 13) % 11 == 0:
                px[x, y] = (34, 34, 37, 255)
    return im


TEXTURES = {
    "assets/jta/textures/block/way_out_left.png": lambda: way_out("left"),
    "assets/jta/textures/block/way_out_right.png": lambda: way_out("right"),
    "assets/jta/textures/block/underground_platform_end.png": platform_end,
    "assets/jta/textures/block/stop.png": stop_sign,
    "assets/europeanrail/textures/block/black_concrete.png": black_concrete,
}


def generate(out):
    for rel, make in TEXTURES.items():
        p = out / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        make().save(p)
    meta = {"pack": {"pack_format": 15, "description": "BorderLink: missing textures for British Transport Addon"}}
    (out / "pack.mcmeta").write_text(json.dumps(meta, indent=2) + "\n")


def check():
    with tempfile.TemporaryDirectory() as tmp:
        exp = Path(tmp)
        generate(exp)
        bad = []
        for p in sorted(exp.rglob("*")):
            if p.is_dir():
                continue
            rel = p.relative_to(exp); have = PACK / rel
            if not have.exists():
                bad.append(str(rel)); continue
            if p.suffix == ".png":
                with Image.open(p) as a, Image.open(have) as b:
                    if a.convert("RGBA").tobytes() != b.convert("RGBA").tobytes(): bad.append(str(rel))
            elif p.read_bytes() != have.read_bytes():
                bad.append(str(rel))
        extra = {str(p.relative_to(PACK)) for p in PACK.rglob("*") if p.is_file()} - {str(p.relative_to(exp)) for p in exp.rglob("*") if p.is_file()}
        if bad or extra:
            sys.exit("borderlink-bta-fixes differs from its generator: " + ", ".join(bad + sorted(extra)))
    print(f"Verified {len(TEXTURES)} textures in {PACK}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    check() if a.check else (generate(PACK), print(f"wrote {PACK}"))
