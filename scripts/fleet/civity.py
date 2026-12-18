#!/usr/bin/env python3
"""CAF Civity diesel units (Class 196 West Midlands Railway, Class 197 Transport for Wales) for MTR 4.

    python3 scripts/fleet/civity.py --preview   # build/fleet-preview/civity_<class>.png, for design review

Source: GB Trains' indicative side drawings at 10 px per metre ("Drawing: GB Trains, gbtrains.uk, CC BY 4.0"), rasterised at 80 px
per metre into assets-src/fleet/civity/. The SVGs are structured: each car is a group with a body clip path, each doorway a clip
path holding two sliding leaves, and each wheel a <use>. Car extents, doors and bogie centres come from that structure; the side
livery comes from the raster. The flat cab front, its texture, the lower cowl and the underframe are modelled here.
"""
import argparse, math, re, sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
import e320
import trainlib as tl

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "assets-src/fleet/civity"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
U = 8.0   # raster pixels per SVG unit (SVG units are 0.1 m; the raster is 80 px per metre)

CLASSES = {
    # front colours read from photographs (reference only): the 196 front is all orange with a black gangway door; the 197 front is
    # light grey with a red gangway door, under a red roof band
    "196": {"name": "West Midlands Railway Class 196", "front": (232, 104, 28), "roof_band": (232, 104, 28), "gangway_door": (30, 32, 36),
            "wordmark": ["West Midlands Railway"], "ink": (255, 255, 255)},
    "197": {"name": "Transport for Wales Class 197", "front": (226, 228, 230), "roof_band": (222, 52, 50), "gangway_door": (214, 40, 40),
            "wordmark": ["Trafnidiaeth Cymru", "Transport for Wales"], "ink": (200, 16, 46)},
}


class Drawing:
    """The structure of a GB Trains SVG: cars (raster columns, mirrored or not), door leaves and wheels, all in raster pixels."""

    def __init__(self, cls, src=SRC, y_body=50.47):
        """`y_body`: SVG y of the body's underside (below it, the underframe); None takes each car's lowest body outline."""
        s = (src / f"{cls}.svg").read_text()
        self.vb = [float(v) for v in re.search(r'viewBox="([^"]+)"', s).group(1).split()]
        self.img = np.asarray(Image.open(src / f"{cls}_side_x8.png").convert("RGB")).astype(int)
        self.rail = int(round((60.0 - self.vb[1]) * U))
        self.cars = []
        for m in re.finditer(r'<g transform="translate\(([\d.]+) 0\)( scale\(-1 1\))?">\s*<g id="(tg-[^"]+)">', s):
            tx, mirrored, gid = float(m.group(1)), bool(m.group(2)), m.group(3)
            end = s.find('<g transform="translate(', m.end())
            block = s[m.end():end if end > 0 else len(s)]
            body_id = re.search(r'clip-path="url\(#(body-[^)]+)\)"', block).group(1)
            body = re.search(rf'<clipPath id="{body_id}"[^>]*>\s*<path d="([^"]+)"', s).group(1)
            bx = [float(a) for a, _ in re.findall(r'(-?[\d.]+),(-?[\d.]+)', body)]
            by = [float(b) for _, b in re.findall(r'(-?[\d.]+),(-?[\d.]+)', body)]
            doors = []
            for did in re.findall(r'clip-path="url\(#(door-[^)]+)\)"', block):
                d = re.search(rf'<clipPath id="{did}"[^>]*>\s*<path d="([^"]+)"', s).group(1)
                dx = [float(a) for a, _ in re.findall(r'(-?[\d.]+),(-?[\d.]+)', d)]
                dy = [float(b) for _, b in re.findall(r'(-?[\d.]+),(-?[\d.]+)', d)]
                g = s.find(f'<g clip-path="url(#{did})">')
                slides = [float(v) for v in re.findall(r'class="leaf" style="--slide:([-\d.]+)px"', s[g:s.find("<clipPath", g + 10)])]
                doors.append((min(dx), max(dx), min(dy), max(dy), slides))
            wheels = sorted(float(x) for x in re.findall(r'<use class="tx" href="#[^"]+" x="([\d.]+)"', block))
            self.cars.append({"tx": tx, "mirrored": mirrored, "x0": min(bx), "x1": max(bx), "y_top": min(by), "y_body": max(by) if y_body is None else y_body,
                              "y_bottom": max(by), "doors": doors, "wheels": wheels})

    def row(self, y):
        return (y - self.vb[1]) * U

    def cols(self, car):
        """Raster columns of a car's body, left to right as drawn."""
        a, b = car["tx"] + car["x0"], car["tx"] + car["x1"]
        if car["mirrored"]:
            a, b = car["tx"] - car["x1"], car["tx"] - car["x0"]
        return int(round(a * U)), int(round(b * U))


