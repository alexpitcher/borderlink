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
    for x in range(x0, x1, 6):                                   # repeating pale chevrons woven in the strap
        d.line([x, y0 + 8, x + 3, y0 + 12, x + 6, y0 + 8], fill=(150, 158, 166, 255), width=1)
    d.rectangle([x0, y0, x1 - 1, y0 + 1], fill=(120, 128, 136, 255))
    d.rectangle([x0, y1 - 2, x1 - 1, y1 - 1], fill=(120, 128, 136, 255))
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
            on = ((x // 2 + y // 2) % 2 == 0)
            px[x, y] = (236, 244, 246, 168 if on else 118)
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
    m.box("post_core/foot", (4.5, 0, 4.5), (11.5, 1.2, 11.5), "graphite")
    m.box("post_core/foot_ring", (5.2, 1.2, 5.2), (10.8, 1.9, 10.8), "steel")
    m.box("post_core/rubber_pad", (4.8, 0, 4.8), (11.2, 0.3, 11.2), "rubber")
    m.box("post_core/pole", (7, 1.9, 7), (9, 20.2, 9), "steel")
    m.box("post_core/cassette", (6.2, 15.4, 6.2), (9.8, 19.6, 9.8), "graphite")
    m.box("post_core/cassette_slot", (6.35, 16.6, 5.95), (9.65, 18.4, 6.2), "graphite", {"north": "label", "south": None, "east": None, "west": None, "up": None, "down": None})
    m.box("post_core/collar", (6.4, 13.2, 6.4), (9.6, 14.2, 9.6), "steel")
    m.box("post_core/cap", (6.4, 20.2, 6.4), (9.6, 21.6, 9.6), "graphite", {"up": "cap_top"})
    m.box("post_arm/belt", (7.55, 15.2, 0), (8.45, 18.8, 6.2), "belt", {"east": "belt", "west": "belt", "up": "belt", "down": "belt", "north": None, "south": None}, fit=("east", "west", "up", "down"))
    m.box("post_arm/clip", (7.0, 14.8, 0), (9.0, 19.2, 1.2), "graphite")
    m.box("post_arm/clip_pin", (7.7, 16.4, 1.2), (8.3, 17.6, 1.6), "steel")

    # ---------------------------------------------------------------- glass partition
    m.box("partition_core/foot", (5.8, 0, 5.8), (10.2, 1.0, 10.2), "graphite")
    m.box("partition_core/post", (6.6, 1.0, 6.6), (9.4, 23.0, 9.4), "steel")
    m.box("partition_core/cap", (6.4, 23.0, 6.4), (9.6, 24.0, 9.6), "graphite", {"up": "cap_top"})
    m.box("partition_arm/pane", (7.5, 2.0, 0), (8.5, 22.0, 6.6), "glass",
          {"east": "glass_edge", "west": "glass_edge", "up": "glass_edge", "down": "glass_edge", "north": "glass_edge", "south": None})
    m.box("partition_arm/frost_east", (8.5, 9.5, 0), (8.52, 13.5, 6.6), "frost", {"east": "frost", "north": None, "south": None, "west": None, "up": None, "down": None})
    m.box("partition_arm/frost_west", (7.48, 9.5, 0), (7.5, 13.5, 6.6), "frost", {"west": "frost", "north": None, "south": None, "east": None, "up": None, "down": None})
    m.box("partition_arm/top_rail", (7.0, 22.0, 0), (9.0, 23.0, 6.6), "steel")
    m.box("partition_arm/bottom_rail", (7.0, 1.0, 0), (9.0, 2.0, 6.6), "graphite")
    m.box("partition_arm/end_cap", (7.0, 1.0, 0), (9.0, 23.0, 0.5), "graphite")

    gui = {"rotation": [30, 225, 0], "translation": [0, -2, 0], "scale": [0.7, 0.7, 0.7]}
    disp = {"gui": gui, "ground": {"scale": [0.5, 0.5, 0.5]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]},
            "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}
    m.options["outputs"] = {
        "queue_post_core": {"include": ["post_core/*"]},
        "queue_post_arm": {"include": ["post_arm/*"]},
        "queue_post_item": {"include": ["post_core/*", "post_arm/*"], "display": disp},
        "glass_partition_core": {"include": ["partition_core/*"]},
        "glass_partition_arm": {"include": ["partition_arm/*"], "render_type": "minecraft:translucent"},
        "glass_partition_item": {"include": ["partition_core/*", "partition_arm/*"], "render_type": "minecraft:translucent", "display": disp},
    }
    return m
