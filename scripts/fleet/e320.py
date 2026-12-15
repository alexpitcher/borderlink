#!/usr/bin/env python3
"""Eurostar e320 (Class 374) for MTR 4, built from a measured side drawing.

    python3 scripts/fleet/e320.py --preview   # build/fleet-preview/e320.png: the cars from several angles, for design review
    python3 scripts/fleet/e320.py             # write the models into resourcepacks/borderlink-fleet
    python3 scripts/fleet/e320.py --check     # regenerate in a temporary folder and compare with the committed pack

Source: GB Trains' indicative side drawing of the Class 374 at 10 px per metre ("Drawing: GB Trains, gbtrains.uk, CC BY 4.0"),
rasterised at 80 px per metre into assets-src/fleet/e320/374_side_x8.png. Its outline gives each car's side silhouette (nose,
roof, raised roof, skirts); its colours are the side livery, mapped onto the model's sides. The plan taper of the nose, the
roof, windscreen, bogies, pantographs and doors are modelled here. Branding (the circled star and the lowercase italic
wordmark) is added, since the drawing leaves it out.
"""
import argparse, json, math, sys, tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
import trainlib as tl

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "assets-src/fleet/e320/374_side_x8.png"
FONT = ROOT / "assets-src/fonts/PlayfairDisplay-Italic.ttf"
PX = 80.0          # pixels per metre in the source
RAIL = 357         # source row of the rail top
BODY_BOTTOM = 331  # source row of the body's underside (skirt bottom)
HALF_W = 1.475     # half body width (2.95 m)
NOSE_LEN = 6.4     # metres over which the nose narrows in plan
TIP = 0.45         # metres over which the nose tip rounds off
TEX_W, TEX_H, PLAN_Y = 2048, 512, 384

# half section, bottom (skirt) to roof centre: (fraction of half width, fraction of height between bottom and top)
PROFILE = [(0.95, 0.0), (0.985, 0.06), (1.0, 0.2), (1.0, 0.55), (0.985, 0.70), (0.94, 0.80), (0.82, 0.88), (0.62, 0.945), (0.34, 0.985), (0.0, 1.0)]
ROOF_FROM = 6      # profile points from here up take the plan (roof) band of the texture


def source():
    return np.asarray(Image.open(SRC).convert("RGB")).astype(int)


def car_extents(img):
    """(start, end) source columns of each car's body, between the gangway bellows (bellows read grey or dark brown at row 100)."""
    bellows = {(140, 144, 151), (50, 46, 40), (82, 82, 81), (29, 29, 28), (26, 26, 26), (72, 68, 63)}
    nonwhite = img[:RAIL].sum(axis=2) < 740
    cars, start = [], None
    for c in range(img.shape[1]):
        is_body = nonwhite[40:300, c].sum() > 120 and tuple(img[100, c]) not in bellows
        if is_body and start is None:
            start = c
        if not is_body and start is not None:
            if c - start > 800:
                cars.append((start, c))
            start = None
    # the nose tip is too thin for the test above: the first car starts at the first drawn column
    first = int(np.argmax(nonwhite[:BODY_BOTTOM].any(axis=0)))
    cars[0] = (first, cars[0][1])
    return cars


def silhouette(img, c0, c1):
    nonwhite = img[:BODY_BOTTOM + 1].sum(axis=2) < 740
    top, bottom = [], []
    for c in range(c0, c1):
        rows = np.nonzero(nonwhite[:, c])[0]
        top.append(int(rows[0]) if len(rows) else BODY_BOTTOM - 1)
        bottom.append(BODY_BOTTOM if len(rows) and rows[-1] >= BODY_BOTTOM - 1 else int(rows[-1]) if len(rows) else BODY_BOTTOM)
    return np.array(top), np.array(bottom)


def door_spans(img, c0, c1):
    """Door leaves: columns of the light door grey at mid height."""
    grey = np.array([abs(img[100, c] - (183, 186, 196)).sum() < 12 for c in range(c0, c1)])
    spans, s = [], None
    for i, g in enumerate(grey):
        if g and s is None:
            s = i
        if not g and s is not None:
            if i - s > 40:
                spans.append((s, i))
            s = None
    return spans


