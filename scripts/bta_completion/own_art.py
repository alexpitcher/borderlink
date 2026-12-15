#!/usr/bin/env python3
"""BorderLink's original art for the British Transport Addon models and textures that exist in no BTA release (#152).

    python3 scripts/bta_completion/own_art.py             # write src/main/resources/assets/borderlink/bta_completion/
    python3 scripts/bta_completion/own_art.py --check     # regenerate in memory and compare
    python3 scripts/bta_completion/own_art.py --preview   # render every piece with scripts/preview/preview.py into build/bta-preview/

BTA's blockstates name these models and textures, but no BTA build (alpha.1 to beta.3, Forge or Fabric) or branch of its source has
them. They are drawn here from scratch (Pillow, Barlow; geometry written below), so the blocks that use them draw instead of showing
missing models. build_recipe.py picks up each file under BTA's own path (models/<path>.json, textures/<path>.png), and the client pack
serves it in the jta namespace. Nothing is copied from BTA; generic UK street-furniture forms only, no operator or brand marks.
"""
import argparse, io, json, os, sys, tempfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/borderlink/bta_completion"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
GLASS = "minecraft:block/light_blue_stained_glass"


def face(uv, tex):
    return {"uv": uv, "texture": tex}


def box(frm, to, tex, faces="nesw ud", rotation=None):
    """A cuboid with each face's UV taken from its own extent (16-unit texture space)."""
    x1, y1, z1 = frm
    x2, y2, z2 = to
    uv = {"north": [16 - x2, 16 - y2, 16 - x1, 16 - y1], "south": [x1, 16 - y2, x2, 16 - y1],
          "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1], "west": [z1, 16 - y2, z2, 16 - y1],
          "up": [x1, z1, x2, z2], "down": [x1, 16 - z2, x2, 16 - z1]}
    keys = {"n": "north", "e": "east", "s": "south", "w": "west", "u": "up", "d": "down"}
    e = {"from": frm, "to": to, "faces": {keys[k]: face([max(0, min(16, v)) for v in uv[keys[k]]], tex) for k in faces if k in keys}}
    if rotation:
        e["rotation"] = rotation
    return e


# ------------------------------------------------------------------------------------------------ models

def wall_cube():
    return {"textures": {"particle": "#all"}, "elements": [box([0, 0, 12], [16, 16, 16], "#all")]}


def wall_cube_window():
    t = "#all"
    return {"render_type": "minecraft:translucent", "textures": {"particle": "#all", "glass": GLASS},
            "elements": [box([0, 0, 12], [16, 4, 16], t), box([0, 12, 12], [16, 16, 16], t),
                         box([0, 4, 12], [4, 12, 16], t), box([12, 4, 12], [16, 12, 16], t),
                         box([4, 4, 13.5], [12, 12, 14.5], "#glass", "ns")]}


def shelter(side=None, advert=False, open_back=False, long=False):
    """A one-block UK bus-shelter bay: frame posts, roof, perch seat, glazed back, and an optional end screen or advert lightbox."""
    c, s = "#color", "#seat_color"
    els = [box([0, 15, 0], [16, 16, 16], c),                       # roof
           box([0, 14.5, 0], [16, 15, 1], c),                      # fascia
           box([0, 0, 14], [1, 15, 15], c), box([15, 0, 14], [16, 15, 15], c),   # rear posts
           box([1, 6, 12.5], [15, 7, 14], s),                     # perch seat
           box([1, 3.5, 13], [15, 4, 14], c)]                     # seat rail
    if not long:
        els += [box([0, 0, 0], [1, 15, 1], c) if side == "left" else box([15, 0, 0], [16, 15, 1], c)]
    if not open_back:
        els += [box([1, 1, 14.25], [15, 14.5, 14.75], "#glass", "ns")]
    if side:
        x1, x2 = (0, 1) if side == "left" else (15, 16)
        if advert:
            x1, x2 = (0, 2) if side == "left" else (14, 16)
            els += [box([x1, 1, 1], [x2, 14.5, 14], c, "ud"),
                    box([x1, 1, 1], [x2, 14.5, 14], "#advert", "ew"),
                    box([x1, 1, 1], [x2, 14.5, 14], c, "ns")]
        else:
            els += [box([x1 + 0.25, 1, 1], [x2 - 0.25, 14.5, 14], "#glass", "ew")]
    return {"render_type": "minecraft:translucent",
            "textures": {"particle": c, "glass": GLASS, "advert": "jta:block/borderlink_shelter_advert"},
            "elements": els}