class CivityCar(e320.Car):
    HALF_W = 1.37        # 2.74 m wide body
    NOSE_LEN = 1.4       # the cab's plan rounds off over its last 1.4 m
    TIP = 0.0
    PROFILE = [(0.97, 0.0), (0.995, 0.05), (1.0, 0.16), (1.0, 0.66), (0.99, 0.78), (0.96, 0.86), (0.88, 0.93), (0.66, 0.975), (0.34, 0.995), (0.0, 1.0)]
    ROOF_FROM = 6

    def __init__(self, drawing, car, cab, cls):
        self.d, self.car, self.cls = drawing, car, cls
        self.RAIL = drawing.rail
        self.BODY_BOTTOM = int(round(drawing.row(car["y_body"])))
        c0, c1 = drawing.cols(car)
        self.img, self.c0, self.c1, self.cab = drawing.img, c0, c1, cab
        self.length = (c1 - c0) / self.PX
        self.top, self.bottom = self.silhouette()
        # doors as (start, end) raster columns relative to c0, and the leaves' split
        self.doors = sorted((int(round((car["tx"] + x0) * U)) - c0, int(round((car["tx"] + x1) * U)) - c0) for x0, x1, _, _, _ in car["doors"])
        self.door_rows = (int(round(drawing.row(car["doors"][0][2]))), int(round(drawing.row(car["doors"][0][3]))))

    def silhouette(self):
        nonwhite = self.img[:self.BODY_BOTTOM + 1].sum(axis=2) < 740
        top, bottom = [], []
        for c in range(self.c0, self.c1):
            rows = np.nonzero(nonwhite[:, c])[0]
            top.append(int(rows[0]) if len(rows) else self.BODY_BOTTOM - 1)
            bottom.append(self.BODY_BOTTOM)
        return np.array(top), np.array(bottom)

    def half_width(self, z):
        if not self.cab:
            return self.HALF_W
        d = z + self.length / 2
        t = min(max(d / self.NOSE_LEN, 0.0), 1.0)
        return self.HALF_W * (0.86 + 0.14 * math.sqrt(1 - (1 - t) ** 2))

    def tip(self, d):
        return 1.0

    def section(self, z):
        yb, yt = self.heights(z)
        return tl.section_points(self.half_width(z), yb, yt, self.PROFILE)

    def stations(self):
        L = self.length
        zs, z = [], -L / 2
        while z < L / 2:
            zs.append(z)
            z += 0.1 if (self.cab and z < -L / 2 + self.NOSE_LEN + 0.3) else 0.4
        return zs + [L / 2]

    # ------------------------------------------------------------------------------------------ texture

    def texture(self, doorways=True):
        w = self.c1 - self.c0
        side = Image.fromarray(self.img[:self.TEX_H, self.c0:self.c1].clip(0, 255).astype(np.uint8)).crop((0, 0, w, self.PLAN_Y))
        atlas = Image.new("RGB", (w, self.TEX_H), (190, 192, 194))
        atlas.paste(side, (0, 0))
        d = ImageDraw.Draw(atlas)
        if doorways:
            r0, r1 = self.door_rows
            for s, e in self.doors:
                d.rectangle((s + 3, r0 + 3, e - 3, r1 - 2), fill=(40, 42, 48))
        mid = w // 2
        t = int(self.top[mid])
        roof = tuple(int(v) for v in np.median(self.img[t + 7:t + 13, self.c0 + mid:self.c0 + mid + 40].reshape(-1, 3), axis=0))
        d.rectangle((0, self.PLAN_Y, w, self.TEX_H), fill=roof)
        return atlas.resize((self.TEX_W, self.TEX_H), Image.LANCZOS)

    def front_texture(self):
        """The cab front face, flat: two windscreens either side of the gangway, a destination display, the roof band."""
        spec = CLASSES[self.cls]
        W, H = 512, 640
        im = Image.new("RGB", (W, H), spec["front"])
        d = ImageDraw.Draw(im)
        yb, yt = self.heights(-self.length / 2 + 0.05)
        Y = lambda m: max(0, int(H - (m - yb) / (yt - yb) * H))
        X = lambda f: int((f * 0.5 + 0.5) * W)
        d.rectangle((0, 0, W, Y(3.48)), fill=spec["roof_band"])
        for sgn in (-1, 1):
            xa, xb = sorted((X(sgn * 0.42), X(sgn * 0.90)))
            d.rounded_rectangle((xa, Y(3.38), xb, Y(2.12)), 14, fill=(18, 22, 28))               # windscreen
            d.rounded_rectangle((xa + 8, Y(3.33), xb - 8, Y(3.13)), 4, fill=(12, 12, 12))       # destination display
            d.line((xa + 16, Y(2.18), xb - 30, Y(2.60)), fill=(10, 10, 10), width=5)          # wiper
        d.rectangle((X(-0.06) + 2, Y(3.30), X(0.06) - 2, Y(3.26)), fill=(250, 250, 240))
        return im

    def lamp_texture(self):
        """A headlight cluster: black housing, two white lamps and a red tail lamp."""
        im = Image.new("RGB", (128, 64), (14, 15, 17))
        d = ImageDraw.Draw(im)
        d.ellipse((24, 14, 58, 48), fill=(236, 238, 232)); d.ellipse((28, 18, 54, 44), fill=(252, 252, 246))
        d.ellipse((64, 18, 90, 44), fill=(236, 238, 232))
        d.ellipse((96, 24, 112, 40), fill=(190, 30, 24))
        return im

    def underframe_texture(self):
        """The drawing's underframe strip (below the body, above the wheel tops) for the equipment boxes."""
        r0, r1 = self.BODY_BOTTOM, int(round(self.d.row(55.8)))
        return Image.fromarray(self.img[r0:r1, self.c0:self.c1].clip(0, 255).astype(np.uint8))

    BRAND_Z, BRAND_Y = 2.3, 1.55   # decal: start (m from the cab end) and bottom (m above rail)

    def brand_texture(self):
        """The operator's name, one line per language, on the side colour behind the decal."""
        spec = CLASSES[self.cls]
        f = ImageFont.truetype(str(FONT), 34, layout_engine=ImageFont.Layout.BASIC)
        lines = spec["wordmark"]
        w = int(max(f.getlength(t) for t in lines)) + 16
        h = 44 * len(lines) + 4
        col = int(round(self.BRAND_Z * self.PX)) + 8
        row = int(round(self.RAIL - (self.BRAND_Y + 0.05) * self.PX))
        under = tuple(int(v) for v in self.img[row, self.c0 + col])
        im = Image.new("RGB", (w, h), under)
        d = ImageDraw.Draw(im)
        for i, t in enumerate(lines):
            d.text((8, 24 + 44 * i), t, font=f, fill=spec["ink"], anchor="lm")
        return im

    # ------------------------------------------------------------------------------------------ mesh

    def mesh(self):
        m = tl.Mesh()
        zs = self.stations()
        tl.loft(m, "body", "body", zs, self.section, self.uv, cap_start=None if self.cab else ("dark", (0.5, 0.995)), cap_end=("dark", (0.5, 0.995)))
        if self.cab:
            self.add_front(m, zs[0])
            self.add_cab_details(m, zs[0])
            self.add_brand(m)
        self.add_doors(m)
        for z_end, outward in ((self.length / 2, 1),) + (() if self.cab else ((-self.length / 2, -1),)):
            tl.bellows(m, z_end, outward, GAP, 0.75, 1.15, 3.45)
        self.add_steps(m)
        self.add_roof_pods(m)
        self.add_underframe(m)
        for bz in self.bogie_positions():
            self.bogie(m, bz)
        return m

    def add_front(self, m, z):
        ring = self.section(z)
        yb, yt = self.heights(z)
        hw = self.half_width(z)
        uv = lambda p: ((p[0] / hw) * 0.5 + 0.5, (yt - p[1]) / (yt - yb))
        cy = sum(p[1] for p in ring) / len(ring)
        cen = ((0.0, cy - tl.Y0, z), uv((0.0, cy)))
        for i in range(len(ring)):
            p, q = ring[i], ring[(i + 1) % len(ring)]
            m.tri("body", "front", cen, ((p[0], p[1] - tl.Y0, z), uv(p)), ((q[0], q[1] - tl.Y0, z), uv(q)))

    def add_cab_details(self, m, z0):
        """Gangway frame and door, headlight clusters, coupler, the lower legs and the dark recess between them."""
        hw = self.half_width(z0)
        yb = (self.RAIL - self.BODY_BOTTOM) / self.PX
        full = (0.0, 0.0, 1.0, 1.0)
        # gangway: a black frame standing 0.14 m proud, nearly full height, with its door panel set into it
        tl.box(m, "cab", "gangway", -0.36 * hw, yb + 0.15, z0 - 0.14, 0.36 * hw, 3.70, z0 + 0.02, full)
        tl.box(m, "cab", "gangway_door", -0.27 * hw, yb + 0.32, z0 - 0.155, 0.27 * hw, 3.52, z0 - 0.13, full)
        tl.box(m, "cab", "lamp_white", -0.04, 3.58, z0 - 0.17, 0.04, 3.66, z0 - 0.13, full)          # top marker light
        # headlight clusters under each windscreen, slightly proud
        for sgn in (-1, 1):
            xa, xb = sorted((sgn * 0.46 * hw, sgn * 0.88 * hw))
            tl.box(m, "cab", "lamp", xa, 1.62, z0 - 0.05, xb, 1.92, z0 + 0.02, full)
        # coupler (Dellner) under the gangway
        tl.box(m, "cab", "dark", -0.10, 0.92, z0 - 0.62, 0.10, 1.06, z0, full)                     # shank
        tl.box(m, "cab", "coupler", -0.22, 0.80, z0 - 0.78, 0.22, 1.16, z0 - 0.58, full)            # head
        # below the body: two legs in the front colour either side of a dark recess
        for sgn in (-1, 1):
            xa, xb = sorted((sgn * 0.40 * hw, sgn * 0.93 * hw))
            tl.box(m, "cab", "front_body", xa, 0.45, z0 + 0.04, xb, yb + 0.02, z0 + 1.3, full)
        tl.box(m, "cab", "dark", -0.40 * hw, 0.55, z0 + 0.25, 0.40 * hw, yb + 0.02, z0 + 1.3, (0.0, 0.99, 0.01, 1.0))

    def add_steps(self, m):
        """A step board under each doorway, yellow-edged, on both sides."""
        hw = self.HALF_W
        yb = (self.RAIL - self.BODY_BOTTOM) / self.PX
        for s_, e_ in self.doors:
            za, zb = s_ / self.PX - self.length / 2, e_ / self.PX - self.length / 2
            for sgn in (-1, 1):
                xa, xb = sorted((sgn * (hw - 0.05), sgn * (hw + 0.10)))
                tl.box(m, "steps", "step", xa, yb - 0.09, za + 0.05, xb, yb - 0.04, zb - 0.05, (0.0, 0.0, 1.0, 1.0))

    def add_roof_pods(self, m):
        """Air-conditioning pods on the roof, as on the real cars: one over each saloon end, set in from the ends."""
        L = self.length
        for zc in (-L / 2 + (6.5 if self.cab else 4.5), L / 2 - 4.5):
            yt = self.heights(zc)[1]
            tl.box(m, "roof", "pod", -0.85, yt - 0.06, zc - 1.5, 0.85, yt + 0.22, zc + 1.5, (0.0, 0.0, 1.0, 1.0))
            tl.box(m, "roof", "pod_grille", -0.6, yt + 0.22, zc - 1.1, 0.6, yt + 0.24, zc + 1.1, (0.0, 0.0, 1.0, 1.0))

    def add_brand(self, m):
        bt = self.brand_texture()
        height = 0.22 * bt.height / 48
        length = height * bt.width / bt.height
        z0 = -self.length / 2 + self.BRAND_Z
        y0 = self.BRAND_Y - tl.Y0
        x = self.HALF_W + 0.012
        m.quad("body", "brand", ((x, y0, z0 + length), (0, 1)), ((x, y0, z0), (1, 1)), ((x, y0 + height, z0), (1, 0)), ((x, y0 + height, z0 + length), (0, 0)))
        m.quad("body", "brand", ((-x, y0, z0), (0, 1)), ((-x, y0, z0 + length), (1, 1)), ((-x, y0 + height, z0 + length), (1, 0)), ((-x, y0 + height, z0), (0, 0)))

    def add_doors(self, m):
        """Bi-parting doors: two leaves per doorway, each its own group, sliding apart (see leaf_slide)."""
        r0, r1 = self.door_rows
        ya, yb = (self.RAIL - r1) / self.PX, (self.RAIL - r0) / self.PX
        w = self.c1 - self.c0
        va, vb = r0 / self.TEX_H, r1 / self.TEX_H
        for sign in (1, -1):
            x = sign * (self.HALF_W + 0.012)
            P = lambda z, y: (x, y - tl.Y0, z)
            for s, e in self.doors:
                mid = (s + e) / 2
                for half, (a, b) in (("a", (s, mid)), ("b", (mid, e))):
                    za, zb = a / self.PX - self.length / 2, b / self.PX - self.length / 2
                    ua, ub = a / w, b / w
                    g = f"door{'+' if sign > 0 else '-'}{s}{half}"
                    if sign < 0:
                        m.quad(g, "leaf", (P(za, ya), (ua, vb)), (P(zb, ya), (ub, vb)), (P(zb, yb), (ub, va)), (P(za, yb), (ua, va)))
                    else:
                        m.quad(g, "leaf", (P(zb, ya), (ub, vb)), (P(za, ya), (ua, vb)), (P(za, yb), (ua, va)), (P(zb, yb), (ub, va)))

    @staticmethod
    def leaf_slide(group, zc):
        return -1 if group.endswith("a") else 1

    def equipment_runs(self):
        """Runs of underframe equipment along the car, from the drawing's strip below the body: (z start, z end, bottom height)."""
        r0 = self.BODY_BOTTOM + 2
        strip = self.img[r0:int(round(self.d.row(55.8))), self.c0:self.c1]
        drawn = strip.sum(axis=2) < 700                     # non-background pixels per column
        depth = [int(np.nonzero(col)[0].max()) if col.any() else -1 for col in drawn.T]
        runs, start = [], None
        for i, dep in enumerate(depth + [-1]):
            if dep > 6 and start is None:
                start, deepest = i, dep
            elif dep > 6:
                deepest = max(deepest, dep)
            if dep <= 6 and start is not None:
                if i - start > 12:
                    runs.append((start / self.PX - self.length / 2, i / self.PX - self.length / 2, (self.RAIL - (r0 + deepest)) / self.PX))
                start = None
        return runs

    def add_underframe(self, m):
        """Equipment boxes under the floor between the bogies, each as deep as drawn, carrying the drawing's underframe texture."""
        yb = (self.RAIL - self.BODY_BOTTOM) / self.PX
        b = self.bogie_positions()
        w = self.c1 - self.c0
        hw = self.HALF_W - 0.14
        r0, r1 = self.BODY_BOTTOM, int(round(self.d.row(55.8)))
        for za, zb, ylo in self.equipment_runs():
            za, zb = max(za, b[0] + 1.75), min(zb, b[1] - 1.75)
            if zb - za < 0.2:
                continue
            ua, ub = (za + self.length / 2) * self.PX / w, (zb + self.length / 2) * self.PX / w
            vlo = (self.RAIL - ylo * self.PX - r0) / (r1 - r0)
            for sgn in (1, -1):
                x = sgn * hw
                P = lambda z, y: (x, y - tl.Y0, z)
                if sgn > 0:
                    m.quad("underframe", "under", (P(zb, ylo), (ub, vlo)), (P(za, ylo), (ua, vlo)), (P(za, yb), (ua, 0)), (P(zb, yb), (ub, 0)))
                else:
                    m.quad("underframe", "under", (P(za, ylo), (ua, vlo)), (P(zb, ylo), (ub, vlo)), (P(zb, yb), (ub, 0)), (P(za, yb), (ua, 0)))
            tl.box(m, "underframe", "dark", -hw, ylo, za, hw, ylo + 0.01, zb, (0.0, 0.99, 0.01, 1.0))
            for z in (za, zb):   # box ends
                tl.box(m, "underframe", "dark", -hw, ylo, z - 0.005, hw, yb, z + 0.005, (0.0, 0.99, 0.01, 1.0))

    def bogie_positions(self):
        L = self.length
        wheels = self.car["wheels"]
        centres = [(wheels[0] + wheels[1]) / 2, (wheels[2] + wheels[3]) / 2]
        return [(c - self.car["x0"]) / 10 - L / 2 for c in centres]


