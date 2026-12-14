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
    s.region("ind_off", 13, 12, 3, 3)
    s.region("glass", 0, 5, 4, 5.5)
    s.region("panel", 4, 5, 5, 5)
    s.region("pad", 9, 5, 2.2, 4)
    s.region("screen", 0, 10.5, 6, 4)
    s.region("lens", 6, 10.5, 3, 1.3)
    s.region("vent", 11.5, 5, 4, 2)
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
    # (the pad lies along the lane, so it is painted landscape and turned a quarter: the waves point along the wall)
    x0, y0, x1, y1 = s.box("pad")
    from PIL import Image, ImageDraw
    L = Image.new("RGBA", (y1 - y0, x1 - x0), (28, 31, 36, 255))
    ld = ImageDraw.Draw(L)
    lw, lh = L.size
    ld.rectangle([0, 0, lw - 1, lh - 1], outline=(70, 76, 84, 255))
    ld.rectangle([2, 2, lw - 3, lh - 3], outline=(38, 96, 112, 255))
    cx, cy = lw // 4, lh // 2
    for r, a in ((7, 255), (13, 210), (19, 160)):
        ld.arc([cx - r, cy - r, cx + r, cy + r], -50, 50, fill=(70, 190, 215, a), width=2)
    ld.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(70, 190, 215, 255))
    px0, py0 = cx + lw // 3, cy - 12
    ld.rectangle([px0, py0, px0 + 15, py0 + 22], outline=(190, 200, 208, 255), width=2)
    ld.ellipse([px0 + 3, py0 + 4, px0 + 12, py0 + 13], outline=(190, 200, 208, 255))
    s.img.paste(L.rotate(90, expand=True), (x0, y0))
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
    # status LED channel: a plain dark slot; the LED itself is a flush emissive strip drawn by the renderer (GateLed)
    s.fill_noise("ind_off", (12, 13, 16), jitter=1)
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
        a, c = _mirror(mirror, PIER_W, PIER_W + 0.06)   # proud of the panel: a channel on the same plane flickers
        m.box(f"{prefix}/slot", (a, 3.5, 7.4), (c, 21.4, 8.6), "slot", slot)
        b("cap", 0, PIER_W + 0.2, CAP_Y0, CAP_Y1, PIER_Z0 - 0.2, PIER_Z1 + 0.2, "graphite", {outer: None})
        # status LED channel in the pier's front and back (the renderer lays a slim emissive strip in it)
        b("slit_front", 0.6, 1.4, 6.0, 21.5, PIER_Z1, PIER_Z1 + 0.06, "graphite", {"south": "ind_off", "north": None, "east": None, "west": None, "up": None, "down": None})
        b("slit_back", 0.6, 1.4, 6.0, 21.5, PIER_Z0 - 0.06, PIER_Z0, "graphite", {"north": "ind_off", "south": None, "east": None, "west": None, "up": None, "down": None})

    pier("pier_l", False)
    pier("pier_r", True)
    # the status line sits on the pier's inner face
    for prefix, mirror in (("pier_l", False), ("pier_r", True)):
        a, c = _mirror(mirror, PIER_W + 0.06, PIER_W + 0.09)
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
        b("pane", 1.7, 7.3, 4.0, 21.0, 7.7, 8.3, "glass", faces)   # inside its stile, seal and rails: no edge shares a plane with them
        b("hinge_stile", HINGE, 1.7, 3, 22, 7.4, 8.6, "graphite")
        b("clamp_top", 2.6, 4.2, 19.6, 20.8, 7.5, 8.5, "steel")
        b("clamp_bottom", 2.6, 4.2, 4.2, 5.4, 7.5, 8.5, "steel")
        b("tip_seal", 7.3, 7.95, 3, 22, 7.5, 8.5, "rubber")
        # the leaf has to read as a moving part even when the pane itself is almost clear: a steel rail along its top and bottom edge
        b("rail_top", 1.7, 7.3, 21.0, 22, 7.45, 8.55, "steel")
        b("rail_bottom", 1.7, 7.3, 3, 4.0, 7.45, 8.55, "steel")

    leaf("leaf_l", False)
    leaf("leaf_r", True)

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
        a, c = _mirror(mirror, -0.06, 0)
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
    # --------------------------------------------------------------------------------------------- reader housing (cell at the exit door row)
    # The reader block now only houses the controller: an exit-end tower exactly like the wall's end pieces, authored in the reader frame (travel
    # north, lane at x=0; the chamber is behind it at +z). The scanner itself lives in the chamber-side wall piece directly before it (below).
    def tower(prefix, mirror):
        def b(name, x0, x1, y0, y1, z0, z1, region="steel", faces=None):
            a, c = _mirror(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        lf = dict(hide)
        lf["east" if mirror else "west"] = "led"
        a, c = _mirror(mirror, -0.06, 0)
        m.box(f"{prefix}/led_line", (a, 2.3, 0), (c, 2.9, 16), "led", lf)
        b("plinth", 0, WALL_T, 0, PLINTH_H, 0, 16, "graphite")
        b("tower", 0, WALL_T, PLINTH_H, CAP_Y0, 0.8, 16, "steel")
        b("tower_cap", 0, WALL_T + 0.2, CAP_Y0, CAP_Y1, 0.6, 16, "graphite")

    tower("console_l", False)
    tower("console_r", True)

    # --------------------------------------------------------------------------------------------- the scanner recess (chamber-side wall, before the exit barrier)
    # A locally thicker wall piece (12.4 px) whose lane-facing surface stays flush with the wall (x=0, so the passage is unchanged). The scanner sits in a
    # pocket cut into that face between two cheeks: the flat scan pad low at the opening, the thin touchscreen rising behind it, tilted to the passenger,
    # both lying along the wall and facing sideways into the chamber (about 90 degrees to the travel). Display/deck geometry is exactly ReaderGeometry's
    # (the old reader's "S" frame); S2C below and RenderGateReader.boothFrame apply the same transform, so text, deck light and passport animation line up.
    # Authored in the reader frame for the cell behind the reader (the renderer adds the one-cell offset); the east-lane variant is the mirror image.
    FACE_L = {"south": "west", "north": "east", "east": "south", "west": "north", "up": "up", "down": "down"}
    FACE_R = {"south": "east", "north": "west", "east": "north", "west": "south", "up": "up", "down": "down"}

    def s2c(x, y, z, mirror):
        return (z + 0.9, y, 16 - x) if mirror else (15.1 - z, y, x)

    def pod(prefix, mirror):
        fm = FACE_R if mirror else FACE_L

        def b(name, x0, x1, y0, y1, z0, z1, region="steel", faces=None):
            a, c = _mirror(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        def s(name, f, to, region="steel", faces=None, tilt=False):
            p1, p2 = s2c(*f, mirror), s2c(*to, mirror)
            lo = tuple(min(u, v) for u, v in zip(p1, p2))
            hi = tuple(max(u, v) for u, v in zip(p1, p2))
            fces = {fm[k]: v for k, v in faces.items()} if faces else None
            rot = ("z", 22.5 if mirror else -22.5, s2c(8, 15, 9, mirror)) if tilt else None
            m.box(f"{prefix}/{name}", lo, hi, region, fces, rot=rot)

        lane_face = "east" if mirror else "west"
        lf = dict(hide)
        lf[lane_face] = "led"
        a, c = _mirror(mirror, -0.06, 0)
        m.box(f"{prefix}/led_line", (a, 2.3, 0), (c, 2.9, 16), "led", lf)
        b("plinth", 0, WALL_T, 0, PLINTH_H, 0, 16, "graphite")
        b("base", WALL_T, 12.2, 0, PLINTH_H, 1.6, 14.4, "graphite")
        b("cheek_front", 0, 12.2, PLINTH_H, CAP_Y0, 0, 1.6, "steel")
        b("cheek_back", 0, 12.2, PLINTH_H, CAP_Y0, 14.4, 16, "steel")
        b("rear_wall", 10.6, 12.2, PLINTH_H, CAP_Y0, 1.6, 14.4, "steel")
        b("cap_front", 0, 12.4, CAP_Y0, CAP_Y1, 0, 1.8, "graphite")
        b("cap_back", 0, 12.4, CAP_Y0, CAP_Y1, 14.2, 16, "graphite")
        b("cap_rear", 10.4, 12.4, CAP_Y0, CAP_Y1, 1.8, 14.2, "graphite")
        b("floor", 0, 10.6, PLINTH_H, 14.2, 1.6, 14.4, "steel", {lane_face: "panel"})   # the pocket's floor block, its lane face flush with the wall
        s("deck/slab", (3.2, 14.2, 8.2), (12.8, 15.0, 14.6), "graphite")
        s("deck/pad", (4, 15, 9.8), (12, 15.15, 14.1), "graphite", {"up": "pad"})
        s("head/neck", (6.8, 14.3, 7.0), (9.2, 16.0, 8.4), "steel")
        s("head/shell", (1.9, 15.6, 8.35), (14.1, 24.0, 9.0), "graphite", tilt=True)
        s("head/bezel_bottom", (1.9, 15.6, 9), (14.1, 16.3, 9.2), "graphite", tilt=True)
        s("head/bezel_top", (1.9, 22.8, 9), (14.1, 24.0, 9.4), "graphite", tilt=True)
        s("head/bezel_left", (1.9, 16.3, 9), (2.3, 22.8, 9.2), "graphite", tilt=True)
        s("head/bezel_right", (13.7, 16.3, 9), (14.1, 22.8, 9.2), "graphite", tilt=True)
        s("head/glass", (2.3, 16.3, 9), (13.7, 22.8, 9.1), "screen", {"south": "screen", "north": None, "east": None, "west": None, "up": None, "down": None}, tilt=True)
        s("head/lens_housing", (6.9, 23.1, 9.4), (9.1, 23.9, 9.8), "graphite", {"south": "lens", "up": "steel"}, tilt=True)
        s("head/status_window", (11.0, 23.45, 9.4), (13.2, 23.95, 9.7), "graphite", tilt=True)

    pod("scan_w", False)
    pod("scan_e", True)

    # --------------------------------------------------------------------------------------------- shared dividers (lanes at the minimum pitch)
    # One wall column serves the lane on its left (the scanner side, authored with the lane at x = 0) and the lane on its right (lane at x = 16): a full
    # block-wide housing that keeps both lane faces flush, both status lines and the same materials as the single-sided pieces.
    def led_lines(prefix):
        lf = dict(hide)
        lf["west"] = "led"
        m.box(f"{prefix}/led_w", (-0.06, 2.3, 0), (0, 2.9, 16), "led", lf)
        rf = dict(hide)
        rf["east"] = "led"
        m.box(f"{prefix}/led_e", (16, 2.3, 0), (16.06, 2.9, 16), "led", rf)

    def div_end(prefix, z0, z1, cz0, cz1):
        led_lines(prefix)
        m.box(f"{prefix}/plinth", (0, 0, 0), (16, PLINTH_H, 16), "graphite")
        m.box(f"{prefix}/tower", (0, PLINTH_H, z0), (16, CAP_Y0, z1), "steel")
        m.box(f"{prefix}/tower_cap", (0, CAP_Y0, cz0), (16, CAP_Y1, cz1), "graphite")

    div_end("div_entry", 0.8, 16.0, 0.6, 16.0)        # wall frame, travel +z (like the entry wall piece)
    div_end("div_tower", 0.8, 16.0, 0.6, 16.0)        # reader frame: the shared reader's housing tower

    led_lines("div_mid")
    m.box("div_mid/plinth", (0, 0, 0), (16, PLINTH_H, 16), "graphite")
    m.box("div_mid/lip", (6.0, PLINTH_H, 0), (10.0, PLINTH_H + 0.5, 16), "steel")
    gf = {f: "glass" for f in ("east", "west")}
    gf.update({f: "glass_edge" for f in ("north", "south", "up", "down")})
    m.box("div_mid/glass", (7.7, PLINTH_H + 0.5, 0), (8.3, 21.6, 16), "glass", gf)
    m.box("div_mid/rail", (6.5, 21.6, 0), (9.5, CAP_Y0, 16), "steel")

    # the scanner piece of a divider: the pod (lane on the left) plus the solid back that closes the column for the lane on its right
    rf = dict(hide)
    rf["east"] = "led"
    m.box("div_scan_fill/led_e", (16, 2.3, 0), (16.06, 2.9, 16), "led", rf)
    m.box("div_scan_fill/plinth", (12.2, 0, 0), (16, PLINTH_H, 16), "graphite")
    m.box("div_scan_fill/body", (12.2, PLINTH_H, 0), (16, CAP_Y0, 16), "steel")
    m.box("div_scan_fill/cap", (12.4, CAP_Y0, 0), (16, CAP_Y1, 16), "graphite")

    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.55, 0.55, 0.55]}
    display = {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
               "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}
    out = {
        "gate_booth": {"include": ["pier_l/*", "pier_r/*"]},
        "gate_booth_display": {"include": ["pier_l/*", "pier_r/*", "leaf_l/*", "leaf_r/*"], "render_type": "minecraft:translucent", "display": display},
        "gate_booth_leaf_l": {"include": ["leaf_l/*"], "render_type": "minecraft:translucent"},
        "gate_booth_leaf_r": {"include": ["leaf_r/*"], "render_type": "minecraft:translucent"},
        "gate_reader_booth_left": {"include": ["console_l/*"]},
        "gate_reader_booth_right": {"include": ["console_r/*"]},
        "egate_wall_scan_west": {"include": ["scan_w/*"]},
        "egate_wall_scan_east": {"include": ["scan_e/*"]},
        "egate_wall_div_entry": {"include": ["div_entry/*"]},
        "egate_wall_div_mid": {"include": ["div_mid/*"], "render_type": "minecraft:translucent"},
        "egate_wall_div_scan": {"include": ["scan_w/*", "div_scan_fill/*"]},
        "gate_reader_booth_shared": {"include": ["div_tower/*"]},
    }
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