class Car:
    def __init__(self, img, c0, c1, cab):
        self.img, self.c0, self.c1, self.cab = img, c0, c1, cab
        self.top, self.bottom = silhouette(img, c0, c1)
        self.length = (c1 - c0) / PX
        self.doors = door_spans(img, c0, c1)

    # source column for a z (car centred on z = 0, the cab, if any, at -z)
    def col(self, z):
        return (z + self.length / 2) * PX

    def heights(self, z):
        i = int(np.clip(round(self.col(z)), 0, len(self.top) - 1))
        return (RAIL - self.bottom[i]) / PX, (RAIL - self.top[i]) / PX

    def half_width(self, z):
        if not self.cab:
            return HALF_W
        d = z + self.length / 2
        t = min(max(d / NOSE_LEN, 0.0), 1.0)
        return HALF_W * (0.30 + 0.70 * math.sqrt(1 - (1 - t) ** 2.2)) * self.tip(d)

    @staticmethod
    def tip(d):
        """The last half metre of the nose rounds off towards its point (1 elsewhere)."""
        return math.sqrt(max(0.0, min(1.0, d / TIP))) if d < TIP else 1.0

    def section(self, z):
        yb, yt = self.heights(z)
        if self.cab:   # the tip rounds towards the middle of the nose's front edge
            d = z + self.length / 2
            k = self.tip(d)
            yc = yb + (yt - yb) * 0.42
            yb, yt = yc + (yb - yc) * k, yc + (yt - yc) * k
        return tl.section_points(self.half_width(z), yb, yt, PROFILE)

    def uv(self, z, i, x, y):
        n = len(PROFILE)
        k = i if i < n else 2 * n - 2 - i     # profile index on either side
        u = self.col(z) / (self.c1 - self.c0)
        if k >= ROOF_FROM:
            xf = x / max(self.half_width(z), 1e-6)
            return u, (PLAN_Y + (xf * 0.5 + 0.5) * (TEX_H - PLAN_Y - 1)) / TEX_H
        j = int(np.clip(round(self.col(z)), 0, len(self.top) - 1))
        row = np.clip(RAIL - y * PX, self.top[j] + 5, self.bottom[j] - 2)
        return u, row / TEX_H

    def stations(self):
        L = self.length
        zs = []
        z = -L / 2
        while z < L / 2:
            zs.append(z)
            step = 0.1 if (self.cab and z < -L / 2 + NOSE_LEN + 0.5) else 0.4
            z += step
        zs.append(L / 2)
        if self.cab:   # fine steps through the rounded tip
            zs = [-L / 2 + TIP * (i / 12) ** 2 for i in range(1, 12)] + [z for z in zs if z >= -L / 2 + TIP]
        return zs

    # ------------------------------------------------------------------------------------------ texture

    def texture(self, doorways=True):
        w = self.c1 - self.c0
        side = Image.fromarray(self.img[:TEX_H, self.c0:self.c1].clip(0, 255).astype(np.uint8)).crop((0, 0, w, PLAN_Y))
        atlas = Image.new("RGB", (w, TEX_H), (20, 53, 110))
        atlas.paste(side, (0, 0))
        d = ImageDraw.Draw(atlas)
        # behind each door leaf: the dark doorway (the leaf itself is a separate, moving part)
        for s, e in (self.doors if doorways else []):
            d.rectangle((s + 3, 80, e - 3, BODY_BOTTOM - 58), fill=(44, 46, 52))
        # plan band: the roof in the body's upper navy, a grey roof walkway, and the windscreen on the cab
        navy = tuple(int(v) for v in np.median(self.img[60:70, self.c0 + 900:self.c0 + 1000].reshape(-1, 3), axis=0))
        d.rectangle((0, PLAN_Y, w, TEX_H), fill=navy)
        mid = (PLAN_Y + TEX_H) // 2
        d.rectangle((int((NOSE_LEN + 1.5) * PX) if self.cab else 0, mid - 10, w, mid + 10), fill=(46, 52, 64))   # roof walkway
        if self.cab:
            def px(m):
                return int(m * PX)
            # windscreen: a rounded wraparound on the nose top, its sides following the yellow stripe
            ws = [(px(1.05), mid), (px(1.4), PLAN_Y + 22), (px(2.9), PLAN_Y + 12), (px(3.5), PLAN_Y + 18),
                  (px(3.5), TEX_H - 18), (px(2.9), TEX_H - 12), (px(1.4), TEX_H - 22)]
            d.polygon(ws, fill=(18, 24, 34))
            d.line([(px(1.6), PLAN_Y + 30), (px(3.2), PLAN_Y + 22)], fill=(70, 86, 108), width=6)
        return atlas.resize((TEX_W, TEX_H), Image.LANCZOS)

    BRAND = (9.35, 1.72, None, 0.54)   # decal: start (m from the nose tip), centre height (m above rail), length (from the text), height

    def brand_size(self):
        z0, yc, _, height = self.BRAND
        h = int(height * PX)
        f = ImageFont.truetype(str(FONT), int(h * 0.82))
        f.set_variation_by_name("SemiBold Italic")
        r = int(h * 0.38)
        w = 2 * r + 8 + 14 + int(f.getlength("eurostar")) + 10
        return z0, yc, w / PX, height, f, r

    def brand_texture(self):
        """The circled star and the lowercase italic wordmark, white on the body navy (an opaque decal on each side)."""
        z0, yc, length, height, f, r = self.brand_size()
        w, h = int(round(length * PX)), int(height * PX)
        navy = tuple(int(v) for v in self.img[int(RAIL - yc * PX), self.c0 + int((z0 + length / 2) * PX)])
        atlas = Image.new("RGB", (w, h), navy)
        d = ImageDraw.Draw(atlas)
        x0, y0 = r + 8, h // 2
        d.ellipse((x0 - r, y0 - r, x0 + r, y0 + r), outline=(255, 255, 255), width=5)
        pts = []
        for k in range(12):
            a = math.pi / 2 + k * math.pi / 6
            rr = r - 7 if k % 2 == 0 else (r - 7) * 0.42
            pts.append((x0 + rr * math.cos(a), y0 - rr * math.sin(a)))
        d.polygon(pts, fill=(255, 255, 255))
        d.text((x0 + r + 14, y0 + 2), "eurostar", font=f, fill=(255, 255, 255), anchor="lm")
        return atlas

    def add_brand(self, m):
        z0, yc, length, height, _, _ = self.brand_size()
        za, zb = z0 - self.length / 2, z0 + length - self.length / 2
        ya, yb = yc - height / 2 - tl.Y0, yc + height / 2 - tl.Y0
        x = HALF_W + 0.014
        # each side reads front to back from the nose
        m.quad("body", "brand", ((x, ya, zb), (0, 1)), ((x, ya, za), (1, 1)), ((x, yb, za), (1, 0)), ((x, yb, zb), (0, 0)))
        m.quad("body", "brand", ((-x, ya, za), (0, 1)), ((-x, ya, zb), (1, 1)), ((-x, yb, zb), (1, 0)), ((-x, yb, za), (0, 0)))

    # ------------------------------------------------------------------------------------------ mesh

    def mesh(self, pantograph=False):
        m = tl.Mesh()
        zs = self.stations()
        tl.loft(m, "body", "body", zs, self.section, self.uv,
                cap_start=None if self.cab else ("dark", (0.5, 0.995)), cap_end=("dark", (0.5, 0.995)))
        self.add_doors(m)
        if self.cab:
            self.add_brand(m)
            z = zs[0]   # close the nose point
            ring = self.section(z)
            cen = ((0.0, sum(p[1] for p in ring) / len(ring) - tl.Y0, z - 0.01), self.uv(z, len(PROFILE) - 1, 0.0, ring[len(PROFILE) - 1][1]))
            for i in range(len(ring)):
                p, q = ring[i], ring[(i + 1) % len(ring)]
                P = ((p[0], p[1] - tl.Y0, z), self.uv(z, i, *p)); Q = ((q[0], q[1] - tl.Y0, z), self.uv(z, (i + 1) % len(ring), *q))
                m.tri("body", "body", cen, P, Q); m.tri("body", "body", cen, Q, P)
        for bz in self.bogie_positions():
            self.bogie(m, bz)
        box_uv = (0.0, 0.99, 0.01, 1.0)
        tl.box(m, "underframe", "dark", -1.2, 0.35, -self.length / 2 + 3, 1.2, 0.42, self.length / 2 - 3, box_uv)
        if pantograph:
            self.pantograph(m, self.length / 2 - 4.2)
        return m

    def add_doors(self, m):
        """Each door leaf, both sides: a panel just proud of the body, carrying the drawing's door, in its own group."""
        for sign in (1, -1):
            for s, e in self.doors:
                side = f"door{'+' if sign > 0 else '-'}{s}"   # one group per leaf; tl.door_groups names them for MTR
                za, zb = s / PX - self.length / 2, e / PX - self.length / 2
                ya, yb = (RAIL - (BODY_BOTTOM - 56)) / PX, (RAIL - 78) / PX
                x = sign * (HALF_W * 1.0 + 0.012)
                ua, ub = s / (self.c1 - self.c0), e / (self.c1 - self.c0)
                va, vb = 78 / TEX_H, (BODY_BOTTOM - 56) / TEX_H
                P = lambda z, y: (x, y - tl.Y0, z)
                if sign < 0:
                    m.quad(side, "leaf", (P(za, ya), (ua, vb)), (P(zb, ya), (ub, vb)), (P(zb, yb), (ub, va)), (P(za, yb), (ua, va)))
                else:
                    m.quad(side, "leaf", (P(zb, ya), (ub, vb)), (P(za, ya), (ua, vb)), (P(za, yb), (ua, va)), (P(zb, yb), (ub, va)))

    def bogie_positions(self):
        if self.cab:   # measured: bogie centres 4.98 m and 22.35 m from the nose tip
            return [4.98 - self.length / 2, 22.35 - self.length / 2]
        return [-17.375 / 2, 17.375 / 2]

    def bogie(self, m, bz):
        uv = (0.0, 0.99, 0.01, 1.0)
        for s in (-1, 1):
            tl.box(m, "bogie", "dark", s * 1.02 - 0.09, 0.42, bz - 1.6, s * 1.02 + 0.09, 0.78, bz + 1.6, uv)     # side frame
            tl.box(m, "bogie", "dark", s * 1.12 - 0.12, 0.55, bz - 0.35, s * 1.12 + 0.12, 0.72, bz + 0.35, uv)   # axlebox spring
        tl.box(m, "bogie", "dark", -1.0, 0.5, bz - 0.25, 1.0, 0.68, bz + 0.25, uv)                              # bolster
        for az in (bz - 1.25, bz + 1.25):
            for s in (-1, 1):
                tl.cylinder_x(m, "bogie", "wheel", s * 0.73, 0.46, az, 0.46, 0.07, 14)
            tl.cylinder_x(m, "bogie", "dark", 0.0, 0.46, az, 0.08, 0.68, 8, uv)

    def pantograph(self, m, pz):
        uv = (0.0, 0.99, 0.01, 1.0)
        yb, yt = self.heights(pz)
        y = yt
        tl.box(m, "pantograph", "dark", -0.6, y, pz - 0.7, 0.6, y + 0.12, pz + 0.7, uv)          # base frame
        tl.box(m, "pantograph", "dark", -0.25, y + 0.12, pz - 0.55, 0.25, y + 0.35, pz - 0.35, uv)  # insulators
        tl.box(m, "pantograph", "dark", -0.25, y + 0.12, pz + 0.35, 0.25, y + 0.35, pz + 0.55, uv)
        # folded arms: lower arm back along the roof, upper arm forward, head across
        tl.box(m, "pantograph", "dark", -0.04, y + 0.35, pz - 0.2, 0.04, y + 0.45, pz + 1.3, uv)
        tl.box(m, "pantograph", "dark", -0.04, y + 0.45, pz - 1.2, 0.04, y + 0.53, pz + 1.3, uv)
        tl.box(m, "pantograph", "dark", -0.98, y + 0.53, pz - 1.25, 0.98, y + 0.58, pz - 1.15, uv)