def build(cls):
    d = Drawing(cls)
    cab = CivityCar(d, d.cars[0], True, cls)
    mid = CivityCar(d, d.cars[1], False, cls)
    return d, {"cab": cab, "mid": mid}


def materials(car, cls):
    dark = Image.new("RGB", (8, 8), (40, 42, 46))
    return {"body": car.texture(), "leaf": car.texture(doorways=False), "dark": dark, "wheel": Image.new("RGB", (8, 8), (90, 92, 96)),
            "underframe": dark, "front": car.front_texture(), "front_body": Image.new("RGB", (8, 8), CLASSES[cls]["front"]),
            "gangway": Image.new("RGB", (8, 8), (24, 25, 28)), "gangway_door": Image.new("RGB", (8, 8), CLASSES[cls]["gangway_door"]),
            "lamp": car.lamp_texture(), "lamp_white": Image.new("RGB", (8, 8), (250, 250, 240)), "coupler": Image.new("RGB", (8, 8), (70, 72, 76)),
            "step": step_texture(), "pod": Image.new("RGB", (8, 8), (150, 154, 158)), "pod_grille": Image.new("RGB", (8, 8), (60, 62, 66)),
            "under": car.underframe_texture(), "brand": car.brand_texture(), "bellows": tl.bellows_texture()}


