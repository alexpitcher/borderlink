"""The e-gate BOOTH: one editable Blockbench scene holding every visible part of the integrated checkpoint booth, cut into the runtime
models (door piers, glass leaves, status lenses, side-wall pieces and the touchscreen console) that share ONE texture sheet and one
material language: brushed steel, graphite, near-clear glass, a cyan status line.

Design intent (docs/design/multiblock-egate.md): the lane reads as one manufactured bank of equipment.
  * a continuous graphite plinth (y 0..5) runs through door piers, side walls and the console, with one cyan status line at y 2.3..2.9;
  * thin frameless glass (0.3 px, ~12 % opaque) between a slim steel lip and a slim steel rail, no heavy window frame;
  * the door piers and the wall end pieces share one 24 px high graphite cap; the wall rail meets the cap's lower edge, so the rail
    line continues into the pier instead of stopping against a separate box;
  * the status lens is a vertical slit on the pier itself (no cap lamp), drawn lit by the renderer exactly like the other gates;
  * the passport reader is the side housing's console: continuous plinth, steel body, flush scan deck, and a slim tilted touchscreen.

Frames (units 1/16 block):
  doors, console : authored for FACING=NORTH, left housing at x=0 (right = mirror), like the other gates;
  wall pieces    : authored for travel towards +z with the wall on the LEFT of the lane (lane west, inner face x=0), the blockstate turns them
                   (scripts/design/egate_wall.py writes that blockstate); the right-hand wall is the mirror image.
Run from the repository root: ``python3 -m scripts.author.booth`` (writes assets-src/blockbench/egate_booth.bbmodel only; it is NOT part
of author_assets.py because that overwrites the hand-refined gate/reader sources).
"""
import os

from .model import Model
from .sheet import Sheet, shade
from .gate import _lens

ALL = ("north", "east", "south", "west", "up", "down")

# door pier geometry mirrored in block/GateStyle.java (BOOTH)
PIER_W, PIER_Z0, PIER_Z1 = 2.0, 0.8, 15.2
HINGE = 1.0
# wall geometry mirrored in block/BlockEGateWall.java and scripts/design/egate_wall.py
WALL_T = 3.0
PLINTH_H = 5.0
CAP_Y0, CAP_Y1 = 22.8, 24.0