def double_bollard():
    """Two cast street bollards on a shared base, a coloured reflective band near the top of each."""
    els = [box([2, 0, 5.5], [14, 1, 10.5], "#1")]
    for x in (3, 10):
        els += [box([x, 1, 6.5], [x + 3, 11, 9.5], "#1"), box([x, 11, 6.5], [x + 3, 13, 9.5], "#color"),
                box([x, 13, 6.5], [x + 3, 14, 9.5], "#1"), box([x + 0.5, 14, 7], [x + 2.5, 14.75, 9], "#1")]
    return {"textures": {"particle": "#1"}, "elements": els}


def crossing_barrier_base():
    """A level-crossing barrier pedestal: the cabinet the boom pivots from (BTA's renderer draws the moving boom)."""
    w, r = "jta:block/white", "jta:block/red"
    return {"textures": {"particle": w, "w": w, "r": r, "d": "jta:block/dark_gray"},
            "elements": [box([4, 0, 4], [12, 1, 12], "#d"), box([5, 1, 5], [11, 12, 11], "#w"), box([5, 8, 5], [11, 10, 11], "#r"),
                         box([4.5, 12, 4.5], [11.5, 13, 11.5], "#d"), box([7, 9, 2], [9, 11, 5], "#d")]}


def angled_blockstate(model):
    """BTA's 16-direction blockstate convention (facing plus is_22_5 / is_45; the 67.5 model carries a quarter turn)."""
    parts = []
    for i, facing in enumerate(("north", "east", "south", "west")):
        for a22, a45, suffix, extra in ((False, False, "", 0), (True, False, "_22_5", 0), (False, True, "_45", 0), (True, True, "_67_5", 90)):
            apply = {"model": model + suffix}
            y = (i * 90 + extra) % 360
            if y:
                apply.update({"y": y, "uvlock": True})
            parts.append({"when": {"facing": facing, "is_22_5": str(a22).lower(), "is_45": str(a45).lower()}, "apply": apply})
    return {"multipart": parts}


def blockstates():
    return {"crossing_barrier": angled_blockstate("jta:block/borderlink_crossing_barrier_base"),
            # drawn entirely by BTA's renderer (render shape INVISIBLE); a model keeps the game from logging missing variants
            "barrier_platform": {"variants": {"": {"model": "mtr:block/platform_hk_1"}}},
            "barrier_platform_slab": {"variants": {"": {"model": "mtr:block/platform_hk_1_slab_bottom"}}}}


def sign_on(reference, texture):
    """A sign face on BTA's own flat sign-on-post geometry, by inheritance (BTA's model draws; only the face texture is ours)."""
    return {"parent": f"jta:block/{reference}", "textures": {"3": f"jta:block/{texture}"}}