def step_texture():
    im = Image.new("RGB", (16, 16), (40, 42, 46))
    ImageDraw.Draw(im).rectangle((0, 0, 15, 3), fill=(250, 200, 0))
    return im


NS = "borderlink_fleet"
SOUND = "class_802"   # MTR's built-in legacy sounds of a modern British bi-mode unit (diesel running)
GAP = 0.25            # coupling padding at each gangway end


def generate(out, cls):
    """Write one Civity class's models and textures under `out`; return its MTR vehicle entries."""
    d, cars = build(cls)
    key = f"class{cls}"
    folder = out / "assets" / NS / key
    folder.mkdir(parents=True, exist_ok=True)
    ref = lambda name: f"{NS}:{key}/{name}"
    spec = CLASSES[cls]
    written = {}
    for k, car in cars.items():
        for mat, im in materials(car, cls).items():
            name = f"{k}_{mat}.png" if mat in ("body", "leaf", "front", "under", "brand", "lamp") else f"{mat}.png"
            if name not in written:
                im.save(folder / name)
                written[name] = True
    gangway = {f"gangway{a}{b}Resource": ref("gangway.png") for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")}
    gangway.update({f"barrier{a}{b}Resource": "" for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")})
    gangway.update({"gangwayWidth": 1.4, "gangwayHeight": 2.2, "gangwayYOffset": 1.0, "gangwayZOffset": 0.5,
                    "barrierWidth": 2.25, "barrierHeight": 1.0, "barrierYOffset": 1.25, "barrierZOffset": 0.25})
    cab, mid = cars["cab"], cars["mid"]
    models = {"cab": (cab, cab.mesh().mirrored_z(), True, False), "cab_back": (cab, cab.mesh(), False, True), "intermediate": (mid, mid.mesh(), False, False)}
    names = {"cab": "Forwards", "cab_back": "Backwards", "intermediate": "Intermediate"}
    vehicles = []
    for model, (car, mesh, front, back) in models.items():
        k = "cab" if car is cab else "mid"
        mesh, doors = tl.door_groups(mesh, slide=(lambda g, zc, f=front: -CivityCar.leaf_slide(g, zc) if f else CivityCar.leaf_slide(g, zc)))
        used = {m for tris in mesh.groups.values() for m, _ in tris}
        mats = {m: (f"{k}_{m}.png" if m in ("body", "leaf", "front", "under", "brand", "lamp") else f"{m}.png") for m in used}
        tl.write_obj(mesh, folder / f"{model}.obj", folder / f"{model}.mtl", f"{model}.mtl", mats)
        write_json(folder / f"{model}_properties.json", tl.model_properties(mesh, doors, gangway))
        write_json(folder / f"{model}_positions.json", tl.POSITIONS)
        bogies = sorted(round(-z if front else z, 4) for z in car.bogie_positions())
        vehicles.append({
            "id": f"borderlink_{key}_{model}", "name": f"{spec['name']} ({names[model]})", "color": "%02X%02X%02X" % spec["front"],
            "transportMode": "TRAIN", "length": round(car.length, 4), "width": round(2 * car.HALF_W, 3),
            "bogie1Position": bogies[0], "bogie2Position": bogies[1],
            "couplingPadding1": 0.0 if front else GAP, "couplingPadding2": 0.0 if back else GAP,
            "description": "CAF Civity diesel unit: a cab at each end, intermediate cars between (the real units are 2 to 4 cars).",
            "wikipediaArticle": f"British_Rail_Class_{cls}", "tags": [],
            "models": [{"modelResource": ref(f"{model}.obj"), "textureResource": ref(f"{k}_body"), "modelPropertiesResource": ref(f"{model}_properties.json"),
                        "positionDefinitionsResource": ref(f"{model}_positions.json"), "flipTextureV": True}],
            "bogie1Models": [], "bogie2Models": [], "hasGangway1": False, "hasGangway2": False,   # bellows are modelled (tl.bellows)
            "hasBarrier1": False, "hasBarrier2": False,
            "legacyRiderOffset": 0.1, "bveSoundBaseResource": "", "legacySpeedSoundBaseResource": SOUND, "legacySpeedSoundCount": 117,
            "legacyUseAccelerationSoundsWhenCoasting": False, "legacyConstantPlaybackSpeed": False,
            "legacyDoorSoundBaseResource": SOUND, "legacyDoorCloseSoundTime": 0.0})
    return vehicles


def write_json(path, data):
    import json
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2, ensure_ascii=False) + "\n").encode())


