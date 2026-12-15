#!/usr/bin/env python3
"""Alstom Citadis 302 tram (Nottingham Express Transit) for MTR 4.

    python3 scripts/fleet/tram.py --preview   # build/fleet-preview/tram_net_citadis.png, for design review

Source: GB Trains' indicative side drawing ("Drawing: GB Trains, gbtrains.uk, CC BY 4.0") in assets-src/fleet/tram/, read with
civity.Drawing: five modules (cab, intermediate, centre, intermediate, cab), doorways with their leaves and slides, body outlines.
The front (windscreen, roof cap, headlights, NET roundel, bumper), the nose plan, the pantograph and the roof equipment are modelled.

Articulation in MTR: each module is its own MTR car. The cab and centre modules ride on their own bogie (track points 1.8 m apart
about it); the intermediate modules hang between their neighbours, so their track points sit at their two ends.
"""
import argparse, math, sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
import civity
import trainlib as tl

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "assets-src/fleet/tram"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
NS = "borderlink_fleet"
KEY = "net_citadis"
NAME = "Nottingham Express Transit Citadis 302"
TEAL, WHITE, SILVER, GLASS = (31, 96, 100), (232, 234, 234), (160, 164, 169), (20, 24, 28)
GAP = 0.3            # half the 0.6 m between modules in the drawing: the bellows
HI = 2.5             # the textures come from a 200 px per metre raster, 2.5 times the 80 px per metre the geometry is measured in
_HI_IMG = None


def hi_raster():
    global _HI_IMG
    if _HI_IMG is None:
        _HI_IMG = np.asarray(Image.open(SRC / "net-citadis_side_x20.png").convert("RGB")).astype(np.uint8)
    return _HI_IMG


def glass_rects(car):
    """The drawing's glazing in one module: (x0, x1, y0, y1, is_door_glass) in SVG units, absolute (module offset applied)."""
    import re
    svg = (SRC / "net-citadis.svg").read_text()
    i = svg.index(f'<g transform="translate({car["tx"]:.2f} 0)')
    j = svg.find('<g transform="translate(', i + 10)
    out = []
    for x, y, w, h in re.findall(r'<rect class="tx" x="([-\d.]+)" y="([\d.]+)" width="([\d.]+)" height="([\d.]+)" rx', svg[i:j if j > 0 else len(svg)]):
        x, y, w, h = map(float, (x, y, w, h))
        if 33.0 <= y <= 35.0:
            out.append((car["tx"] + x, car["tx"] + x + w, y, y + h, h > 20))
    return out
WHEELBASE = 1.8
SOUND = "class_802"


