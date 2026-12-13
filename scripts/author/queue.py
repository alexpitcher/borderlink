"""Queue infrastructure: belt stanchion and glass partition. Both are an auto-connecting centre post plus one arm model per
connected side (north-facing arm; the blockstate rotates it), exactly like fences and panes. Units 1/16 block."""
from PIL import ImageDraw

from .model import Model
from .sheet import Sheet, shade, screw


def paint(seed=41):
    s = Sheet("queue", seed, size=128)
    s.region("steel", 0, 0, 5, 5)
    s.region("graphite", 5, 0, 4, 5)
    s.region("rubber", 9, 0, 3, 2)
    s.region("cap_top", 12, 0, 3, 3)
    s.region("belt", 9, 2, 3, 3)          # webbing: dark graphite with a pale woven edge and a repeating chevron
    s.region("glass", 0, 5, 6, 8)
    s.region("glass_edge", 12, 3, 1, 1)
    s.region("frost", 6, 5, 6, 3)
    s.region("label", 12, 4, 3, 1)
    s.fill_noise("steel", (172, 177, 184), jitter=2, streak=5)
    s.gradient("steel", 6, -8)
    s.fill_noise("graphite", (44, 47, 52), jitter=2, streak=1)
    s.fill_noise("rubber", (20, 21, 23), jitter=2)
    s.fill_noise("cap_top", (150, 155, 162), jitter=2, streak=4)
    s.fill_noise("glass_edge", (120, 170, 180), jitter=3, alpha=205)
    d = s.draw()
    # belt webbing
    x0, y0, x1, y1 = s.box("belt")
    s.fill_noise("belt", (34, 37, 42), jitter=2)
    # plain continuous webbing: one flat dark tone with a single fine pale edge line (no repeating pattern)
    d.rectangle([x0, y0, x1 - 1, y0], fill=(96, 104, 112, 255))
    # glass
    gx0, gy0, gx1, gy1 = s.box("glass")
    px = s.img.load()
    for y in range(gy0, gy1):
        for x in range(gx0, gx1):
            a = 56 + (y - gy0) // 8
            r, g, b = 170, 214, 222
            diag = ((x - gx0) * 2 + (y - gy0)) % 70
            if diag < 5:
                a += 40
                r, g, b = 235, 248, 250
            px[x, y] = (r, g, b, a)
    fx0, fy0, fx1, fy1 = s.box("frost")
    for y in range(fy0, fy1):
        for x in range(fx0, fx1):
            px[x, y] = (236, 244, 246, 150)
    d.rectangle([fx0, fy0, fx1 - 1, fy0], fill=(246, 250, 250, 200))
    d.rectangle([fx0, fy1 - 1, fx1 - 1, fy1 - 1], fill=(246, 250, 250, 200))
    # service label (blank plate, no text)
    x0, y0, x1, y1 = s.box("label")
    s.fill_noise("label", (214, 217, 222), jitter=2)
    d.rectangle([x0, y0, x1 - 1, y1 - 1], outline=(110, 114, 120, 255))
    return s


