"""Gate equipment variants sharing the standard gate's materials: compact, premium and the paired wide (accessible) gate.

All variants use the same door block behaviour (phase-driven, server-owned); they differ only in how the housings and glass
are built. The wide gate is two cells with *connected end housings*: one contiguous opening, no central pier. Because a
glass leaf that long cannot swing 90 degrees into a 12 px deep housing, every wide leaf is a two-panel bi-fold: panel ``a``
hinged in the housing, panel ``b`` hinged to the free end of ``a`` and folding back against it (renderer: RenderGateDoor).

Units are 1/16 block, authored for FACING=NORTH. The leaf line is z=8. Hinge/joint numbers below are mirrored in
``block/GateStyle.java`` and checked by AssetValidationTest.
"""
from .gate import paint as paint_gate
from .model import Model
from .sheet import shade

ALL_FACES = ("north", "east", "south", "west", "up", "down")

# per style: housing width (x), z range, hinge x (left side), leaf pane start/end (left side), cap lens x range
STYLES = {
    "compact": dict(post=1.5, z0=4.0, z1=15.0, hinge=0.75, pane0=1.2, pane1=7.8, lens=(0.3, 1.7)),
    "premium": dict(post=2.4, z0=2.0, z1=15.4, hinge=1.2, pane0=1.5, pane1=7.9, lens=(0.5, 2.2)),
}


def paint():
    s = paint_gate(seed=11)  # identical materials to the standard gate
    # extra regions in the free space of the gate sheet
    s.region("glass_pr", 10.8, 5, 2.2, 9)          # premium glass: clearer, dark frit edge, no frosted dots
    s.region("led", 13, 12, 3, 1)                  # warm light strip (premium housing)
    s.region("accent", 13, 13, 3, 1)               # neutral accent plate the renderer tints per country (grey here)
    s.region("seam", 13, 14, 3, 1)                 # wide gate: end-seal rubber on the facing tips
    d = s.draw()
    k = s.tpu // 8
    # premium glass
    gx0, gy0, gx1, gy1 = s.box("glass_pr")
    px = s.img.load()
    w, h = gx1 - gx0, gy1 - gy0
    for y in range(h):
        for x in range(w):
            a = 38 + int(10 * (y / h))
            r, g, b = 176, 220, 228
            diag = (x * 3 + y) % (72 * k)
            if diag < 4 * k:
                a += 46
                r, g, b = 240, 250, 252
            px[gx0 + x, gy0 + y] = (r, g, b, a)
    d.rectangle([gx0, gy0, gx1 - 1, gy0 + 2 * k - 1], fill=(40, 46, 52, 150))   # dark frit band top
    d.rectangle([gx0, gy1 - 2 * k, gx1 - 1, gy1 - 1], fill=(40, 46, 52, 150))   # and bottom
    d.rectangle([gx0 + 3 * k, gy0 + int(h * 0.42), gx1 - 1 - 3 * k, gy0 + int(h * 0.42) + k], fill=(244, 250, 250, 190))  # etched safety line
    # light strip
    x0, y0, x1, y1 = s.box("led")
    d.rectangle([x0, y0, x1 - 1, y1 - 1], fill=(236, 240, 236, 255))
    d.line([x0, y0, x1 - 1, y0], fill=(255, 255, 250, 255))
    # accent plate: brushed neutral, tinted at render time
    s.fill_noise("accent", (200, 204, 210), jitter=2, streak=3)
    s.fill_noise("seam", (22, 23, 26), jitter=2)
    return s


def _opposite(face):
    return {"north": "south", "south": "north", "east": "west", "west": "east", "up": "down", "down": "up"}[face]


def _hidden(**keep):
    return {f: keep.get(f) for f in ALL_FACES}