class TramModule(civity.CivityCar):
    HALF_W = 1.2          # 2.40 m wide
    NOSE_LEN = 2.3        # the cab's plan rounds over its last 2.3 m
    PROFILE = [(0.93, 0.0), (0.985, 0.03), (1.0, 0.10), (1.0, 0.70), (0.985, 0.80), (0.95, 0.88), (0.86, 0.94), (0.66, 0.98), (0.34, 0.996), (0.0, 1.0)]
    ROOF_FROM = 5

    def __init__(self, drawing, car, role):
        self.d, self.car, self.cls, self.role = drawing, car, "tram", role
        self.RAIL = drawing.rail
        self.BODY_BOTTOM = int(round(drawing.row(car["y_body"])))
        c0, c1 = drawing.cols(car)
        self.img, self.c0, self.c1, self.cab = drawing.img, c0, c1, role == "cab"
        self.length = (c1 - c0) / self.PX
        self.top, self.bottom = self.silhouette()
        # doorways: (start, end) columns relative to c0, and each leaf's slide in metres (sign: towards +x of the drawing)
        self.doorways = sorted((int(round((car["tx"] + x0) * civity.U)) - c0, int(round((car["tx"] + x1) * civity.U)) - c0, [v / 10 for v in slides])
                               for x0, x1, _, _, slides in car["doors"])
        self.doors = [(s, e) for s, e, _ in self.doorways]
        rows = car["doors"][0][2:4] if car["doors"] else (33.6, 57.6)
        self.door_rows = (int(round(drawing.row(rows[0]))), int(round(drawing.row(rows[1]))))

    RAKE_LEN = 2.0        # the windscreen rakes back over the first 2 m of the cab
    TIP_TOP = 1.62        # the nose tip (chin, headlights, roundel) is upright to 1.62 m, the glass leans back above it

    def heights(self, z):
        """The drawing's side outline, except the cab nose: upright to TIP_TOP at the tip, then a convex rake to the full roof
        height (after photographs; the indicative drawing has a near-upright front), with the chin's bottom edge tucked under."""
        if not self.cab:
            return super().heights(z)
        yb, yt = super().heights(0.0)
        d = z + self.length / 2
        if d < self.RAKE_LEN:
            t = max(d, 0.0) / self.RAKE_LEN
            yt = self.TIP_TOP + (yt - self.TIP_TOP) * math.sqrt(1 - (1 - t) ** 2.2)
            yb = yb + 0.14 * (1 - t) ** 3
        return yb, yt

    def half_width(self, z):
        if not self.cab:
            return self.HALF_W
        d = z + self.length / 2
        t = min(max(d / self.NOSE_LEN, 0.0), 1.0)
        return self.HALF_W * (0.62 + 0.38 * math.sqrt(1 - (1 - t) ** 2.4))

    def stations(self):
        L = self.length
        zs, z = [], -L / 2
        while z < L / 2:
            zs.append(z)
            z += 0.08 if (self.cab and z < -L / 2 + self.NOSE_LEN + 0.3) else 0.4
        return zs + [L / 2]

    # ------------------------------------------------------------------------------------------ textures

    def texture(self, doorways=True):
        """The side at 200 px per metre: the drawing's livery, with the glazing painted as a lit interior (ceiling and LED strip,
        the far windows, seat backs, yellow grab poles, a reflection), and the doorways as the open saloon behind the leaves."""
        hi = hi_raster()
        a, b = int(round(self.c0 * HI)), int(round(self.c1 * HI))
        H, PY = int(self.TEX_H * HI), int(self.PLAN_Y * HI)
        atlas = Image.new("RGB", (b - a, H), TEAL)
        atlas.paste(Image.fromarray(hi[:PY, a:b]), (0, 0))
        d = ImageDraw.Draw(atlas, "RGBA")
        row = lambda y_svg: (y_svg - self.d.vb[1]) * 20
        for x0, x1, y0, y1, door_glass in glass_rects(self.car):
            box = (x0 * 20 - a + 2, row(y0) + 2, x1 * 20 - a - 2, row(y1) - 2)
            self.paint_interior(d, box, door_glass)
        if doorways:
            r0, r1 = (r * HI for r in self.door_rows)
            for s, e in self.doors:
                box = (s * HI + 6, r0 + 6, e * HI - 6, r1 - 4)
                self.paint_interior(d, box, True, open_door=True)
        return atlas

    @staticmethod
    def paint_interior(d, box, door_glass, open_door=False):
        x0, y0, x1, y1 = box
        h, w = y1 - y0, x1 - x0
        if w <= 4 or h <= 4:
            return
        d.rectangle(box, fill=(52, 58, 64))
        d.rectangle((x0, y0, x1, y0 + h * (0.12 if door_glass else 0.2)), fill=(176, 182, 186))      # ceiling
        d.rectangle((x0, y0 + h * (0.06 if door_glass else 0.1), x1, y0 + h * (0.09 if door_glass else 0.15)), fill=(246, 248, 240))   # LED strip
        far0, far1 = (0.18, 0.45) if door_glass else (0.28, 0.66)
        d.rectangle((x0, y0 + h * far0, x1, y0 + h * far1), fill=(112, 128, 138))                     # far-side windows
        for k in range(int(w // 46) + 1):                                                              # far-side window pillars
            px = x0 + 20 + k * 46
            d.rectangle((px, y0 + h * far0, px + 4, y0 + h * far1), fill=(70, 76, 82))
        if door_glass:
            d.rectangle((x0, y0 + h * 0.80, x1, y1), fill=(96, 100, 104))                              # floor
            d.rectangle((x0, y0 + h * 0.80, x1, y0 + h * 0.82), fill=(230, 190, 40))                    # step edge
        else:
            for sx in range(int(x0) + 6, int(x1) - 30, 92):                                            # seat backs
                d.rounded_rectangle((sx, y0 + h * 0.70, sx + 74, y1 + 2), 10, fill=(26, 66, 84))
                d.rectangle((sx + 4, y0 + h * 0.72, sx + 70, y0 + h * 0.76), fill=(40, 120, 126))       # headrest band
        for k in range(1 if open_door else max(1, int(w // 220))):                                     # grab poles
            px = x0 + w * ((k + 0.5) / max(1, int(w // 220)) if not open_door else 0.5)
            d.rectangle((px - 3, y0, px + 3, y1), fill=(236, 196, 36))
        d.polygon([(x0 + w * 0.10, y1), (x0 + w * 0.32, y0), (x0 + w * 0.46, y0), (x0 + w * 0.24, y1)], fill=(255, 255, 255, 26))   # reflection
        d.rectangle(box, outline=(18, 20, 22), width=3)

    def decal_texture(self):
        """Cab side, under the windows: the NET roundel and the fleet number."""
        im = Image.new("RGB", (560, 140), SILVER)
        d = ImageDraw.Draw(im)
        d.ellipse((10, 14, 230, 126), fill=(26, 82, 86), outline=(240, 244, 244), width=5)
        f = ImageFont.truetype(str(FONT), 64, layout_engine=ImageFont.Layout.BASIC)
        d.text((120, 72), "NET", font=f, fill=(255, 255, 255), anchor="mm")
        f2 = ImageFont.truetype(str(FONT), 70, layout_engine=ImageFont.Layout.BASIC)
        d.text((420, 72), "229", font=f2, fill=(24, 24, 26), anchor="mm")
        return im

    def add_decal(self, m):
        bt = self.decal_texture()
        height = 0.30
        length = height * bt.width / bt.height
        z0 = -self.length / 2 + self.NOSE_LEN + 1.8
        y0 = 0.62 - tl.Y0
        x = self.HALF_W + 0.012
        m.quad("body", "decal", ((x, y0, z0 + length), (0, 1)), ((x, y0, z0), (1, 1)), ((x, y0 + height, z0), (1, 0)), ((x, y0 + height, z0 + length), (0, 0)))
        m.quad("body", "decal", ((-x, y0, z0), (0, 1)), ((-x, y0, z0 + length), (1, 1)), ((-x, y0 + height, z0 + length), (1, 0)), ((-x, y0 + height, z0), (0, 0)))

    NOSE_TEX = (1024, 1280)

    def front_texture(self):
        """The nose seen head-on (u across the width, v from roof to rail), projected onto the whole rounded nose, after a
        photograph of NET 229 (reference only): white roof cap with the fleet number, the LED destination display, the big
        windscreen (with the driving desk, seat and cab back wall seen through it) in its teal surround, the NET roundel,
        headlight clusters on the silver lower front, the dark bumper."""
        W, H = self.NOSE_TEX
        im = Image.new("RGB", (W, H), TEAL)
        d = ImageDraw.Draw(im, "RGBA")
        V = lambda f: int(f * H)
        X = lambda f: int(f * W)
        d.rectangle((0, 0, W, V(0.10)), fill=WHITE)
        d.line((0, V(0.10), W, V(0.10)), fill=(190, 194, 196), width=4)
        f = ImageFont.truetype(str(FONT), 80, layout_engine=ImageFont.Layout.BASIC)
        d.text((X(0.66), V(0.055)), "229", font=f, fill=(30, 30, 30), anchor="mm")
        ws = (X(0.04), V(0.11), X(0.96), V(0.55))
        d.rounded_rectangle(ws, 92, fill=(70, 80, 88))
        d.rectangle((X(0.08), V(0.36), X(0.92), V(0.55)), fill=(30, 32, 36))                          # driving desk
        d.rounded_rectangle((X(0.18), V(0.38), X(0.40), V(0.44)), 10, fill=(60, 66, 72))             # screens
        d.rounded_rectangle((X(0.20), V(0.39), X(0.29), V(0.43)), 6, fill=(60, 140, 170))
        d.rounded_rectangle((X(0.30), V(0.39), X(0.38), V(0.43)), 6, fill=(70, 150, 90))
        d.rounded_rectangle((X(0.56), V(0.25), X(0.80), V(0.42)), 30, fill=(24, 26, 30))              # driver's seat back
        d.rectangle((X(0.08), V(0.14), X(0.92), V(0.26)), fill=(104, 112, 120))                        # cab back wall and door
        d.rectangle((X(0.44), V(0.14), X(0.56), V(0.36)), fill=(70, 76, 84))
        d.rectangle((X(0.25), V(0.14), X(0.75), V(0.20)), fill=(12, 12, 12))                           # display
        fd = ImageFont.truetype(str(FONT), 44, layout_engine=ImageFont.Layout.BASIC)
        d.text((W // 2, V(0.17)), "TOTON LANE", font=fd, fill=(250, 150, 30), anchor="mm")
        d.polygon([(X(0.10), V(0.55)), (X(0.34), V(0.11)), (X(0.50), V(0.11)), (X(0.26), V(0.55))], fill=(255, 255, 255, 30))   # reflection
        d.polygon([(X(0.58), V(0.55)), (X(0.70), V(0.11)), (X(0.75), V(0.11)), (X(0.63), V(0.55))], fill=(255, 255, 255, 18))
        d.rounded_rectangle(ws, 92, outline=(10, 12, 14), width=12)
        d.line((X(0.30), V(0.53), X(0.47), V(0.36)), fill=(8, 8, 8), width=10)                        # wiper
        d.ellipse((X(0.29), V(0.525), X(0.31) + 10, V(0.54)), fill=(8, 8, 8))
        d.rectangle((0, V(0.64), W, V(0.92)), fill=SILVER)
        d.line((0, V(0.64), W, V(0.64)), fill=(120, 124, 128), width=4)
        d.rectangle((0, V(0.92), W, H), fill=(46, 48, 52))
        for cx in (X(0.17), X(0.83)):   # headlight clusters: dark housing, main and dipped lamps, amber marker
            d.rounded_rectangle((cx - 116, V(0.665), cx + 116, V(0.755)), 44, fill=(16, 17, 19))
            d.rounded_rectangle((cx - 108, V(0.67), cx + 108, V(0.75)), 40, outline=(120, 124, 128), width=4)
            d.ellipse((cx - 88, V(0.678), cx - 20, V(0.742)), fill=(250, 250, 244)); d.ellipse((cx - 72, V(0.69), cx - 36, V(0.73)), fill=(255, 255, 255))
            d.ellipse((cx - 4, V(0.686), cx + 52, V(0.734)), fill=(232, 234, 228))
            d.ellipse((cx + 64, V(0.695), cx + 96, V(0.725)), fill=(250, 140, 20))
        d.ellipse((W // 2 - 160, V(0.555), W // 2 + 160, V(0.625)), fill=(26, 82, 86), outline=(220, 230, 230), width=6)
        f = ImageFont.truetype(str(FONT), 68, layout_engine=ImageFont.Layout.BASIC)
        d.text((W // 2, V(0.59)), "NET", font=f, fill=(255, 255, 255), anchor="mm")
        return im

    @staticmethod
    def lamp_texture():
        im = Image.new("RGB", (128, 64), (14, 15, 17))
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((4, 6, 124, 58), 22, fill=(30, 32, 36))
        d.ellipse((14, 14, 50, 50), fill=(246, 246, 238)); d.ellipse((22, 22, 42, 42), fill=(255, 255, 250))
        d.ellipse((58, 18, 86, 46), fill=(236, 238, 232))
        d.ellipse((94, 22, 114, 42), fill=(250, 140, 20))
        return im

    @staticmethod
    def button_texture():
        im = Image.new("RGB", (32, 32), (40, 44, 48))
        d = ImageDraw.Draw(im)
        d.ellipse((3, 3, 29, 29), fill=(30, 170, 90)); d.ellipse((10, 10, 22, 22), fill=(220, 240, 225))
        return im

    @staticmethod
    def grille_texture():
        im = Image.new("RGB", (64, 64), (26, 84, 88))
        d = ImageDraw.Draw(im)
        for y in range(6, 60, 6):
            d.line((4, y, 60, y), fill=(14, 40, 42), width=2)
        return im

    @staticmethod
    def fan_texture():
        im = Image.new("RGB", (64, 64), (26, 84, 88))
        d = ImageDraw.Draw(im)
        d.ellipse((6, 6, 58, 58), fill=(18, 20, 22))
        for k in range(6):
            a = k * math.pi / 3
            d.line((32, 32, 32 + 24 * math.cos(a), 32 + 24 * math.sin(a)), fill=(70, 74, 78), width=4)
        d.ellipse((26, 26, 38, 38), fill=(90, 94, 98))
        return im

    @staticmethod
    def side_display_texture():
        im = Image.new("RGB", (256, 48), (10, 10, 10))
        f = ImageFont.truetype(str(FONT), 30, layout_engine=ImageFont.Layout.BASIC)
        ImageDraw.Draw(im).text((128, 24), "TOTON LANE", font=f, fill=(250, 150, 30), anchor="mm")
        return im

    def add_front(self, m, z):
        """Close the nose tip, textured to match the projected nose."""
        ring = self.section(z)
        uv = lambda q: self.nose_uv(z, 0, q[0], q[1])
        cy = sum(q[1] for q in ring) / len(ring)
        cen = ((0.0, cy - tl.Y0, z), uv((0.0, cy)))
        for i in range(len(ring)):
            p, q = ring[i], ring[(i + 1) % len(ring)]
            m.tri("body", "front", cen, ((p[0], p[1] - tl.Y0, z), uv(p)), ((q[0], q[1] - tl.Y0, z), uv(q)))

    def loft_nose(self, m, zs):
        """The nose, textured per face: faces looking sideways take the side view of the nose (cab side window, pillar, silver
        lower body), faces looking forwards or up take the head-on view."""
        rings = [self.section(z) for z in zs]
        n = len(rings[0])
        yb, yt = (self.RAIL - self.BODY_BOTTOM) / self.PX, super().heights(0.0)[1]
        side_uv = lambda z, p: ((z + self.length / 2) / self.NOSE_LEN, min(max((yt - p[1]) / (yt - yb), 0.0), 1.0))
        for k in range(len(zs) - 1):
            za, zb = zs[k], zs[k + 1]
            for i in range(n - 1):
                pa, pb, qa, qb = rings[k][i], rings[k][i + 1], rings[k + 1][i], rings[k + 1][i + 1]
                A, B, C, D = (pa[0], pa[1], za), (pb[0], pb[1], za), (qb[0], qb[1], zb), (qa[0], qa[1], zb)
                nrm = np.cross(np.subtract(D, A), np.subtract(B, A))
                if abs(nrm[0]) > max(abs(nrm[1]), abs(nrm[2])):
                    mat, uv = "noseside", lambda z, p: side_uv(z, p)
                else:
                    mat, uv = "front", lambda z, p: self.nose_uv(z, 0, p[0], p[1])
                P = lambda q, z: ((q[0], q[1] - tl.Y0, z), uv(z, q))
                m.quad("body", mat, P(pa, za), P(qa, zb), P(qb, zb), P(pb, za))
            A = ((rings[k][-1][0], rings[k][-1][1] - tl.Y0, za), (0.0, 0.99)); B = ((rings[k][0][0], rings[k][0][1] - tl.Y0, za), (0.0, 0.99))
            C = ((rings[k + 1][0][0], rings[k + 1][0][1] - tl.Y0, zb), (0.0, 0.99)); D = ((rings[k + 1][-1][0], rings[k + 1][-1][1] - tl.Y0, zb), (0.0, 0.99))
            m.quad("body", "underframe", A, D, C, B)

    def nose_side_texture(self):
        """The side of the nose (u along the first NOSE_LEN metres from the tip, v from roof to rail): the cab side window sweeping
        round from the windscreen, a teal pillar before the cab door, the teal band, silver lower body, dark skirt."""
        W, H = 1024, 640
        yb, yt = (self.RAIL - self.BODY_BOTTOM) / self.PX, super().heights(0.0)[1]
        Y = lambda y: int((yt - y) / (yt - yb) * H)
        Z = lambda d: int(d / self.NOSE_LEN * W)
        im = Image.new("RGB", (W, H), TEAL)
        d = ImageDraw.Draw(im, "RGBA")
        d.rectangle((0, 0, W, Y(3.06)), fill=WHITE)                                                # roof cap
        d.rectangle((0, Y(1.25), W, H), fill=SILVER)                                                # lower body
        d.line((0, Y(1.25), W, Y(1.25)), fill=(120, 124, 128), width=3)
        d.rectangle((0, Y(0.36), W, H), fill=(46, 48, 52))                                          # skirt
        glass = [(0, Y(1.66)), (0, Y(3.05)), (Z(1.78), Y(3.0)), (Z(1.92), Y(2.86)), (Z(1.92), Y(1.66))]
        d.polygon(glass, fill=(62, 72, 80))
        d.rectangle((Z(0.9), Y(2.3), Z(1.7), Y(1.75)), fill=(30, 32, 36))                            # desk seen through the glass
        d.polygon([(Z(0.25), Y(1.66)), (Z(0.75), Y(3.0)), (Z(1.0), Y(3.0)), (Z(0.5), Y(1.66))], fill=(255, 255, 255, 26))
        d.polygon(glass, outline=(10, 12, 14), width=6)
        d.rectangle((Z(2.02), Y(3.0), Z(2.3), Y(0.36)), fill=(60, 64, 68))                          # cab door frame
        f = ImageFont.truetype(str(FONT), 30, layout_engine=ImageFont.Layout.BASIC)
        name = Image.new("RGB", (300, 40), TEAL)
        ImageDraw.Draw(name).text((150, 20), "Viv Anderson MBE", font=f, fill=(255, 255, 255), anchor="mm")
        return im, name

    def nose_uv(self, z, i, x, y):
        yb, yt = (self.RAIL - self.BODY_BOTTOM) / self.PX, super().heights(0.0)[1]
        return 0.5 - x / max(self.half_width(z), 1e-6) * 0.5, min(max((yt - y) / (yt - yb), 0.0), 1.0)   # seen head-on, +x is on the left

    # ------------------------------------------------------------------------------------------ mesh

    def mesh(self):
        m = tl.Mesh()
        zs = self.stations()
        if self.cab:   # the nose takes the head-on texture; the rest of the body the drawing's side
            split = -self.length / 2 + self.NOSE_LEN
            nose = [z for z in zs if z <= split] + [split]
            self.loft_nose(m, nose)
            self.add_front(m, zs[0])
            zs = [split] + [z for z in zs if z > split]
        tl.loft(m, "body", "body", zs, self.section, self.uv, cap_start=None if self.cab else ("dark", (0.5, 0.995)), cap_end=("dark", (0.5, 0.995)))
        self.add_doors(m)
        for z_end, outward in ((self.length / 2, 1),) + (() if self.cab else ((-self.length / 2, -1),)):
            tl.bellows(m, z_end, outward, GAP, 1.13, 0.30, 3.22)
        self.add_roof_equipment(m)
        self.add_trim(m)
        if self.cab:
            self.add_cab_details(m, self.stations()[0])
            self.add_decal(m)
        if self.role == "centre":
            self.pantograph(m, 0.0)
        return m

    def add_cab_details(self, m, z0):
        """Headlight clusters, bumper and coupler cover, and a side destination display behind the cab door."""
        full = (0.0, 0.0, 1.0, 1.0)
        hw0 = self.half_width(z0 + 0.15)
        tl.box(m, "cab", "bumper", -hw0 * 0.9, 0.10, z0 - 0.03, hw0 * 0.9, 0.28, z0 + 0.7, full)
        tl.box(m, "cab", "coupler_cover", -0.24, 0.20, z0 - 0.09, 0.24, 0.36, z0 + 0.2, full)
        # side LED destination display in the first saloon window, both sides
        z1 = -self.length / 2 + self.NOSE_LEN + 1.65
        for s_ in (-1, 1):
            x = s_ * (self.HALF_W + 0.006)
            ya, yb = 1.95, 2.13
            za, zb = z1, z1 + 0.9
            if s_ > 0:
                m.quad("cab", "side_display", ((x, ya - tl.Y0, zb), (0, 1)), ((x, ya - tl.Y0, za), (1, 1)), ((x, yb - tl.Y0, za), (1, 0)), ((x, yb - tl.Y0, zb), (0, 0)))
            else:
                m.quad("cab", "side_display", ((x, ya - tl.Y0, za), (0, 1)), ((x, ya - tl.Y0, zb), (1, 1)), ((x, yb - tl.Y0, zb), (1, 0)), ((x, yb - tl.Y0, za), (0, 0)))

    def add_trim(self, m):
        """A chrome cantrail strip at the top of each side, a dark rubber strip along the skirt bottom, and the doorway frames."""
        L = self.length
        za = -L / 2 + (self.NOSE_LEN if self.cab else 0.02)
        zb = L / 2 - 0.02
        full = (0.0, 0.0, 1.0, 1.0)
        for s_ in (-1, 1):
            xa, xb = sorted((s_ * (self.HALF_W - 0.01), s_ * (self.HALF_W + 0.03)))
            tl.box(m, "trim", "chrome", xa, 2.86, za, xb, 2.90, zb, full)
            tl.box(m, "trim", "rubber", xa, 0.06, za, xb, 0.12, zb, full)
            r0, r1 = self.door_rows
            ya, yb = (self.RAIL - r1) / self.PX, (self.RAIL - r0) / self.PX
            for s, e, _ in self.doorways:
                for c in (s, e):
                    z = c / self.PX - L / 2
                    tl.box(m, "trim", "chrome", xa, ya - 0.02, z - 0.035, xb + s_ * 0.01, yb + 0.03, z + 0.035, full)

    def add_doors(self, m):
        """Each leaf its own group; one leaf slides the whole opening, two leaves part from the middle."""
        r0, r1 = self.door_rows
        ya, yb = (self.RAIL - r1) / self.PX, (self.RAIL - r0) / self.PX
        w = self.c1 - self.c0
        va, vb = r0 / self.TEX_H, r1 / self.TEX_H
        self.leaf_dirs = {}
        for sign in (1, -1):
            x = sign * (self.HALF_W + 0.012)
            P = lambda z, y: (x, y - tl.Y0, z)
            for s, e, slides in self.doorways:
                cuts = [s, e] if len(slides) == 1 else [s, (s + e) / 2, e]
                for n, slide in enumerate(slides):
                    a, b = cuts[n], cuts[n + 1]
                    za, zb = a / self.PX - self.length / 2, b / self.PX - self.length / 2
                    ua, ub = a / w, b / w
                    g = f"door{'+' if sign > 0 else '-'}{s}{'ab'[n]}"
                    self.leaf_dirs[g] = 1 if slide > 0 else -1
                    # push button on the leaf's closing edge, at 1.1 m
                    edge = zb if slide < 0 else za
                    bz = edge - 0.12 if slide < 0 else edge + 0.12
                    bx0, bx1 = sorted((x, x + sign * 0.02))
                    tl.box(m, g, "button", bx0, 1.04, bz - 0.06, bx1, 1.16, bz + 0.06, (0.0, 0.0, 1.0, 1.0))
                    if sign < 0:
                        m.quad(g, "leaf", (P(za, ya), (ua, vb)), (P(zb, ya), (ub, vb)), (P(zb, yb), (ub, va)), (P(za, yb), (ua, va)))
                    else:
                        m.quad(g, "leaf", (P(zb, ya), (ub, vb)), (P(za, ya), (ua, vb)), (P(za, yb), (ua, va)), (P(zb, yb), (ub, va)))

    def add_roof_equipment(self, m):
        """Teal roof fairings with the equipment under them: an air-conditioning unit (grille and two fans) on the cab and
        intermediate modules, a resistor box beside the pantograph on the centre module."""
        L = self.length
        yt = self.heights(0.0)[1]
        full = (0.0, 0.0, 1.0, 1.0)
        if self.role == "centre":
            for k, (hw, h) in enumerate(((0.9, 0.06), (0.8, 0.12), (0.66, 0.16))):
                tl.box(m, "roof", "roofbox", -hw, yt - 0.05, L / 2 - 1.4 + 0.06 * k, hw, yt + h, L / 2 - 0.25 - 0.06 * k, full)
            tl.box(m, "roof", "grille", -0.55, yt + 0.16, L / 2 - 1.25, 0.55, yt + 0.17, L / 2 - 0.4, full)
            return
        za = -L / 2 + (2.6 if self.cab else 0.4)
        zb = L / 2 - 0.4
        # a low fairing along the module, stepped in three tiers so it reads rounded, with the AC grille and fans on top
        for k, (hw, h) in enumerate(((0.95, 0.06), (0.86, 0.12), (0.72, 0.17))):
            tl.box(m, "roof", "roofbox", -hw, yt - 0.05, za + 0.08 * k, hw, yt + h, zb - 0.08 * k, full)
        az = za + 0.4
        tl.box(m, "roof", "grille", -0.6, yt + 0.17, az, 0.6, yt + 0.18, az + 1.3, full)
        for fz in (az + 1.65, az + 2.2):
            tl.box(m, "roof", "fan", -0.24, yt + 0.17, fz - 0.24, 0.24, yt + 0.185, fz + 0.24, full)

    def pantograph(self, m, pz):
        """A single-arm pantograph, lowered: base frame on four insulators, lower and upper arms, the collector head with horns."""
        yt = self.heights(pz)[1]
        y = yt + 0.10
        dark, full = "panto", (0.0, 0.0, 1.0, 1.0)
        tl.box(m, "pantograph", "roofbox", -0.8, yt - 0.05, pz - 1.0, 0.8, yt + 0.04, pz + 1.0, full)    # roof platform
        for ix in (-0.45, 0.45):
            for iz in (-0.55, 0.55):
                tl.cylinder_y(m, "pantograph", "insulator", ix, yt + 0.06, y + 0.12, pz + iz, 0.07, 10)
        yf = y + 0.15
        for (xa, za), (xb, zb) in (((-0.55, -0.65), (0.55, -0.65)), ((-0.55, 0.65), (0.55, 0.65)), ((-0.55, -0.65), (-0.55, 0.65)), ((0.55, -0.65), (0.55, 0.65))):
            tl.beam(m, "pantograph", dark, (xa, yf, pz + za), (xb, yf, pz + zb), 0.035)                    # base frame tubes
        hinge = (0.0, y + 0.22, pz - 0.5)
        knee = (0.0, y + 0.42, pz + 0.95)
        tl.beam(m, "pantograph", dark, (0.0, y + 0.18, pz - 0.5), hinge, 0.06)
        tl.beam(m, "pantograph", dark, hinge, knee, 0.045)                                                # lower arm
        tl.beam(m, "pantograph", dark, (0.12, y + 0.20, pz - 0.2), (0.0, y + 0.40, pz + 0.9), 0.015)      # damper rod
        head = (0.0, y + 0.48, pz - 0.75)
        tl.beam(m, "pantograph", dark, knee, head, 0.03)                                                  # upper arm
        for dz in (-0.12, 0.12):
            tl.box(m, "pantograph", "carbon", -0.62, y + 0.47, head[2] + dz - 0.03, 0.62, y + 0.52, head[2] + dz + 0.03, full)
        for sgn in (-1, 1):   # horns
            tl.beam(m, "pantograph", dark, (sgn * 0.62, y + 0.50, head[2]), (sgn * 0.82, y + 0.42, head[2]), 0.02)
        tl.box(m, "pantograph", dark, -0.05, y + 0.44, head[2] - 0.15, 0.05, y + 0.48, head[2] + 0.15, full)

    def track_points(self):
        """MTR bogie positions (track points) for this module, z along the module."""
        L = self.length
        if self.role == "cab":
            c = -L / 2 + self.NOSE_LEN + (L - self.NOSE_LEN) * 0.45
            return [c - WHEELBASE / 2, c + WHEELBASE / 2]
        if self.role == "centre":
            return [-WHEELBASE / 2, WHEELBASE / 2]
        return [-L / 2 + 0.05, L / 2 - 0.05]

    def bogie_positions(self):
        return self.track_points()


def build():
    d = civity.Drawing("net-citadis", SRC, y_body=None)
    roles = ("cab", "intermediate", "centre")
    return d, {r: TramModule(d, d.cars[i], r) for i, r in enumerate(roles)}


def materials(mod):
    dark = Image.new("RGB", (8, 8), (40, 42, 46))
    return {"body": mod.texture(), "leaf": mod.texture(doorways=False), "dark": dark, "underframe": dark, "wheel": dark,
            "front": mod.front_texture(), "roofbox": Image.new("RGB", (8, 8), (26, 84, 88)), "bellows": tl.bellows_texture(),
            "lamp": TramModule.lamp_texture(), "bumper": Image.new("RGB", (8, 8), (36, 38, 42)), "coupler_cover": Image.new("RGB", (8, 8), SILVER),
            "side_display": TramModule.side_display_texture(), "chrome": Image.new("RGB", (8, 8), (214, 218, 222)),
            "rubber": Image.new("RGB", (8, 8), (28, 29, 31)), "button": TramModule.button_texture(), "grille": TramModule.grille_texture(),
            "fan": TramModule.fan_texture(), "panto": Image.new("RGB", (8, 8), (48, 50, 54)), "insulator": Image.new("RGB", (8, 8), (196, 198, 192)),
            "carbon": Image.new("RGB", (8, 8), (20, 20, 20)), "decal": mod.decal_texture(), "noseside": mod.nose_side_texture()[0]}


def generate(out):
    """Write the tram's models and textures under `out`; return its MTR vehicle entries."""
    d, mods = build()
    folder = out / "assets" / NS / KEY
    folder.mkdir(parents=True, exist_ok=True)
    ref = lambda name: f"{NS}:{KEY}/{name}"
    for r, mod in mods.items():
        for mat, im in materials(mod).items():
            im.save(folder / (f"{r}_{mat}.png" if mat in ("body", "leaf", "front", "decal", "noseside") else f"{mat}.png"))
    gangway = {f"gangway{a}{b}Resource": "" for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")}
    gangway.update({f"barrier{a}{b}Resource": "" for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")})
    gangway.update({"gangwayWidth": 1.5, "gangwayHeight": 2.2, "gangwayYOffset": 1.0, "gangwayZOffset": 0.5,
                    "barrierWidth": 2.25, "barrierHeight": 1.0, "barrierYOffset": 1.25, "barrierZOffset": 0.25})
    cab, mid, centre = mods["cab"], mods["intermediate"], mods["centre"]
    models = {"cab": (cab, True, False), "cab_back": (cab, False, True), "intermediate": (mid, False, False), "centre": (centre, False, False)}
    names = {"cab": "Forwards", "cab_back": "Backwards", "intermediate": "Intermediate", "centre": "Centre, pantograph"}
    vehicles = []
    for model, (mod, front, back) in models.items():
        mesh = mod.mesh()
        if front:
            mesh = mesh.mirrored_z()
        flip = -1 if front else 1
        mesh, doors = tl.door_groups(mesh, slide=lambda g, zc, f=flip: mod.leaf_dirs[g] * f)
        used = {m for tris in mesh.groups.values() for m, _ in tris}
        mats = {m: (f"{mod.role}_{m}.png" if m in ("body", "leaf", "front", "decal", "noseside") else f"{m}.png") for m in used}
        tl.write_obj(mesh, folder / f"{model}.obj", folder / f"{model}.mtl", f"{model}.mtl", mats)
        civity.write_json(folder / f"{model}_properties.json", tl.model_properties(mesh, doors, gangway))
        civity.write_json(folder / f"{model}_positions.json", tl.POSITIONS)
        pts = sorted(round(-z if front else z, 4) for z in mod.track_points())
        vehicles.append({
            "id": f"borderlink_{KEY}_{model}", "name": f"{NAME} ({names[model]})", "color": "%02X%02X%02X" % TEAL, "transportMode": "TRAIN",
            "length": round(mod.length, 4), "width": round(2 * mod.HALF_W, 3), "bogie1Position": pts[0], "bogie2Position": pts[1],
            "couplingPadding1": 0.0 if front else GAP, "couplingPadding2": 0.0 if back else GAP,
            "description": "Five-module low-floor tram: Forwards, Intermediate, Centre (pantograph), Intermediate, Backwards.",
            "wikipediaArticle": "Nottingham_Express_Transit", "tags": [],
            "models": [{"modelResource": ref(f"{model}.obj"), "textureResource": ref(f"{mod.role}_body"), "modelPropertiesResource": ref(f"{model}_properties.json"),
                        "positionDefinitionsResource": ref(f"{model}_positions.json"), "flipTextureV": True}],
            "bogie1Models": [], "bogie2Models": [], "hasGangway1": False, "hasGangway2": False, "hasBarrier1": False, "hasBarrier2": False,
            "legacyRiderOffset": 0.1, "bveSoundBaseResource": "", "legacySpeedSoundBaseResource": SOUND, "legacySpeedSoundCount": 117,
            "legacyUseAccelerationSoundsWhenCoasting": False, "legacyConstantPlaybackSpeed": False,
            "legacyDoorSoundBaseResource": SOUND, "legacyDoorCloseSoundTime": 0.0})
    return vehicles


def preview():
    d, mods = build()
    out = ROOT / "build/fleet-preview"
    out.mkdir(parents=True, exist_ok=True)
    print({r: (round(m.length, 2), [round(z, 2) for z in m.track_points()], [len(x[2]) for x in m.doorways]) for r, m in mods.items()})
    # the whole tram laid out: cab, intermediate, centre, intermediate (turned), cab (turned)
    order = [("cab", False), ("intermediate", False), ("centre", False), ("intermediate", True), ("cab", True)]
    whole, tex = tl.Mesh(), {}
    z = 0.0
    total = sum(mods[r].length for r, _ in order) + GAP * 2 * (len(order) - 1)
    z = -total / 2
    for r, turned in order:
        mod = mods[r]
        mesh = mod.mesh()
        if turned:
            mesh = mesh.mirrored_z()
        zc = z + mod.length / 2
        for g, tris in mesh.groups.items():
            whole.groups.setdefault(g, []).extend(
                (f"{r}:{m}", tuple(((p[0], p[1], p[2] + zc), uv) for p, uv in t)) for m, t in tris)
        for mat, im in materials(mod).items():
            tex[f"{r}:{mat}"] = im
        z += mod.length + 2 * GAP
    cab = mods["cab"]
    shots = [
        (whole, (-1.0, 0.32, -1.05), (0, 1.9, -total / 2 + 5.5), 6.5),
        (whole, (1.0, 0.12, 0.0), (0, 1.8, 0), total / 2 + 1.5),
        (whole, (-0.25, 0.12, -1.0), (0, 1.7, -total / 2), 2.3),
        (whole, (1.0, 0.5, 0.35), (0, 2.0, 0), 11.0),
        (whole, (1.0, 0.15, 0.55), (0, 1.5, -total / 2 + 6.95 + 0.6 + 0.9), 2.4),     # bi-parting door, push buttons, frame
        (whole, (0.9, 0.85, 0.6), (0, 3.6, 0), 2.2),                                    # pantograph and roof
    ]
    sheet = [tl.render(mesh, tex, dv, size=(1100, 460), centre=c, radius=r) for mesh, dv, c, r in shots]
    S = Image.new("RGB", (1100, 460 * len(sheet)), (214, 222, 230))
    for i, im in enumerate(sheet):
        S.paste(im, (0, 460 * i))
    S.save(out / "tram_net_citadis.png")
    print(out / "tram_net_citadis.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", action="store_true")
    a = ap.parse_args()
    if a.preview:
        preview()
    else:
        ap.error("use --preview; scripts/fleet/build.py writes the pack")
