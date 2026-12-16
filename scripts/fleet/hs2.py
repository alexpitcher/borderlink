#!/usr/bin/env python3
"""HS2's British Rail Class 895 (Hitachi-Alstom, Zefiro V300 evolution) for MTR 4.

    python3 scripts/fleet/hs2.py --preview   # build/fleet-preview/hs2.png, for design review

The train is not built yet, so there is no side drawing to measure: the shape and livery are modelled from the manufacturer's
renders (Hitachi Rail, CC BY 3.0, Wikimedia Commons "HS2 train.jpg" and "New HS2 train design image - Hitachi-Bomb.jpg", used as
visual reference only) and the published figures: a 200 m unit of 7 cars (per Japanese Wikipedia's article on the class; the English
article gives only the 200 m length), 360 km/h, a smooth underside, a low-noise pantograph. The car lengths (29.0 m end cars, 27.7 m
intermediates), the 2.8 m width and the 3.85 m height are estimates from those figures and the V300 family.

Cars: Forwards, Pantograph, Intermediate, Intermediate, Intermediate, Pantograph, Backwards.
"""
import argparse, math, sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
import e320
import tram
import trainlib as tl

ROOT = Path(__file__).resolve().parents[2]
NOSE_TEXTURE = ROOT / "assets-src/fleet/hs2/hs2_nose.png"
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
NS = "borderlink_fleet"
KEY = "hs2"
NAME = "HS2 Class 895"
PX = 160                 # texture pixels per metre
HALF_W = 1.4             # 2.8 m wide
H_TOP = 3.85             # roof height above the rail
SKIRT = 0.45             # underside of the body above the rail
GAP = 0.3                # half the 0.6 m between cars: the bellows
NOSE_LEN = 7.4           # the end car's nose
WHITE, NAVY, BLUE, ROOF = (236, 238, 240), (22, 30, 56), (24, 62, 164), (206, 210, 215)
GLASS = (22, 28, 40)
SIDE_ROWS, PLAN_ROWS = int(H_TOP * PX), PX
TEX_H = SIDE_ROWS + PLAN_ROWS
PROFILE = [(0.95, 0.0), (0.985, 0.05), (1.0, 0.16), (1.0, 0.62), (0.985, 0.74), (0.94, 0.83), (0.82, 0.90), (0.62, 0.955), (0.34, 0.988), (0.0, 1.0)]
ROOF_FROM = 6
LENGTHS = {"cab": 29.0, "mid": 27.7, "panto": 27.7}
DOORS = {"cab": (10.0, 24.2), "mid": (4.8, 22.9), "panto": (4.8, 22.9)}   # door centres, metres along the car from its start


def pchip(xs, ys):
    """A monotone cubic through (xs, ys): smooth nose curves from a few measured points (Fritsch-Carlson)."""
    xs, ys = list(xs), list(ys)
    n = len(xs)
    h = [xs[i + 1] - xs[i] for i in range(n - 1)]
    dl = [(ys[i + 1] - ys[i]) / h[i] for i in range(n - 1)]
    m = [dl[0]] + [0.0 if dl[i - 1] * dl[i] <= 0 else 2 * dl[i - 1] * dl[i] / (dl[i - 1] + dl[i]) for i in range(1, n - 1)] + [dl[-1]]

    def f(x):
        if x <= xs[0]:
            return ys[0]
        if x >= xs[-1]:
            return ys[-1]
        i = max(k for k in range(n - 1) if xs[k] <= x)
        t = (x - xs[i]) / h[i]
        return (ys[i] * (2 * t ** 3 - 3 * t ** 2 + 1) + h[i] * m[i] * (t ** 3 - 2 * t ** 2 + t)
                + ys[i + 1] * (-2 * t ** 3 + 3 * t ** 2) + h[i] * m[i + 1] * (t ** 3 - t ** 2))
    return f


# The final Hitachi-Alstom design (the picture on the Class 895 page): a short, bulbous nose. d = metres back from the tip, heights
# above the skirt, widths as a fraction of the half body width. Fitted by overlaying perspective renders on the picture.
NOSE_TOP = pchip([0.0, 1.0, 2.5, 4.5, 6.5, 7.4], [0.80, 1.86, 2.32, 2.99, 3.57, 3.60])                    # the canopy's top edge
GLASS_LOW = pchip([0.9, 2.5, 4.5, 6.5, 7.2], [0.95, 1.35, 1.80, 2.25, 2.45])                              # the side glass's lower edge
NOSE_WIDTH = pchip([0.0, 1.2, 3.0, 5.5], [0.92, 0.955, 0.995, 1.0])                              # half width / HALF_W