def model():
    s = paint()
    m = Model("gate_variants", s)
    m.options["note"] = ("Compact, premium and wide gate variants. Leaves/indicators are drawn by the client renderer from the synchronised "
                         "door phase, exactly like the standard gate (docs/architecture/visual-runtime-contract.md).")
    outputs = {}
    gui = {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.55, 0.55, 0.55]}
    display = {"gui": gui, "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.5, 0.5, 0.5]},
               "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.35, 0.35, 0.35]}}

    def X(mirror, x0, x1):
        return (16 - x1, 16 - x0) if mirror else (x0, x1)

    # ------------------------------------------------------------------ compact: slim steel posts, no ribs, short graphite cap
    def compact_side(prefix, mirror):
        p = STYLES["compact"]

        def b(name, x0, x1, y0, y1, z0, z1, region="steel", faces=None):
            a, c = X(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        inner = "west" if mirror else "east"
        b("rubber_foot", 0, 2.2, 0, 0.6, p["z0"] - 0.5, p["z1"] + 0.3, "rubber")
        b("foot", 0, 1.9, 0.6, 1.5, p["z0"] - 0.3, p["z1"] + 0.1, "graphite")
        b("post", 0, p["post"], 1.5, 21.6, p["z0"], p["z1"], "steel", {"west": "panel", "east": "panel"})
        b("post_inlay", 0.15, p["post"] + 0.05, 7, 14, p["z1"] - 0.05, p["z1"] + 0.15, "graphite")   # a single graphite service inlay on the front
        slot = {f: None for f in ALL_FACES}
        slot[inner] = "slot"
        a, c = X(mirror, p["post"] - 0.02, p["post"])
        m.box(f"{prefix}/slot", (a, 2, 7.5), (c, 21.4, 8.5), "slot", slot)
        b("cap", 0, 2.0, 21.6, 23.2, p["z0"] - 0.3, p["z1"] + 0.1, "graphite")
        b("cap_lid", 0.2, 1.8, 23.2, 24, p["z0"], p["z1"], "steel", {"up": "cap_top"})
        b("cap_front_lens", p["lens"][0], p["lens"][1], 21.7, 23.6, p["z1"] + 0.1, p["z1"] + 0.22, "graphite", {"south": "ind_off"})
        b("cap_back_lens", p["lens"][0], p["lens"][1], 21.7, 23.6, p["z0"] - 0.42, p["z0"] - 0.3, "graphite", {"north": "ind_off"})

    # ------------------------------------------------------------------ premium: deeper graphite housing, steel inlays, light strip, frameless glass
    def premium_side(prefix, mirror):
        p = STYLES["premium"]

        def b(name, x0, x1, y0, y1, z0, z1, region="graphite", faces=None):
            a, c = X(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        inner = "west" if mirror else "east"
        b("rubber_foot", 0, 3.2, 0, 0.7, p["z0"] - 0.3, p["z1"] + 0.3, "rubber")
        b("foot", 0, 2.9, 0.7, 2.0, p["z0"] - 0.1, p["z1"] + 0.1, "graphite")
        b("post", 0, p["post"], 2.0, 21.4, p["z0"], p["z1"], "graphite", {"west": "panel", "east": "panel"})
        b("inlay_front", 0.2, p["post"] - 0.2, 3, 20.4, p["z1"], p["z1"] + 0.2, "steel")
        b("inlay_back", 0.2, p["post"] - 0.2, 3, 20.4, p["z0"] - 0.2, p["z0"], "steel")
        b("light_strip", 0.5, p["post"] - 0.5, 2.4, 2.8, p["z1"] + 0.2, p["z1"] + 0.3, "led", {"south": "led", "north": None, "east": "led", "west": "led", "up": "led", "down": None})
        slot = {f: None for f in ALL_FACES}
        slot[inner] = "slot"
        a, c = X(mirror, p["post"] - 0.02, p["post"])
        m.box(f"{prefix}/slot", (a, 2.4, 7.3), (c, 21.2, 8.7), "slot", slot)
        b("cap", 0, 3.3, 21.4, 23.2, p["z0"] - 0.3, p["z1"] + 0.3, "graphite")
        b("cap_lid", 0.3, 3.0, 23.2, 24, p["z0"] + 0.1, p["z1"] - 0.1, "steel", {"up": "cap_top"})
        b("cap_front_lens", p["lens"][0], p["lens"][1] + 0.6, 21.5, 23.7, p["z1"] + 0.3, p["z1"] + 0.42, "graphite", {"south": "ind_off"})
        b("cap_back_lens", p["lens"][0], p["lens"][1] + 0.6, 21.5, 23.7, p["z0"] - 0.42, p["z0"] - 0.3, "graphite", {"north": "ind_off"})

    # ------------------------------------------------------------------ wide: a single end housing on the OUTER side only; nothing on the seam
    def wide_end(prefix, mirror):
        W, z0, z1 = 3.0, 2.5, 15.0

        def b(name, x0, x1, y0, y1, za, zb, region="steel", faces=None):
            a, c = X(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, za), (c, y1, zb), region, faces)

        inner = "west" if mirror else "east"
        b("rubber_foot", 0, 4, 0, 0.7, z0, 15.5, "rubber")
        b("foot", 0, 3.8, 0.7, 1.8, z0 + 0.2, 15.3, "graphite")
        b("post", 0, W, 1.8, 21.4, z0, z1, "steel", {"west": "panel", "east": "panel"})
        b("post_rib_front", 0, W + 0.4, 1.8, 21.4, 14.4, z1, "graphite")
        b("post_rib_back", 0, W + 0.4, 1.8, 21.4, z0, 3.1, "graphite")
        slot = {f: None for f in ALL_FACES}
        slot[inner] = "slot"
        a, c = X(mirror, W + 0.38, W + 0.4)
        m.box(f"{prefix}/slot", (a, 2, 7.4), (c, 21.2, 8.6), "slot", slot)      # on the rib face towards the opening
        b("cap", 0, 4.2, 21.4, 23.4, 2.2, 15.3, "graphite")
        b("cap_lid", 0.3, 3.9, 23.4, 24, 2.5, 15.0, "steel", {"up": "cap_top"})
        b("cap_front_lens", 0.5, 3.6, 21.5, 23.9, 15.3, 15.45, "graphite", {"south": "ind_off"})
        b("cap_back_lens", 0.5, 3.6, 21.5, 23.9, 2.05, 2.2, "graphite", {"north": "ind_off"})

    compact_side("compact_l", False)
    compact_side("compact_r", True)
    premium_side("premium_l", False)
    premium_side("premium_r", True)
    wide_end("wide_l", False)
    wide_end("wide_r", True)

    # ------------------------------------------------------------------ leaves
    def single_leaf(prefix, mirror, style):
        p = STYLES[style]

        def b(name, x0, x1, y0, y1, z0, z1, region, faces=None):
            a, c = X(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        glass = "glass" if style == "compact" else "glass_pr"
        faces = {f: glass for f in ("north", "south")}
        faces.update({f: "glass_edge" for f in ("east", "west", "up", "down")})
        h0 = p["hinge"]
        if style == "compact":
            b("pane", p["pane0"], p["pane1"], 3, 20.2, 7.55, 8.45, glass, faces)
            b("top_rail", h0, p["pane1"] + 0.1, 20.2, 21.0, 7.2, 8.8, "steel")
            b("bottom_rail", h0, p["pane1"] + 0.1, 2.0, 3.0, 7.2, 8.8, "steel")
            b("hinge_stile", h0, h0 + 0.8, 3, 20.2, 7.2, 8.8, "graphite")
            b("tip_seal", p["pane1"] - 0.4, p["pane1"] + 0.1, 3, 20.2, 7.4, 8.6, "rubber")
        else:  # frameless: the glass runs full height, held by two steel clamps and a graphite hinge stile
            b("pane", p["pane0"], p["pane1"], 2.6, 22.2, 7.6, 8.4, glass, faces)
            b("hinge_stile", h0, h0 + 0.7, 2.6, 22.2, 7.3, 8.7, "graphite")
            b("clamp_top", p["pane0"] + 1.0, p["pane0"] + 2.6, 19.6, 21.0, 7.35, 8.65, "steel")
            b("clamp_bottom", p["pane0"] + 1.0, p["pane0"] + 2.6, 3.8, 5.2, 7.35, 8.65, "steel")
            b("tip_seal", p["pane1"] - 0.3, p["pane1"] + 0.1, 2.6, 22.2, 7.45, 8.55, "rubber")

    for style in ("compact", "premium"):
        single_leaf(f"{style}_leaf_l", False, style)
        single_leaf(f"{style}_leaf_r", True, style)

    def wide_leaf(prefix, mirror):
        """Bi-fold: ``a`` hinged at x=1 (mirrored: 15), ``b`` hinged to a's free end at x=8 and reaching the seam (x=16 / 0)."""
        def b(name, x0, x1, y0, y1, z0, z1, region, faces=None):
            a, c = X(mirror, x0, x1)
            m.box(f"{prefix}/{name}", (a, y0, z0), (c, y1, z1), region, faces)

        glass = {f: "glass" for f in ("north", "south")}
        glass.update({f: "glass_edge" for f in ("east", "west", "up", "down")})
        # a: hinge segment
        b("a_pane", 1.6, 7.7, 3, 20.2, 7.55, 8.45, "glass", glass)
        b("a_top_rail", 1, 7.9, 20.2, 21.2, 7.2, 8.8, "steel")
        b("a_bottom_rail", 1, 7.9, 2, 3, 7.2, 8.8, "steel")
        b("a_hinge_stile", 1, 1.9, 3, 20.2, 7.2, 8.8, "graphite")
        b("a_knuckle", 7.2, 8.0, 3, 20.2, 7.2, 8.8, "graphite")
        # b: free segment, ends in a rubber seal at the seam
        b("b_pane", 8.3, 15.3, 3, 20.2, 7.55, 8.45, "glass", glass)
        b("b_top_rail", 8.0, 15.9, 20.2, 21.2, 7.2, 8.8, "steel")
        b("b_bottom_rail", 8.0, 15.9, 2, 3, 7.2, 8.8, "steel")
        b("b_knuckle", 8.0, 8.8, 3, 20.2, 7.2, 8.8, "graphite")
        b("b_tip_seal", 15.2, 15.9, 3, 20.2, 7.4, 8.6, "seam")

    wide_leaf("wide_leaf_l", False)
    wide_leaf("wide_leaf_r", True)

    # ------------------------------------------------------------------ lit indicator lenses (drawn fullbright by the renderer)
    def lens_quads(group, mirror, x0, x1, y0, y1, zf, zb, region):
        a, c = X(mirror, x0, x1)
        m.box(f"{group}/front", (a, y0, zf + 0.0), (c, y1, zf + 0.02), region, _hidden(south=region))
        m.box(f"{group}/back", (a, y0, zb - 0.02), (c, y1, zb), region, _hidden(north=region))

    for state, region in (("open", "ind_open"), ("closed", "ind_closed"), ("moving", "ind_moving")):
        for style, side_cfg in (("compact", (STYLES["compact"]["lens"][0], STYLES["compact"]["lens"][1], 21.7, 23.6, STYLES["compact"]["z1"] + 0.22, STYLES["compact"]["z0"] - 0.42)),
                                ("premium", (STYLES["premium"]["lens"][0], STYLES["premium"]["lens"][1] + 0.6, 21.5, 23.7, STYLES["premium"]["z1"] + 0.42, STYLES["premium"]["z0"] - 0.42))):
            x0, x1, y0, y1, zf, zb = side_cfg
            for sd, mir in (("l", False), ("r", True)):
                lens_quads(f"ind_{style}_{state}/{sd}", mir, x0, x1, y0, y1, zf, zb, region)
        for sd, mir in (("l", False), ("r", True)):
            lens_quads(f"ind_wide_{sd}_{state}/{sd}", mir, 0.5, 3.6, 21.5, 23.9, 15.45, 2.05, region)

    # ------------------------------------------------------------------ outputs
    for style in ("compact", "premium"):
        outputs[f"gate_{style}"] = {"include": [f"{style}_l/*", f"{style}_r/*"]}
        outputs[f"gate_{style}_display"] = {"include": [f"{style}_l/*", f"{style}_r/*", f"{style}_leaf_l/*", f"{style}_leaf_r/*"],
                                            "render_type": "minecraft:translucent", "display": display}
        outputs[f"gate_{style}_leaf_l"] = {"include": [f"{style}_leaf_l/*"], "render_type": "minecraft:translucent"}
        outputs[f"gate_{style}_leaf_r"] = {"include": [f"{style}_leaf_r/*"], "render_type": "minecraft:translucent"}
        for state in ("open", "closed", "moving"):
            outputs[f"gate_{style}_indicator_{state}"] = {"include": [f"ind_{style}_{state}/*"]}
    for sd in ("l", "r"):
        outputs[f"gate_wide_{sd}"] = {"include": [f"wide_{sd}/*"]}
        outputs[f"gate_wide_leaf_{sd}_a"] = {"include": [f"wide_leaf_{sd}/a_*"], "render_type": "minecraft:translucent"}
        outputs[f"gate_wide_leaf_{sd}_b"] = {"include": [f"wide_leaf_{sd}/b_*"], "render_type": "minecraft:translucent"}
        for state in ("open", "closed", "moving"):
            outputs[f"gate_wide_{sd}_indicator_{state}"] = {"include": [f"ind_wide_{sd}_{state}/*"]}
    wide_gui = dict(gui, scale=[0.4, 0.4, 0.4])
    outputs["gate_wide_display"] = {"include": ["wide_l/*", "wide_r/*", "wide_leaf_l/*", "wide_leaf_r/*"], "render_type": "minecraft:translucent",
                                    "display": dict(display, gui=wide_gui, ground={"scale": [0.3, 0.3, 0.3]}, fixed={"rotation": [0, 180, 0], "scale": [0.4, 0.4, 0.4]})}
    m.options["outputs"] = outputs
    return m