def model():
    s = paint()
    m = Model("queue", s)
    m.options["note"] = "Queue stanchion and glass partition: centre post + one arm per connected side (arms authored for the NORTH side)."

    # ---------------------------------------------------------------- belt stanchion
    # retractable-belt stanchion: low flared disc foot, slim pole, small cassette head, thin belt with a clip
    # low flared octagonal foot: four bars (0, 45, 90, 135 degrees) of length 2a and width 2a*tan(22.5) union into a regular octagon
    def octagon(tag, a, y0, y1, region):
        w = a * 0.8284
        m.box(f"post_core/{tag}_0", (8 - a, y0, 8 - w / 2), (8 + a, y1, 8 + w / 2), region)
        m.box(f"post_core/{tag}_90", (8 - w / 2, y0 + 0.01, 8 - a), (8 + w / 2, y1 + 0.01, 8 + a), region)
        m.box(f"post_core/{tag}_45", (8 - a, y0 + 0.02, 8 - w / 2), (8 + a, y1 + 0.02, 8 + w / 2), region, rot=("y", 45, (8, 0, 8)))
        m.box(f"post_core/{tag}_135", (8 - a, y0 + 0.03, 8 - w / 2), (8 + a, y1 + 0.03, 8 + w / 2), region, rot=("y", -45, (8, 0, 8)))
    octagon("foot", 4.4, 0, 0.6, "graphite")
    octagon("foot_top", 2.7, 0.6, 1.1, "steel")
    m.box("post_core/foot_neck", (6.6, 1.1, 6.6), (9.4, 1.9, 9.4), "steel")
    m.box("post_core/pole", (7.4, 1.9, 7.4), (8.6, 19.0, 8.6), "steel")
    m.box("post_core/collar", (7.1, 12.0, 7.1), (8.9, 12.6, 8.9), "graphite")
    m.box("post_core/cassette", (6.8, 17.4, 6.8), (9.2, 19.8, 9.2), "graphite")
    m.box("post_core/cassette_slot", (7.1, 18.2, 6.6), (8.9, 18.9, 6.8), "rubber", {"north": "rubber", "south": None, "east": None, "west": None, "up": None, "down": None})
    m.box("post_core/cap", (7.2, 19.8, 7.2), (8.8, 20.4, 8.8), "steel", {"up": "cap_top"})
    m.box("post_arm/belt", (7.8, 17.8, 0), (8.2, 19.0, 6.8), "belt", {"east": "belt", "west": "belt", "up": "belt", "down": "belt", "north": None, "south": None}, fit=("east", "west", "up", "down"))

    # ---------------------------------------------------------------- glass partition
    m.box("partition_core/foot", (6.2, 0, 6.2), (9.8, 0.6, 9.8), "graphite")
    m.box("partition_core/post", (7.1, 0.6, 7.1), (8.9, 23.0, 8.9), "steel")
    m.box("partition_core/cap", (6.9, 23.0, 6.9), (9.1, 23.5, 9.1), "graphite", {"up": "cap_top"})
    m.box("partition_arm/pane", (7.6, 1.2, 0), (8.4, 22.6, 7.1), "glass",
          {"east": "glass_edge", "west": "glass_edge", "up": "glass_edge", "down": "glass_edge", "north": "glass_edge", "south": None})
    m.box("partition_arm/frost_east", (8.4, 10.2, 0), (8.45, 12.6, 7.1), "frost", {"east": "frost", "north": None, "south": None, "west": None, "up": None, "down": None})
    m.box("partition_arm/frost_west", (7.55, 10.2, 0), (7.6, 12.6, 7.1), "frost", {"west": "frost", "north": None, "south": None, "east": None, "up": None, "down": None})
    m.box("partition_arm/top_rail", (7.3, 22.6, 0), (8.7, 23.0, 7.1), "steel")
    m.box("partition_arm/bottom_rail", (7.3, 0.6, 0), (8.7, 1.2, 7.1), "graphite")

    # Stacked partitions. A partition is 1.5 blocks tall, so a second one placed on top used to overlap the first one's upper half
    # in the very same plane and the glass flickered (z-fighting). When another partition is directly above (`up`) and/or below
    # (`down`) the block picks a variant that stays inside its own cell, so a stack is one continuous run with nothing coplanar:
    #   lo  = has one above   : foot ... up to the top of its own cell (no cap, no top rail)
    #   mid = above and below : whole cell, no foot/cap/rails
    #   hi  = has one below   : from the cell floor up to the usual 1.5 blocks (no foot/bottom rail)
    # The end faces that would touch the neighbour (up of lo/mid, down of mid/hi) are left out.
    open_up, open_down = {"up": None}, {"down": None}
    for tag, post_from, post_to, foot, cap, faces in (("lo", 0.6, 16.0, True, False, open_up), ("mid", 0.0, 16.0, False, False, {"up": None, "down": None}),
                                                       ("hi", 0.0, 23.0, False, True, open_down)):
        if foot:
            m.box(f"partition_core_{tag}/foot", (6.2, 0, 6.2), (9.8, 0.6, 9.8), "graphite")
        m.box(f"partition_core_{tag}/post", (7.1, post_from, 7.1), (8.9, post_to, 8.9), "steel", faces)
        if cap:
            m.box(f"partition_core_{tag}/cap", (6.9, 23.0, 6.9), (9.1, 23.5, 9.1), "graphite", {"up": "cap_top"})
        pane_from = 1.2 if tag == "lo" else 0.0
        pane_to = 22.6 if tag == "hi" else 16.0
        edge = {"east": "glass_edge", "west": "glass_edge", "up": "glass_edge", "down": "glass_edge", "north": "glass_edge", "south": None}
        edge.update(faces)
        m.box(f"partition_arm_{tag}/pane", (7.6, pane_from, 0), (8.4, pane_to, 7.1), "glass", edge)
        if tag == "lo":
            m.box("partition_arm_lo/frost_east", (8.4, 10.2, 0), (8.45, 12.6, 7.1), "frost", {"east": "frost", "north": None, "south": None, "west": None, "up": None, "down": None})
            m.box("partition_arm_lo/frost_west", (7.55, 10.2, 0), (7.6, 12.6, 7.1), "frost", {"west": "frost", "north": None, "south": None, "east": None, "up": None, "down": None})
            m.box("partition_arm_lo/bottom_rail", (7.3, 0.6, 0), (8.7, 1.2, 7.1), "graphite")
        if tag == "hi":
            m.box("partition_arm_hi/top_rail", (7.3, 22.6, 0), (8.7, 23.0, 7.1), "steel")

    # Partition standing on a cell edge (BlockConnecting.Offset): the wall of a gate lane is flush with the door housings, whose outer
    # face is the cell boundary, instead of half a block away in the middle of its cell. Authored for the NORTH edge, wall running along
    # X (centre line 0.9 from the edge: post 1.8 flush with the edge, pane 0.8 thick, rails 1.4); the blockstate turns it to the other
    # edges. One east arm and one west arm (a turned model cannot be mirrored); only these two exist, never one towards the edge.
    m.box("partition_core_off/foot", (6.2, 0, 0), (9.8, 0.6, 2.7), "graphite")
    m.box("partition_core_off/post", (7.1, 0.6, 0), (8.9, 23.0, 1.8), "steel")
    m.box("partition_core_off/cap", (6.9, 23.0, 0), (9.1, 23.5, 2.0), "graphite", {"up": "cap_top"})
    for side, x0, x1, inner in (("e", 8.9, 16.0, "west"), ("w", 0.0, 7.1, "east")):
        a = f"partition_arm_off_{side}"
        m.box(f"{a}/pane", (x0, 1.2, 0.5), (x1, 22.6, 1.3), "glass", {"east": "glass_edge", "west": "glass_edge", "up": "glass_edge", "down": "glass_edge",
                                                                      "north": "glass_edge", "south": "glass_edge", inner: None})
        m.box(f"{a}/frost_south", (x0, 10.2, 1.3), (x1, 12.6, 1.35), "frost", {"south": "frost", "north": None, "east": None, "west": None, "up": None, "down": None})
        m.box(f"{a}/frost_north", (x0, 10.2, 0.45), (x1, 12.6, 0.5), "frost", {"north": "frost", "south": None, "east": None, "west": None, "up": None, "down": None})
        m.box(f"{a}/top_rail", (x0, 22.6, 0.2), (x1, 23.0, 1.6), "steel")
        m.box(f"{a}/bottom_rail", (x0, 0.6, 0.2), (x1, 1.2, 1.6), "graphite")

    gui = {"rotation": [30, 225, 0], "translation": [0, -2, 0], "scale": [0.7, 0.7, 0.7]}
    disp = {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    m.options["outputs"] = {
        "queue_post_core": {"include": ["post_core/*"]},
        "queue_post_arm": {"include": ["post_arm/*"]},
        "queue_post_item": {"include": ["post_core/*", "post_arm/*"], "display": disp},
        "glass_partition_core": {"include": ["partition_core/*"]},
        "glass_partition_arm": {"include": ["partition_arm/*"], "render_type": "minecraft:translucent"},
        **{f"glass_partition_{part}_{t}": {"include": [f"partition_{part}_{t}/*"], **({"render_type": "minecraft:translucent"} if part == "arm" else {})}
           for part in ("core", "arm") for t in ("lo", "mid", "hi")},
        "glass_partition_core_off": {"include": ["partition_core_off/*"]},
        **{f"glass_partition_arm_off_{t}": {"include": [f"partition_arm_off_{t}/*"], "render_type": "minecraft:translucent"} for t in ("e", "w")},
        "glass_partition_item": {"include": ["partition_core/*", "partition_arm/*"], "render_type": "minecraft:translucent", "display": disp},
    }
    return m