class Car:
    def __init__(self, kind):
        self.kind, self.length, self.cab = kind, LENGTHS[kind], kind == "cab"
        self.doors = [(c - 0.65, c + 0.65) for c in DOORS[kind]]    # metres from the start of the car (the nose tip on the cab)

    # ------------------------------------------------------------------------------------------ shape

    def heights(self, z):
        d = z + self.length / 2
        if self.cab and d < NOSE_LEN:   # a long low beak: the roof falls from full height to 0.6 m above the skirt at the tip
            return SKIRT + 0.05 * (1 - d / NOSE_LEN) ** 3, SKIRT + NOSE_TOP(d)
        return SKIRT, H_TOP

    def half_width(self, z):
        if not self.cab:
            return HALF_W
        d = z + self.length / 2
        w = HALF_W * NOSE_WIDTH(d)
        return w * (math.sqrt(d / 0.7) if d < 0.7 else 1.0)    # a rounded tip

    def section(self, z):
        yb, yt = self.heights(z)
        return tl.section_points(self.half_width(z), yb, yt, PROFILE)

    def uv(self, z, i, x, y):
        n = len(PROFILE)
        k = i if i < n else 2 * n - 2 - i
        u = (z + self.length / 2) / self.length
        if k >= ROOF_FROM:
            xf = x / max(self.half_width(z), 1e-6)
            return u, (SIDE_ROWS + (xf * 0.5 + 0.5) * (PLAN_ROWS - 1)) / TEX_H
        return u, min((H_TOP - y) * PX, SIDE_ROWS - 1) / TEX_H

    def stations(self):
        L, zs, z = self.length, [], -self.length / 2
        while z < L / 2:
            zs.append(z)
            z += 0.12 if (self.cab and z < -L / 2 + NOSE_LEN + 0.6) else 0.5
        return zs + [L / 2]

    # ------------------------------------------------------------------------------------------ textures

    def texture(self, doorways=True):
        W = int(round(self.length * PX))
        im = Image.new("RGB", (W, TEX_H), WHITE)
        d = ImageDraw.Draw(im, "RGBA")
        Y = lambda y: int((H_TOP - y) * PX)
        Z = lambda m: int(m * PX)
        d.rectangle((0, Y(1.05), W, SIDE_ROWS), fill=NAVY)                                   # dark lower body
        d.rectangle((0, Y(1.14), W, Y(1.05)), fill=BLUE)                                      # blue line above it
        d.rectangle((0, SIDE_ROWS, W, TEX_H), fill=ROOF)                                      # roof
        d.rectangle((0, SIDE_ROWS + PLAN_ROWS * 0.42, W, SIDE_ROWS + PLAN_ROWS * 0.58), fill=(168, 174, 182))
        start = NOSE_LEN + 0.45 if self.cab else 0.45
        door_zones = [(a - 0.45, b + 0.45) for a, b in self.doors]
        c = start + 0.5
        while c + 0.5 < self.length - 0.4:
            if not any(a < c < b for a, b in door_zones):
                tram.TramModule.paint_interior(d, (Z(c - 0.56), Y(2.58), Z(c + 0.56), Y(1.58)), False)
            c += 1.42
        for a, b in self.doors:
            d.rounded_rectangle((Z(a - 0.08), Y(2.86), Z(b + 0.08), Y(0.55)), 16, fill=BLUE)
            if doorways:
                d.rectangle((Z(a + 0.04), Y(2.74), Z(b - 0.04), Y(0.62)), fill=(40, 44, 52))
                d.rectangle((Z(a + 0.04), Y(2.74), Z(b - 0.04), Y(2.66)), fill=(210, 214, 218))
            else:
                d.rounded_rectangle((Z(a + 0.35), Y(2.5), Z(b - 0.35), Y(1.75)), 14, fill=(52, 60, 72))   # leaf window
                d.rectangle((Z(b - 0.2), Y(1.3), Z(b - 0.12), Y(1.18)), fill=(240, 244, 240))               # push button
        if self.cab:
            self.paint_nose(d, Y, Z, W)
            if NOSE_TEXTURE.exists():
                im.paste(Image.open(NOSE_TEXTURE).convert("RGB"), (0, 0))   # the livery traced over the reference, projected onto the nose
        return im

    def paint_nose(self, d, Y, Z, W):
        """The cab's canopy (dark glass wrapping over the nose), side windows, LED headlights and the HS2 wordmark."""
        # one canopy: dark glass over the top of the nose (the plan band) wrapping down each side; its lower edge follows the
        # measured curve from the headlight at the tip up to the door pillar, edged in blue (after the renders)
        ds = [0.9 + 0.1 * k for k in range(0, 64)]
        edge = [(Z(dd), Y(SKIRT + GLASS_LOW(dd))) for dd in ds]
        top = [(Z(7.2), Y(3.9)), (Z(0.9), Y(3.9))]
        side = edge + top
        d.polygon(side, fill=GLASS)
        d.line(edge, fill=BLUE, width=9)
        d.line([(Z(7.2), Y(SKIRT + GLASS_LOW(7.2))), (Z(7.2), Y(3.9))], fill=BLUE, width=9)
        d.polygon([(Z(3.4), Y(2.5)), (Z(4.9), Y(3.4)), (Z(5.7), Y(3.4)), (Z(4.2), Y(2.4))], fill=(255, 255, 255, 30))
        py0, py1 = SIDE_ROWS + 4, SIDE_ROWS + PLAN_ROWS - 4
        d.polygon([(Z(0.9), py0 + 22), (Z(0.9), py1 - 22), (Z(7.2), py1), (Z(7.2), py0)], fill=GLASS)
        d.polygon([(Z(0.9), py0 + 22), (Z(0.9), py1 - 22), (Z(7.2), py1), (Z(7.2), py0)], outline=BLUE, width=8)
        d.polygon([(Z(1.4), py0 + 52), (Z(3.4), py0 + 20), (Z(4.2), py0 + 20), (Z(2.2), py0 + 52)], fill=(255, 255, 255, 34))
        d.line((Z(1.1), SIDE_ROWS + PLAN_ROWS // 2, Z(7.0), SIDE_ROWS + PLAN_ROWS // 2), fill=(10, 12, 16), width=4)          # the glass's centre seam
        wedge = [(Z(0.9), Y(SKIRT + 0.78)), (Z(3.2), Y(SKIRT + 1.2)), (Z(3.2), Y(SKIRT + 1.05)), (Z(1.1), Y(SKIRT + 0.64))]
        d.polygon(wedge, fill=(250, 252, 255))                                                                                # LED headlight wedge
        d.polygon(wedge, outline=(70, 80, 110), width=3)
        # the navy belly rises under the nose: a wedge from the body's navy line up to the chin under the white cone
        d.polygon([(0, Y(1.12)), (Z(1.0), Y(1.08)), (Z(3.0), Y(1.02)), (Z(NOSE_LEN + 1.0), Y(1.05)), (Z(NOSE_LEN + 1.0), SIDE_ROWS), (0, SIDE_ROWS)], fill=NAVY)
        d.rectangle((0, Y(0.9), Z(1.4), SIDE_ROWS), fill=(14, 16, 24))                                                     # chin

    @staticmethod
    def mark_texture():
        im = Image.new("RGB", (360, 120), WHITE)
        f = ImageFont.truetype(str(FONT), 112, layout_engine=ImageFont.Layout.BASIC)
        ImageDraw.Draw(im).text((10, 62), "HS2", font=f, fill=BLUE, anchor="lm")
        return im

    def add_mark(self, m):
        """The HS2 wordmark on each side behind the cab door (decals, so it reads the right way round on both sides)."""
        height = 0.40
        length = height * 3.0
        z0 = -self.length / 2 + NOSE_LEN + 0.7
        y0 = 1.36 - tl.Y0
        x = HALF_W + 0.012
        m.quad("body", "mark", ((x, y0, z0 + length), (0, 1)), ((x, y0, z0), (1, 1)), ((x, y0 + height, z0), (1, 0)), ((x, y0 + height, z0 + length), (0, 0)))
        m.quad("body", "mark", ((-x, y0, z0), (0, 1)), ((-x, y0, z0 + length), (1, 1)), ((-x, y0 + height, z0 + length), (1, 0)), ((-x, y0 + height, z0), (0, 0)))

    # ------------------------------------------------------------------------------------------ mesh

    def mesh(self):
        m = tl.Mesh()
        zs = self.stations()
        tl.loft(m, "body", "body", zs, self.section, self.uv, cap_start=None if self.cab else ("dark", (0.5, 0.995)), cap_end=("dark", (0.5, 0.995)))
        if self.cab:
            self.add_tip(m, zs[0])
            self.add_mark(m)
        self.add_doors(m)
        for z_end, outward in ((self.length / 2, 1),) + (() if self.cab else ((-self.length / 2, -1),)):
            tl.bellows(m, z_end, outward, GAP, 1.22, 0.55, 3.5)
        if self.kind == "panto":
            self.add_pantograph(m)
        for bz in self.bogie_positions():
            e320.Car.bogie(None, m, bz)
        return m

    def add_tip(self, m, z):
        ring = self.section(z)
        cy = sum(p[1] for p in ring) / len(ring)
        uv = lambda p: self.uv(z, 0, p[0], p[1])
        cen = ((0.0, cy - tl.Y0, z - 0.02), uv((0.0, cy)))
        for i in range(len(ring)):
            p, q = ring[i], ring[(i + 1) % len(ring)]
            m.tri("body", "body", cen, ((p[0], p[1] - tl.Y0, z), uv(p)), ((q[0], q[1] - tl.Y0, z), uv(q)))
            m.tri("body", "body", cen, ((q[0], q[1] - tl.Y0, z), uv(q)), ((p[0], p[1] - tl.Y0, z), uv(p)))

    def add_doors(self, m):
        """Plug doors: one leaf per doorway, its own group, sliding along the car."""
        W = self.length * PX
        va, vb = (H_TOP - 2.74) * PX / TEX_H, (H_TOP - 0.62) * PX / TEX_H
        ya, yb = 0.62, 2.74
        for sign in (1, -1):
            x = sign * (HALF_W + 0.012)
            P = lambda z, y: (x, y - tl.Y0, z)
            for a, b in self.doors:
                za, zb = a + 0.04 - self.length / 2, b - 0.04 - self.length / 2
                ua, ub = (a + 0.04) / self.length, (b - 0.04) / self.length
                g = f"door{'+' if sign > 0 else '-'}{int(a * 100)}"
                if sign < 0:
                    m.quad(g, "leaf", (P(za, ya), (ua, vb)), (P(zb, ya), (ub, vb)), (P(zb, yb), (ub, va)), (P(za, yb), (ua, va)))
                else:
                    m.quad(g, "leaf", (P(zb, ya), (ub, vb)), (P(za, ya), (ua, vb)), (P(za, yb), (ua, va)), (P(zb, yb), (ub, va)))

    def add_pantograph(self, m):
        full = (0.0, 0.0, 1.0, 1.0)
        yt = H_TOP
        tl.box(m, "roof", "roofbox", -0.55, yt - 0.04, -1.9, 0.55, yt + 0.12, 2.1, full)   # low fairing
        tram.TramModule.pantograph(self, m, 0.0)

    def bogie_positions(self):
        L = self.length
        if self.cab:
            return [-L / 2 + 6.0, L / 2 - 5.2]
        return [-9.6, 9.6]

    def mtr_bogies(self, forwards):
        z = self.bogie_positions()
        return sorted(round(-v if forwards else v, 4) for v in z)


def materials(car):
    dark = Image.new("RGB", (8, 8), (40, 42, 46))
    return {"body": car.texture(), "leaf": car.texture(doorways=False), "dark": dark, "underframe": Image.new("RGB", (8, 8), (30, 32, 38)),
            "wheel": Image.new("RGB", (8, 8), (90, 92, 96)), "bellows": tl.bellows_texture(),
            "roofbox": Image.new("RGB", (8, 8), (196, 200, 206)), "panto": Image.new("RGB", (8, 8), (48, 50, 54)),
            "insulator": Image.new("RGB", (8, 8), (196, 198, 192)), "carbon": Image.new("RGB", (8, 8), (20, 20, 20)), "mark": Car.mark_texture()}


def generate(out):
    """Write the HS2 train's models and textures under `out`; return its MTR vehicle entries."""
    cars = {k: Car(k) for k in ("cab", "mid", "panto")}
    folder = out / "assets" / NS / KEY
    folder.mkdir(parents=True, exist_ok=True)
    ref = lambda name: f"{NS}:{KEY}/{name}"
    for k, car in cars.items():
        for mat, im in materials(car).items():
            im.save(folder / (f"{k}_{mat}.png" if mat in ("body", "leaf") else f"{mat}.png"))
    gangway = {f"gangway{a}{b}Resource": "" for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")}
    gangway.update({f"barrier{a}{b}Resource": "" for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")})
    gangway.update({"gangwayWidth": 1.5, "gangwayHeight": 2.2, "gangwayYOffset": 1.0, "gangwayZOffset": 0.5,
                    "barrierWidth": 2.25, "barrierHeight": 1.0, "barrierYOffset": 1.25, "barrierZOffset": 0.25})
    models = {"cab": ("cab", True, False), "cab_back": ("cab", False, True), "pantograph": ("panto", False, False), "intermediate": ("mid", False, False)}
    names = {"cab": "Forwards", "cab_back": "Backwards", "pantograph": "Pantograph", "intermediate": "Intermediate"}
    vehicles = []
    for model, (k, front, back) in models.items():
        car = cars[k]
        mesh = car.mesh().mirrored_z() if front else car.mesh()
        mesh, doors = tl.door_groups(mesh)
        used = {m for tris in mesh.groups.values() for m, _ in tris}
        mats = {m: (f"{k}_{m}.png" if m in ("body", "leaf") else f"{m}.png") for m in used}
        tl.write_obj(mesh, folder / f"{model}.obj", folder / f"{model}.mtl", f"{model}.mtl", mats)
        e320.write_json(folder / f"{model}_properties.json", tl.model_properties(mesh, doors, gangway))
        e320.write_json(folder / f"{model}_positions.json", tl.POSITIONS)
        pts = car.mtr_bogies(front)
        vehicles.append({
            "id": f"borderlink_{KEY}_{model}", "name": f"{NAME} ({names[model]})", "color": "%02X%02X%02X" % BLUE, "transportMode": "TRAIN",
            "length": round(car.length, 4), "width": 2 * HALF_W, "bogie1Position": pts[0], "bogie2Position": pts[1],
            "couplingPadding1": 0.0 if front else GAP, "couplingPadding2": 0.0 if back else GAP,
            "description": "HS2's 200 m, 7-car Class 895 unit: Forwards, Pantograph, three Intermediates, Pantograph, Backwards. Modelled from the manufacturer's renders; the train is not yet built.",
            "wikipediaArticle": "British_Rail_Class_895", "tags": [],
            "models": [{"modelResource": ref(f"{model}.obj"), "textureResource": ref(f"{k}_body"), "modelPropertiesResource": ref(f"{model}_properties.json"),
                        "positionDefinitionsResource": ref(f"{model}_positions.json"), "flipTextureV": True}],
            "bogie1Models": [], "bogie2Models": [], "hasGangway1": False, "hasGangway2": False, "hasBarrier1": False, "hasBarrier2": False,
            "legacyRiderOffset": 0.1, "bveSoundBaseResource": "", "legacySpeedSoundBaseResource": "class_802", "legacySpeedSoundCount": 117,
            "legacyUseAccelerationSoundsWhenCoasting": False, "legacyConstantPlaybackSpeed": False,
            "legacyDoorSoundBaseResource": "class_802", "legacyDoorCloseSoundTime": 0.0})
    return vehicles


def preview():
    cars = {k: Car(k) for k in ("cab", "mid", "panto")}
    out = ROOT / "build/fleet-preview"
    out.mkdir(parents=True, exist_ok=True)
    cab, mid, pan = cars["cab"], cars["mid"], cars["panto"]
    cm, mm, pm = cab.mesh(), mid.mesh(), pan.mesh()
    ct, mt, pt = materials(cab), materials(mid), materials(pan)
    L = cab.length
    shots = [
        (cm, ct, (-1.0, 0.30, -0.95), (0, 2.0, -L / 2 + 6.0), 7.5),
        (cm, ct, (1.0, 0.06, 0.0), (0, 1.9, 0), 15.5),
        (cm, ct, (-0.3, 0.1, -1.0), (0, 1.9, -L / 2 + 0.5), 3.4),
        (mm, mt, (1.0, 0.18, 0.4), (0, 2.0, 0), 14.5),
        (pm, pt, (1.0, 0.7, 0.6), (0, 3.2, 0), 4.0),
    ]
    sheet = [tl.render(mesh, tex, dv, size=(1100, 460), centre=c, radius=r, bg=(205, 210, 214)) for mesh, tex, dv, c, r in shots]
    S = Image.new("RGB", (1100, 460 * len(sheet)), (205, 210, 214))
    for i, im in enumerate(sheet):
        S.paste(im, (0, 460 * i))
    S.save(out / "hs2.png")
    print(out / "hs2.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", action="store_true")
    a = ap.parse_args()
    if a.preview:
        preview()
    else:
        ap.error("use --preview; scripts/fleet/build.py writes the pack")