def models():
    out = {"block/parent/wall_cube": wall_cube(), "block/parent/wall_cube_window": wall_cube_window(),
           "block/bus_stop_shelter_left": shelter("left"), "block/bus_stop_shelter_right": shelter("right"),
           "block/bus_stop_shelter_left_long": shelter("left", long=True),
           "block/bus_stop_shelter_right_with_advert": shelter("right", advert=True),
           "block/bus_stop_shelter_right_with_advert_open": shelter("right", advert=True, open_back=True),
           "block/borderlink_double_bollard": double_bollard(),
           "block/british_ticket_barrier_fence": {"parent": "jta:block/british_ticket_barrier_fence_post"},
           "block/route_indicator_signal": {"parent": "jta:block/signal/banner_repeater_signal_base"},
           "block/borderlink_crossing_barrier_base": crossing_barrier_base(),
           "item/crossing_barrier": {"parent": "jta:block/borderlink_crossing_barrier_base"},
           "item/barrier_platform": {"parent": "mtr:block/platform_hk_1"},
           "item/barrier_platform_slab": {"parent": "mtr:block/platform_hk_1_slab_bottom"}}
    for colour in ("red", "white", "yellow"):
        out[f"block/black_double_bollard_{colour}"] = {"parent": "jta:block/borderlink_double_bollard",
                                                       "textures": {"1": "jta:block/black", "color": f"jta:block/{colour}"}}
    for pole in ("black", "rusty", "steel"):
        out[f"block/{pole}_trams_only"] = sign_on(f"{pole}_no_waiting", "borderlink_trams_only")
        out[f"block/{pole}_night_tube"] = sign_on(f"{pole}_no_waiting", "borderlink_night_tube")
    return out


# ------------------------------------------------------------------------------------------------ textures

def font(px):
    return ImageFont.truetype(str(FONT), px)