def paint(seed=41):
    s = Sheet("egate_booth", seed, size=256)
    k = s.tpu // 8
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("steel_dark", 12, 0, 3, 2)
    s.region("glass_edge", 15, 0, 1, 1)
    s.region("slot", 9, 2, 1, 3)
    s.region("cap_top", 10, 2, 3, 3)
    s.region("led", 13, 2, 3, 1)
    s.region("ind_open", 13, 3, 3, 3)
    s.region("ind_closed", 13, 6, 3, 3)
    s.region("ind_moving", 13, 9, 3, 3)
    s.region("ind_off", 13, 12, 3, 3)
    s.region("glass", 0, 5, 4, 5.5)
    s.region("panel", 4, 5, 5, 5)
    s.region("pad", 9, 5, 4, 2.2)
    s.region("screen", 0, 10.5, 6, 4)
    s.region("lens", 6, 10.5, 3, 1.3)
    s.region("vent", 9, 7.4, 4, 2)
    s.fill_noise("steel", (176, 181, 188), jitter=2, streak=4)
    s.gradient("steel", 5, -7)
    s.fill_noise("graphite", (40, 43, 48), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    s.fill_noise("steel_dark", (136, 141, 149), jitter=2, streak=3)
    s.fill_noise("cap_top", (150, 155, 162), jitter=2, streak=4)
    s.fill_noise("glass_edge", (150, 200, 210), jitter=3, alpha=170)
    d = s.draw()
    # slot (dark channel the leaf folds into)
    x0, y0, x1, y1 = s.box("slot")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(8, 9, 11, 255))
    d.line([x0, y0, x0, y1 - 1], fill=(60, 64, 70, 255), width=k)
    # status line: a single cyan LED strip
    x0, y0, x1, y1 = s.box("led")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(88, 214, 232, 255))
    d.line([x0, y0, x1 - 1, y0], fill=(176, 246, 255, 255))
    # glass: near transparent. One faint diagonal sheen and a clear hairline edge, nothing else (no frost band, no frit)
    gx0, gy0, gx1, gy1 = s.box("glass")
    w, h = gx1 - gx0, gy1 - gy0
    px = s.img.load()
    for y in range(h):
        for x in range(w):
            a = 22 + int(8 * y / h)
            r, g, b = 198, 228, 236
            diag = (x * 2 + y) % (64 * k)
            if diag < 3 * k:
                a += 26
                r, g, b = 240, 250, 252
            px[gx0 + x, gy0 + y] = (r, g, b, a)
    d.rectangle([gx0, gy0, gx0 + k - 1, gy1 - 1], fill=(224, 244, 248, 96))
    d.rectangle([gx1 - k, gy0, gx1 - 1, gy1 - 1], fill=(224, 244, 248, 96))
    # housing panel: brushed steel with a single seam
    s.fill_noise("panel", (172, 177, 184), jitter=2, streak=4)
    x0, y0, x1, y1 = s.box("panel")
    d.line([x0 + 3 * k, y0 + (y1 - y0) // 2, x1 - 1 - 3 * k, y0 + (y1 - y0) // 2], fill=(92, 96, 102, 255))
    d.line([x0 + 3 * k, y0 + (y1 - y0) // 2 + 1, x1 - 1 - 3 * k, y0 + (y1 - y0) // 2 + 1], fill=(206, 211, 217, 255))
    # scan pad (flush glass slab with contactless waves)
    x0, y0, x1, y1 = s.box("pad")
    s.fill_noise("pad", (28, 31, 36), jitter=1)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(70, 76, 84, 255))
    d.rectangle([x0 + 2, y0 + 2, x1 - 3, y1 - 3], outline=(38, 96, 112, 255))
    cx, cy = x0 + (x1 - x0) // 4, (y0 + y1) // 2
    for r, a in ((7, 255), (13, 210), (19, 160)):
        d.arc([cx - r, cy - r, cx + r, cy + r], -50, 50, fill=(70, 190, 215, a), width=2)
    d.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(70, 190, 215, 255))
    px0, py0 = cx + (x1 - x0) // 3, cy - 12
    d.rectangle([px0, py0, px0 + 15, py0 + 22], outline=(190, 200, 208, 255), width=2)
    d.ellipse([px0 + 3, py0 + 4, px0 + 12, py0 + 13], outline=(190, 200, 208, 255))
    # touchscreen glass: near-black blue with a faint reflection (the live content is drawn by the client renderer)
    x0, y0, x1, y1 = s.box("screen")
    for y in range(y0, y1):
        for x in range(x0, x1):
            lum = 9 + (y - y0) // 8
            diag = ((x - x0) - 2 * (y - y0)) % 110
            if diag < 6:
                lum += 8
            px[x, y] = (lum - 2, lum, lum + 8, 255)
    # camera lens
    x0, y0, x1, y1 = s.box("lens")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(14, 15, 18, 255))
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    d.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=(40, 44, 52, 255))
    d.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(8, 14, 36, 255))
    d.point([cx - 2, cy - 2], fill=(235, 240, 255, 255))
    # vent
    s.fill_noise("vent", (40, 43, 48), jitter=1)
    x0, y0, x1, y1 = s.box("vent")
    for i in range(0, x1 - x0 - 4, 5):
        d.rectangle([x0 + 3 + i, y0 + 3, x0 + 4 + i, y1 - 4], fill=(10, 11, 13, 255))
    # lit lenses: tall slits (reuse the gate's symbols)
    _lens(s, d, "ind_off", (22, 24, 28), None, "off", k)
    _lens(s, d, "ind_open", (8, 40, 20), (70, 235, 120), "arrow_down", k)
    _lens(s, d, "ind_closed", (46, 8, 8), (250, 70, 70), "cross", k)
    _lens(s, d, "ind_moving", (50, 36, 6), (255, 190, 50), "chevrons", k)
    return s


def _mirror(mirror, x0, x1):
    return (16 - x1, 16 - x0) if mirror else (x0, x1)