def build():
    img = source()
    cars = car_extents(img)
    end = Car(img, cars[0][0], cars[0][1], cab=True)
    panto = Car(img, cars[1][0], cars[1][1], cab=False)
    mid = Car(img, cars[2][0], cars[2][1], cab=False)
    return {"end": end, "panto": panto, "mid": mid}, cars


PACK = ROOT / "resourcepacks/borderlink-fleet"
NS = "borderlink_fleet"
GAP = 0.32          # half the 0.64 m between bodies in the drawing (the gangway bellows), as coupling padding at each gangway end
SOUND = "class_802"  # MTR's built-in legacy sounds of a modern British high-speed unit
NAVY = "14356E"
SHADES = {"dark": (40, 42, 46), "wheel": (90, 92, 96), "gangway": (34, 35, 38)}


def gangway(ref):
    g = {f"gangway{a}{b}Resource": ref("gangway.png") for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")}
    g.update({f"barrier{a}{b}Resource": "" for a in ("Inner", "Outer") for b in ("Side", "Top", "Bottom")})
    g.update({"gangwayWidth": 1.5, "gangwayHeight": 2.25, "gangwayYOffset": 1.0, "gangwayZOffset": 0.5,
              "barrierWidth": 2.25, "barrierHeight": 1.0, "barrierYOffset": 1.25, "barrierZOffset": 0.25})
    return g


def generate(out):
    cars, _ = build()
    folder = out / "assets" / NS / "e320"
    folder.mkdir(parents=True, exist_ok=True)
    ref = lambda name: f"{NS}:e320/{name}"
    for name, rgb in SHADES.items():
        Image.new("RGB", (16, 16), rgb).save(folder / f"{name}.png")
    cars["end"].brand_texture().save(folder / "brand.png")
    for k, car in cars.items():
        car.texture().save(folder / f"{k}.png")
        car.texture(doorways=False).save(folder / f"{k}_leaf.png")
    end = cars["end"]
    models = {   # model -> (car, mesh, cab at +z, cab at -z)
        "cab": ("end", end.mesh().mirrored_z(), True, False),
        "cab_back": ("end", end.mesh(), False, True),
        "pantograph": ("panto", cars["panto"].mesh(pantograph=True), False, False),
        "trailer": ("mid", cars["mid"].mesh(), False, False),
    }
    names = {"cab": "Forwards", "cab_back": "Backwards", "pantograph": "Pantograph", "trailer": "Trailer"}
    vehicles = []
    for model, (k, mesh, front, back) in models.items():
        car = cars[k]
        mesh, doors = tl.door_groups(mesh)
        mats = {"body": f"{k}.png", "leaf": f"{k}_leaf.png", "underframe": "dark.png", "dark": "dark.png", "wheel": "wheel.png", "brand": "brand.png"}
        used = {m for tris in mesh.groups.values() for m, _ in tris}
        tl.write_obj(mesh, folder / f"{model}.obj", folder / f"{model}.mtl", f"{model}.mtl", {m: f for m, f in mats.items() if m in used})
        write_json(folder / f"{model}_properties.json", tl.model_properties(mesh, doors, gangway(ref)))
        write_json(folder / f"{model}_positions.json", tl.POSITIONS)
        bogies = sorted(round(-z if front else z, 4) for z in car.bogie_positions())
        vehicles.append({
            "id": f"borderlink_e320_{model}", "name": f"Eurostar e320 ({names[model]})", "color": NAVY, "transportMode": "TRAIN",
            "length": round(car.length, 4), "width": round(2 * HALF_W, 3), "bogie1Position": bogies[0], "bogie2Position": bogies[1],
            "couplingPadding1": 0.0 if front else GAP, "couplingPadding2": 0.0 if back else GAP,
            "description": "Class 374, 16 cars as two half-sets: a cab at each end, pantograph cars behind the cabs, trailers between.",
            "wikipediaArticle": "British_Rail_Class_374", "tags": [],
            "models": [{"modelResource": ref(f"{model}.obj"), "textureResource": ref(k), "modelPropertiesResource": ref(f"{model}_properties.json"),
                        "positionDefinitionsResource": ref(f"{model}_positions.json"), "flipTextureV": True}],
            "bogie1Models": [], "bogie2Models": [], "hasGangway1": not front, "hasGangway2": not back, "hasBarrier1": False, "hasBarrier2": False,
            "legacyRiderOffset": 0.1, "bveSoundBaseResource": "", "legacySpeedSoundBaseResource": SOUND, "legacySpeedSoundCount": 117,
            "legacyUseAccelerationSoundsWhenCoasting": False, "legacyConstantPlaybackSpeed": False,
            "legacyDoorSoundBaseResource": SOUND, "legacyDoorCloseSoundTime": 0.0})
    write_json(out / "assets/mtr/mtr_custom_resources.json", {"vehicles": vehicles})
    write_json(out / "pack.mcmeta", {"pack": {"pack_format": 15, "description": "BorderLink original fleet for MTR 4 (Eurostar e320)"}})
    return vehicles


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(data, indent=2, ensure_ascii=False) + "\n").encode())