def preview(cls):
    d, cars = build(cls)
    out = ROOT / "build/fleet-preview"
    out.mkdir(parents=True, exist_ok=True)
    print({k: (round(c.length, 2), [round(z, 2) for z in c.bogie_positions()], len(c.doors)) for k, c in cars.items()})
    cab, mid = cars["cab"], cars["mid"]
    cm, mm = cab.mesh(), mid.mesh()
    ct, mt = materials(cab, cls), materials(mid, cls)
    L = cab.length
    shots = [
        (cm, ct, (-1.0, 0.3, -1.1), (0, 2.0, -L / 2 + 5), 7.0),
        (cm, ct, (1.0, 0.15, 0.0), (0, 2.0, 0), 13.0),
        (cm, ct, (-0.35, 0.12, -1.0), (0, 1.9, -L / 2), 2.9),
        (mm, mt, (1.0, 0.35, 0.5), (0, 2.0, 0), 12.5),
    ]
    sheet = [tl.render(mesh, tex, dv, size=(1100, 460), centre=c, radius=r) for mesh, tex, dv, c, r in shots]
    S = Image.new("RGB", (1100, 460 * len(sheet)), (214, 222, 230))
    for i, im in enumerate(sheet):
        S.paste(im, (0, 460 * i))
    S.save(out / f"civity_{cls}.png")
    print(out / f"civity_{cls}.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", action="store_true")
    ap.add_argument("--cls", default="196", choices=sorted(CLASSES))
    a = ap.parse_args()
    if a.preview:
        preview(a.cls)