def model():
    s = paint()
    m = Model("egate_booth", s)
    m.options["note"] = ("Integrated e-gate booth: door piers, leaves, status lenses, side-wall pieces and the touchscreen console from ONE scene "
                         "and ONE texture. Outputs are listed below; leaves/indicators/screen content are drawn by the client renderer.")
    hide = {f: None for f in ALL}

    # =============================================================================================== door piers (FACING=NORTH)
    def pier(prefix, mirror):
        def b(name, x0, x1, y0, y1, z0, z1, region="steel", faces=None):
            a, c = _mirror(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        inner = "west" if mirror else "east"
        outer = "east" if mirror else "west"
        b("plinth", 0, PIER_W, 0, PLINTH_H, 0, 16, "graphite", {outer: None})
        b("body", 0, PIER_W, PLINTH_H, CAP_Y0, PIER_Z0, PIER_Z1, "steel", {inner: "panel", outer: None})
        slot = dict(hide)
        slot[inner] = "slot"
        a, c = _mirror(mirror, PIER_W - 0.02, PIER_W)
        m.box(f"{prefix}/slot", (a, 3.5, 7.4), (c, 21.4, 8.6), "slot", slot)
        b("cap", 0, PIER_W + 0.2, CAP_Y0, CAP_Y1, PIER_Z0 - 0.2, PIER_Z1 + 0.2, "graphite", {outer: None})
        # status slit integrated in the pier's front and back (lit by the renderer over these dark lenses)
        b("slit_front", 0.5, 1.5, 11.5, 21.0, PIER_Z1, PIER_Z1 + 0.06, "graphite", {"south": "ind_off", "north": None, "east": None, "west": None, "up": None, "down": None})
        b("slit_back", 0.5, 1.5, 11.5, 21.0, PIER_Z0 - 0.06, PIER_Z0, "graphite", {"north": "ind_off", "south": None, "east": None, "west": None, "up": None, "down": None})

    pier("pier_l", False)
    pier("pier_r", True)
    # the status line sits on the pier's inner face
    for prefix, mirror in (("pier_l", False), ("pier_r", True)):
        a, c = _mirror(mirror, PIER_W, PIER_W + 0.03)
        inner = "west" if mirror else "east"
        f = dict(hide)
        f[inner] = "led"
        m.box(f"{prefix}/led_line", (a, 2.3, 0), (c, 2.9, 16), "led", f)

    # leaves: frameless near-clear pane, graphite hinge stile, two slim steel clamps, rubber tip seal
    def leaf(prefix, mirror):
        def b(name, x0, x1, y0, y1, z0, z1, region, faces=None):
            a, c = _mirror(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        faces = {f: "glass" for f in ("north", "south")}
        faces.update({f: "glass_edge" for f in ("east", "west", "up", "down")})
        b("pane", 1.5, 7.9, 3, 22, 7.7, 8.3, "glass", faces)
        b("hinge_stile", HINGE, 1.7, 3, 22, 7.4, 8.6, "graphite")
        b("clamp_top", 2.6, 4.2, 19.6, 20.8, 7.5, 8.5, "steel")
        b("clamp_bottom", 2.6, 4.2, 4.2, 5.4, 7.5, 8.5, "steel")
        b("tip_seal", 7.5, 7.95, 3, 22, 7.55, 8.45, "rubber")

    leaf("leaf_l", False)
    leaf("leaf_r", True)

    # lit overlays on the slits (drawn fullbright by the renderer for the synced phase)
    for state in ("open", "closed", "moving"):
        for sd, mir in (("l", False), ("r", True)):
            a, c = _mirror(mir, 0.5, 1.5)
            f = f"ind_{state}"
            m.box(f"ind_{state}/{sd}_front", (a, 11.5, PIER_Z1 + 0.12), (c, 21.0, PIER_Z1 + 0.14), f, {**hide, "south": f})
            m.box(f"ind_{state}/{sd}_back", (a, 11.5, PIER_Z0 - 0.14), (c, 21.0, PIER_Z0 - 0.12), f, {**hide, "north": f})

    # =============================================================================================== side wall pieces (travel +z, wall on the left)
    def wall(part, mirror):
        z0 = 0.8 if part == "entry" else 0.0
        z1 = 15.2 if part == "exit" else 16.0
        zf = (0.0, 16.0)

        def b(name, x0, x1, y0, y1, za, zb, region="steel", faces=None):
            a, c = _mirror(mirror, x0, x1)
            m.box(f"wall_{part}_{'r' if mirror else 'l'}/{name}", (a, y0, za), (c, y1, zb), region, faces)

        inner = "east" if mirror else "west"
        b("plinth", 0, WALL_T, 0, PLINTH_H, 0, 16, "graphite")
        lf = dict(hide)
        lf[inner] = "led"
        a, c = _mirror(mirror, -0.03, 0)
        m.box(f"wall_{part}_{'r' if mirror else 'l'}/led_line", (a, 2.3, 0), (c, 2.9, 16), "led", lf)
        if part == "mid":
            b("lip", 0.15, WALL_T - 0.15, PLINTH_H, PLINTH_H + 0.5, 0, 16, "steel")
            gf = {f: "glass" for f in ("east", "west")}
            gf.update({f: "glass_edge" for f in ("north", "south", "up", "down")})
            b("glass", 1.0, 1.3, PLINTH_H + 0.5, 21.6, 0, 16, "glass", gf)
            b("rail", 0.5, 2.5, 21.6, CAP_Y0, 0, 16, "steel")
        else:
            za, zb = (0.8, 16.0) if part == "entry" else (0.0, 15.2)
            b("tower", 0, WALL_T, PLINTH_H, CAP_Y0, za, zb, "steel")
            ca, cb = (0.6, 16.0) if part == "entry" else (0.0, 15.4)
            b("tower_cap", 0, WALL_T + 0.2, CAP_Y0, CAP_Y1, ca, cb, "graphite")

    for part in ("entry", "mid", "exit"):
        wall(part, False)
        wall(part, True)

    # =============================================================================================== touchscreen console (FACING=NORTH, lane at x=0)
    R = ("x", -22.5, (8, 15, 9))

    def console(prefix, mirror):
        def b(name, x0, x1, y0, y1, z0, z1, region="steel", faces=None, rot=None):
            a, c = _mirror(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces, rot=rot)

        outer = "east" if mirror else "west"
        b("plinth", 0, WALL_T, 0, PLINTH_H, 0, 16, "graphite")
        lf = dict(hide)
        lf["east" if mirror else "west"] = "led"
        a, c = _mirror(mirror, -0.03, 0)
        m.box(f"{prefix}/led_line", (a, 2.3, 0), (c, 2.9, 16), "led", lf)
        b("skirt", WALL_T, 12.8, 0, 2.2, 4.0, 14.6, "graphite")
        b("body", WALL_T, 12.4, 2.2, 14.2, 4.4, 13.4, "steel", {"south": "panel", "north": "panel"})
        b("deck/slab", 3.2, 12.8, 14.2, 15.0, 3.2, 14.6, "graphite")
        # pad and glass keep the ReaderGeometry numbers: renderer overlays (passport animation) sit on exactly these
        b("deck/pad", 4, 12, 15, 15.15, 9.8, 14.1, "graphite", {"up": "pad"})
        b("head/neck", 6.6, 9.4, 14.2, 16.2, 7.0, 8.4, "steel")
        b("head/shell", 1.9, 14.1, 15.6, 24.0, 8.35, 9.0, "graphite", rot=R)
        b("head/bezel_bottom", 1.9, 14.1, 15.6, 16.3, 9, 9.2, "graphite", rot=R)
        b("head/bezel_top", 1.9, 14.1, 22.8, 24.0, 9, 9.4, "graphite", rot=R)
        b("head/bezel_left", 1.9, 2.3, 16.3, 22.8, 9, 9.2, "graphite", rot=R)
        b("head/bezel_right", 13.7, 14.1, 16.3, 22.8, 9, 9.2, "graphite", rot=R)
        b("head/glass", 2.3, 13.7, 16.3, 22.8, 9, 9.1, "screen", {**hide, "south": "screen"}, rot=R)
        b("head/lens_housing", 6.9, 9.1, 23.1, 23.9, 9.4, 9.8, "graphite", {"south": "lens", "up": "steel"}, rot=R)
        b("head/status_window", 11.0, 13.2, 23.45, 23.95, 9.4, 9.7, "graphite", rot=R)

    console("console_l", False)
    console("console_r", True)

    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.55, 0.55, 0.55]}
    display = {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
               "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}
    out = {
        "gate_booth": {"include": ["pier_l/*", "pier_r/*"]},
        "gate_booth_display": {"include": ["pier_l/*", "pier_r/*", "leaf_l/*", "leaf_r/*"], "render_type": "minecraft:translucent", "display": display},
        "gate_booth_leaf_l": {"include": ["leaf_l/*"], "render_type": "minecraft:translucent"},
        "gate_booth_leaf_r": {"include": ["leaf_r/*"], "render_type": "minecraft:translucent"},
        "gate_reader_booth_left": {"include": ["console_l/*"], "render_type": "minecraft:translucent"},
        "gate_reader_booth_right": {"include": ["console_r/*"], "render_type": "minecraft:translucent"},
    }
    for state in ("open", "closed", "moving"):
        out[f"gate_booth_indicator_{state}"] = {"include": [f"ind_{state}/*"]}
    for part in ("entry", "mid", "exit"):
        for sd in ("l", "r"):
            out[f"egate_wall_{part}_{'left' if sd == 'l' else 'right'}"] = {"include": [f"wall_{part}_{sd}/*"], "render_type": "minecraft:translucent"}
    m.options["outputs"] = out
    return m


def main():
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    model().write_bbmodel(os.path.join(root, "assets-src", "blockbench", "egate_booth.bbmodel"), "egate_booth")
    print("wrote egate_booth.bbmodel")


if __name__ == "__main__":
    main()