def check(out):
    def listing(folder):
        return {p.relative_to(folder) for p in folder.rglob("*") if p.is_file()}
    with tempfile.TemporaryDirectory() as tmp:
        exp = Path(tmp)
        generate(exp)
        changed = listing(exp) ^ listing(out)
        for path in listing(exp) - changed:
            if path.suffix == ".png":
                with Image.open(exp / path) as a, Image.open(out / path) as b:
                    if a.size != b.size or a.convert("RGBA").tobytes() != b.convert("RGBA").tobytes():
                        changed.add(path)
            elif (exp / path).read_bytes() != (out / path).read_bytes():
                changed.add(path)
        if changed:
            raise SystemExit("fleet pack differs from source: " + ", ".join(map(str, sorted(changed))))
    print(f"Verified the e320 in {out}")


def preview():
    cars, extents = build()
    out = ROOT / "build/fleet-preview"
    out.mkdir(parents=True, exist_ok=True)
    print("cars (source columns):", extents[:3], "lengths:", {k: round(c.length, 2) for k, c in cars.items()},
          "doors:", {k: len(c.doors) for k, c in cars.items()})
    tex = {k: c.texture() for k, c in cars.items()}
    leaf = {k: c.texture(doorways=False) for k, c in cars.items()}
    brand = cars["end"].brand_texture()
    dark = Image.new("RGB", (8, 8), (40, 42, 46))
    wheel = Image.new("RGB", (8, 8), (90, 92, 96))
    end_mesh = cars["end"].mesh()
    panto_mesh = cars["panto"].mesh(pantograph=True)
    sheet = []
    shots = [
        (end_mesh, "end", (-1.0, 0.35, -1.2), (0, 2.0, -6), 9.0),
        (end_mesh, "end", (1.0, 0.18, 0.0), (0, 2.0, 0), 14.0),
        (end_mesh, "end", (-0.15, 0.25, -1.0), (0, 2.0, -12), 3.4),
        (end_mesh, "end", (-0.9, 1.4, -0.5), (0, 2.0, -7), 8.5),
        (panto_mesh, "panto", (1.0, 0.45, 0.6), (0, 2.2, 0), 13.5),
    ]
    for mesh, k, direction, centre, radius in shots:
        sheet.append(tl.render(mesh, {"body": tex[k], "leaf": leaf[k], "dark": dark, "wheel": wheel, "underframe": dark, "brand": brand}, direction,
                               size=(1100, 460), centre=centre, radius=radius))
    S = Image.new("RGB", (1100, 460 * len(sheet)), (214, 222, 230))
    for i, im in enumerate(sheet):
        S.paste(im, (0, 460 * i))
    S.save(out / "e320.png")
    z0, yc, length, height, _, _ = cars["end"].brand_size()
    zc = z0 + length / 2 - cars["end"].length / 2
    close = [tl.render(end_mesh, {"body": tex["end"], "leaf": leaf["end"], "dark": dark, "wheel": wheel, "underframe": dark, "brand": brand}, dv,
                       size=(900, 300), centre=(0, yc, zc), radius=4.0) for dv in ((-1, 0.05, 0), (1, 0.05, 0))]
    C = Image.new("RGB", (900, 600)); C.paste(close[0], (0, 0)); C.paste(close[1], (0, 300)); C.save(out / "e320_branding.png")
    tex["end"].save(out / "e320_end_texture.png")
    print(out / "e320.png")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", action="store_true")
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    if a.preview:
        preview()
    elif a.check:
        check(PACK)
    else:
        for v in generate(PACK):
            print(v["id"], v["length"], v["bogie1Position"], v["bogie2Position"])