def trams_only():
    """UK regulatory 'trams only' plate: white tram pictogram and 'only' on a blue rectangle (generic TSRGD form, drawn here)."""
    k = 4
    im = Image.new("RGBA", (128 * k, 128 * k), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    blue, white = (0, 84, 166, 255), (255, 255, 255, 255)
    d.rounded_rectangle([14 * k, 18 * k, 114 * k, 110 * k], radius=6 * k, fill=white)
    d.rounded_rectangle([17 * k, 21 * k, 111 * k, 107 * k], radius=5 * k, fill=blue)
    # tram: body, windows, pantograph, wheels
    d.line([(64 * k, 26 * k), (52 * k, 34 * k), (76 * k, 34 * k)], fill=white, width=2 * k)
    d.rectangle([40 * k, 36 * k, 88 * k, 66 * k], fill=white)
    for x in range(44, 84, 10):
        d.rectangle([x * k, 41 * k, (x + 6) * k, 50 * k], fill=blue)
    d.ellipse([46 * k, 64 * k, 54 * k, 72 * k], fill=white)
    d.ellipse([74 * k, 64 * k, 82 * k, 72 * k], fill=white)
    d.text((64 * k, 90 * k), "only", font=font(22 * k), fill=white, anchor="mm")
    return im.resize((128, 128), Image.LANCZOS)


def night_tube():
    """A night-service information plate: crescent moon and 'Night service' on dark navy (no operator marks)."""
    k = 4
    im = Image.new("RGBA", (128 * k, 128 * k), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    navy, white, yellow = (16, 24, 64, 255), (255, 255, 255, 255), (255, 206, 0, 255)
    d.rounded_rectangle([10 * k, 22 * k, 118 * k, 106 * k], radius=6 * k, fill=white)
    d.rounded_rectangle([13 * k, 25 * k, 115 * k, 103 * k], radius=5 * k, fill=navy)
    d.ellipse([22 * k, 34 * k, 50 * k, 62 * k], fill=yellow)
    d.ellipse([30 * k, 30 * k, 56 * k, 56 * k], fill=navy)
    d.text((80 * k, 46 * k), "Night", font=font(20 * k), fill=white, anchor="mm")
    d.text((64 * k, 82 * k), "service", font=font(20 * k), fill=white, anchor="mm")
    return im.resize((128, 128), Image.LANCZOS)


def shelter_advert():
    """Shelter lightbox: a back-lit panel with a plain travel poster (sky, hills, a train on a viaduct)."""
    im = Image.new("RGBA", (16, 16), (235, 238, 240, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([1, 1, 14, 9], fill=(120, 180, 225, 255))
    d.polygon([(1, 9), (5, 5), (9, 8), (12, 5), (14, 7), (14, 9)], fill=(70, 140, 80, 255))
    d.rectangle([1, 10, 14, 14], fill=(30, 60, 110, 255))
    d.line([(3, 12), (12, 12)], fill=(255, 255, 255, 255))
    d.rectangle([0, 0, 15, 0], fill=(90, 94, 98, 255)); d.rectangle([0, 15, 15, 15], fill=(90, 94, 98, 255))
    return im


def wall_pole():
    """Painted steel for wall-mounted sign brackets."""
    im = Image.new("RGBA", (16, 16), (112, 116, 120, 255))
    d = ImageDraw.Draw(im)
    for y in range(0, 16, 4):
        d.line([(0, y), (15, y)], fill=(124, 128, 132, 255))
    return im


def amber_flasher_off():
    """An unlit amber warning lamp: dark amber lens in a black hood."""
    im = Image.new("RGBA", (16, 16), (20, 20, 20, 255))
    d = ImageDraw.Draw(im)
    d.ellipse([1, 1, 14, 14], fill=(92, 58, 8, 255))
    d.ellipse([4, 3, 8, 7], fill=(128, 86, 20, 255))
    return im


def fuel_pump_screen():
    """A fuel dispenser's price display: amber segment digits on black (32x32 like the pump model expects)."""
    im = Image.new("RGBA", (32, 32), (14, 16, 18, 255))
    d = ImageDraw.Draw(im)
    f = font(7)
    for i, row in enumerate(("00.00", "0.000", "142.9")):
        d.text((2, 2 + i * 10), row, font=f, fill=(255, 170, 30, 255))
    return im


def pump_info():
    """The fuel dispenser's body panel: white enamel with a grey band, grade label and nozzle bay."""
    im = Image.new("RGBA", (32, 32), (236, 238, 240, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 31, 5], fill=(70, 74, 80, 255))
    d.rectangle([3, 9, 28, 14], fill=(30, 120, 60, 255))
    d.text((16, 12), "UNLEADED", font=font(5), fill=(255, 255, 255, 255), anchor="mm")
    d.rectangle([6, 18, 25, 29], fill=(60, 64, 70, 255))
    d.rectangle([9, 20, 12, 28], fill=(20, 20, 20, 255)); d.rectangle([19, 20, 22, 28], fill=(20, 20, 20, 255))
    return im


def premium_fuel_band():
    """The forecourt price-sign's lower panel (BTA names it shell_vpower): a neutral 'Premium' grade band, no brand marks."""
    k = 8
    im = Image.new("RGBA", (16 * k, 16 * k), (40, 44, 50, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 16 * k - 1, 2 * k], fill=(200, 30, 40, 255))
    d.text((8 * k, 7 * k), "PREMIUM", font=font(int(2.6 * k)), fill=(255, 255, 255, 255), anchor="mm")
    d.text((8 * k, 12 * k), "151.9", font=font(int(3.4 * k)), fill=(255, 196, 40, 255), anchor="mm")
    return im


def textures():
    sys.path.insert(0, str(ROOT / "scripts" / "bta_fixes"))
    import build_pack as fixes   # the same original art the borderlink-bta-fixes pack carries, so the completion needs no extra pack
    return {"block/way_out_left": fixes.way_out("left"), "block/way_out_right": fixes.way_out("right"),
            "block/underground_platform_end": fixes.platform_end(), "block/stop": fixes.stop_sign(),
            "block/borderlink_trams_only": trams_only(), "block/borderlink_night_tube": night_tube(),
            "block/borderlink_shelter_advert": shelter_advert(), "block/wall_pole": wall_pole(),
            "block/amber_flasher_off": amber_flasher_off(), "block/fuel_pump_screen": fuel_pump_screen(),
            "block/pump_info": pump_info(), "block/shell_vpower": premium_fuel_band()}


# ------------------------------------------------------------------------------------------------ output

def files():
    out = {}
    for k, v in models().items():
        out[f"models/{k}.json"] = (json.dumps(v, indent=1) + "\n").encode()
    for k, v in blockstates().items():
        out[f"blockstates/{k}.json"] = (json.dumps(v, indent=1) + "\n").encode()
    for k, im in textures().items():
        b = io.BytesIO()
        im.save(b, "PNG", optimize=True)
        out[f"textures/{k}.png"] = b.getvalue()
    return out


def preview():
    """Render each original model with stand-in solid colours for the jta textures it inherits (BTA's art is not in this repo)."""
    sys.path.insert(0, str(ROOT / "scripts" / "preview"))
    import preview as pv
    dest = ROOT / "build" / "bta-preview"
    dest.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        res = Path(tmp)
        stand = {"black": (28, 28, 30), "gray": (120, 124, 128), "red": (190, 30, 36), "white": (235, 235, 235), "yellow": (240, 200, 20),
                 "black_pole": (28, 28, 30), "rusty_pole": (120, 70, 40), "steel_pole": (150, 155, 160)}
        (res / "textures/block").mkdir(parents=True)
        for n, c in stand.items():
            Image.new("RGBA", (16, 16), c + (255,)).save(res / f"textures/block/{n}.png")
        Image.new("RGBA", (16, 16), (40, 50, 60, 255)).save(res / "textures/block/english_bricks.png")
        for k, im in textures().items():
            (res / f"textures/{k}.png").parent.mkdir(parents=True, exist_ok=True)
            im.save(res / f"textures/{k}.png")
        Image.new("RGBA", (16, 16), (150, 200, 230, 110)).save(res / "textures/block/glass.png")
        sign = {"textures": {"1": "#color_pole"}, "elements": [box([7.5, 0, 7.5], [8.5, 16, 8.5], "#1"),
                {"from": [0, 0, 7.4], "to": [16, 16, 7.4], "faces": {"north": face([0, 0, 16, 16], "#3"), "south": face([0, 0, 16, 16], "#3")}}]}
        shown = dict(models())
        for pole in ("black", "rusty", "steel"):
            shown[f"block/{pole}_no_waiting"] = {**sign, "textures": {"1": f"block/{pole}_pole"}}
        shown["block/preview_shelter_red"] = {"parent": "block/bus_stop_shelter_right_with_advert", "textures": {"color": "block/gray", "seat_color": "block/red"}}
        shown["block/preview_shelter_left"] = {"parent": "block/bus_stop_shelter_left", "textures": {"color": "block/black", "seat_color": "block/yellow"}}
        shown["block/preview_window_wall"] = {"parent": "block/parent/wall_cube_window", "textures": {"all": "block/english_bricks"}}
        for k, v in shown.items():
            s = json.dumps(v).replace("jta:", "borderlink:").replace(GLASS, "borderlink:block/glass")
            (res / f"models/{k}.json").parent.mkdir(parents=True, exist_ok=True)
            (res / f"models/{k}.json").write_text(s)
        pv.RES = str(res)
        for name in ("preview_shelter_red", "preview_shelter_left", "preview_window_wall", "black_double_bollard_red",
                     "steel_trams_only", "black_night_tube"):
            sys.argv = ["preview.py", f"block/{name}", "--views", "iso_nw,iso_se,front", "--out", str(dest / f"{name}.png"), "--size", "300"]
            pv.main()
    print("previews in", dest)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--preview", action="store_true")
    a = ap.parse_args()
    if a.preview:
        preview()
        sys.exit()
    fs = files()
    if a.check:
        bad = [k for k, v in fs.items() if not (OUT / k).exists() or (OUT / k).read_bytes() != v]
        if bad:
            sys.exit(f"stale BTA completion art: {bad[:5]}; rerun scripts/bta_completion/own_art.py")
        print(f"{len(fs)} BTA completion art files match")
    else:
        for k, v in fs.items():
            (OUT / k).parent.mkdir(parents=True, exist_ok=True)
            (OUT / k).write_bytes(v)
        print(f"wrote {len(fs)} files to {OUT.relative_to(ROOT)}")
