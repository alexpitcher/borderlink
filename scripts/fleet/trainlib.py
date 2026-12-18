"""Shared geometry for BorderLink's original MTR 4 rolling stock (scripts/fleet/*.py).

Units are metres (= blocks). Model axes follow MTR: x across the car, y up, z along the car (centred on the car); `Y0` is subtracted
so the model works with `modelYOffset` 1.0 like most MTR 4 packs: rail top at y = -0.8, where the wheels of other MTR 4 packs (and
the 3D rails) meet the rail.

A body is lofted along z from a cross-section whose height and half-width vary with z (the side silhouette comes from a side
drawing, the plan taper from the nose shape). Sides take their texture straight from the side drawing (u along the car, v down
the side); the roof takes a separate plan band of the same atlas, so a windscreen or roof colour can be painted on it.
"""
import math

import numpy as np
from PIL import Image

Y0 = 0.8


class Mesh:
    def __init__(self):
        self.groups = {}   # group name -> list of (material, [(p, uv) x3])

    def tri(self, group, mat, a, b, c):
        self.groups.setdefault(group, []).append((mat, (a, b, c)))

    def quad(self, group, mat, a, b, c, d):
        """a b c d counter-clockwise seen from outside; each is (xyz, uv)."""
        self.tri(group, mat, a, b, c)
        self.tri(group, mat, a, c, d)

    def merge(self, other):
        for g, tris in other.groups.items():
            self.groups.setdefault(g, []).extend(tris)

    def mirrored_z(self):
        """The same mesh turned end for end (a cab at the other end): z -> -z, x -> -x keeps faces outward."""
        out = Mesh()
        for g, tris in self.groups.items():
            out.groups[g] = [(m, tuple(((-p[0], p[1], -p[2]), uv) for p, uv in t)) for m, t in tris]
        return out


# ------------------------------------------------------------------------------------------------ primitives

def box(mesh, group, mat, x0, y0, z0, x1, y1, z1, uv=(0.0, 0.0, 1.0, 1.0)):
    u0, v0, u1, v1 = uv
    P = lambda x, y, z: (x, y - Y0, z)
    faces = [
        [P(x0, y0, z1), P(x1, y0, z1), P(x1, y1, z1), P(x0, y1, z1)],   # +z
        [P(x1, y0, z0), P(x0, y0, z0), P(x0, y1, z0), P(x1, y1, z0)],   # -z
        [P(x1, y0, z1), P(x1, y0, z0), P(x1, y1, z0), P(x1, y1, z1)],   # +x
        [P(x0, y0, z0), P(x0, y0, z1), P(x0, y1, z1), P(x0, y1, z0)],   # -x
        [P(x0, y1, z1), P(x1, y1, z1), P(x1, y1, z0), P(x0, y1, z0)],   # +y
        [P(x0, y0, z0), P(x1, y0, z0), P(x1, y0, z1), P(x0, y0, z1)],   # -y
    ]
    uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
    for f in faces:
        mesh.quad(group, mat, *zip(f, uvs))


def cylinder_x(mesh, group, mat, cx, cy, cz, r, half_len, sides=10, uv=(0.0, 0.0, 1.0, 1.0)):
    """A cylinder along x (a wheel or an axle)."""
    u0, v0, u1, v1 = uv
    ring = [(cy + r * math.cos(2 * math.pi * i / sides), cz + r * math.sin(2 * math.pi * i / sides)) for i in range(sides)]
    for i in range(sides):
        (ya, za), (yb, zb) = ring[i], ring[(i + 1) % sides]
        a, b = (cx - half_len, ya - Y0, za), (cx + half_len, ya - Y0, za)
        c, d = (cx + half_len, yb - Y0, zb), (cx - half_len, yb - Y0, zb)
        mesh.quad(group, mat, (a, (u0, v1)), (d, (u1, v1)), (c, (u1, v0)), (b, (u0, v0)))
    for s in (-1, 1):
        x = cx + s * half_len
        cen = (x, cy - Y0, cz)
        for i in range(sides):
            (ya, za), (yb, zb) = ring[i], ring[(i + 1) % sides]
            p, q = (x, ya - Y0, za), (x, yb - Y0, zb)
            mid = ((u0 + u1) / 2, (v0 + v1) / 2)
            if s > 0:
                mesh.tri(group, mat, (cen, mid), (p, (u0, v0)), (q, (u1, v1)))
            else:
                mesh.tri(group, mat, (cen, mid), (q, (u1, v1)), (p, (u0, v0)))


def beam(mesh, group, mat, a, b, half, uv=(0.0, 0.0, 1.0, 1.0)):
    """A square-section beam of half-thickness `half` from point a to point b (rail-top based y): pantograph arms and the like."""
    a, b = np.array(a, float), np.array(b, float)
    d = b - a
    d /= np.linalg.norm(d)
    ref = np.array([1.0, 0.0, 0.0]) if abs(d[0]) < 0.9 else np.array([0.0, 1.0, 0.0])
    u = np.cross(d, ref); u /= np.linalg.norm(u)
    v = np.cross(d, u)
    corners = [u * half + v * half, -u * half + v * half, -u * half - v * half, u * half - v * half]
    P = lambda q: (float(q[0]), float(q[1]) - Y0, float(q[2]))
    u0, v0, u1, v1 = uv
    t = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
    for i in range(4):
        c, n = corners[i], corners[(i + 1) % 4]
        mesh.quad(group, mat, (P(a + c), t[0]), (P(a + n), t[1]), (P(b + n), t[2]), (P(b + c), t[3]))
    for end, sign in ((a, -1), (b, 1)):
        q = [P(end + c) for c in corners]
        if sign > 0:
            mesh.quad(group, mat, *zip(q, t))
        else:
            mesh.quad(group, mat, *zip(q[::-1], t))


def cylinder_y(mesh, group, mat, cx, y0, y1, cz, r, sides=10, uv=(0.0, 0.0, 1.0, 1.0)):
    """An upright cylinder (an insulator, a lamp post)."""
    u0, v0, u1, v1 = uv
    ring = [(cx + r * math.cos(2 * math.pi * i / sides), cz + r * math.sin(2 * math.pi * i / sides)) for i in range(sides)]
    for i in range(sides):
        (xa, za), (xb, zb) = ring[i], ring[(i + 1) % sides]
        mesh.quad(group, mat, ((xa, y0 - Y0, za), (u0, v1)), ((xa, y1 - Y0, za), (u0, v0)), ((xb, y1 - Y0, zb), (u1, v0)), ((xb, y0 - Y0, zb), (u1, v1)))
    for i in range(sides):
        (xa, za), (xb, zb) = ring[i], ring[(i + 1) % sides]
        mesh.tri(group, mat, ((cx, y1 - Y0, cz), (u0, v0)), ((xb, y1 - Y0, zb), (u1, v0)), ((xa, y1 - Y0, za), (u1, v1)))


def bellows(mesh, z_end, outward, depth, half_width, y_bottom, y_top):
    """Gangway bellows at a car end: a ribbed box `depth` long beyond z_end (outward +1 or -1), meeting the next car's bellows across
    the coupling gap. Modelled rather than left to MTR's gangway connector, which OBJ trains cannot walk through anyway."""
    za, zb = sorted((z_end - outward * 0.05, z_end + outward * depth))
    box(mesh, "bellows", "bellows", -half_width, y_bottom, za, half_width, y_top, zb, (0.0, 0.0, 1.0, 1.0))


def bellows_texture():
    im = Image.new("RGB", (32, 32), (30, 31, 34))
    px = im.load()
    for x in range(32):
        for y in range(32):
            if (x // 4 + y // 4) % 2 == 0 and y % 4 == 0:
                px[x, y] = (46, 47, 51)
    for y in range(0, 32, 4):
        for x in range(32):
            px[x, y] = (52, 53, 57)
    return im


# ------------------------------------------------------------------------------------------------ body loft

def loft(mesh, group, mat, zs, section, uvmap, cap_start=None, cap_end=None):
    """Loft a closed cross-section along the given z stations.

    `section(z)` returns the section as a list of (x, y) points (rail-top based y), from the left skirt over the roof to the right
    skirt (an open curve closed by the floor); `uvmap(z, i, x, y)` gives each point's texture coordinate. The caps (flat ends)
    take `cap_*` as (material, uv) or are left open."""
    rings = [section(z) for z in zs]
    n = len(rings[0])
    for k in range(len(zs) - 1):
        za, zb = zs[k], zs[k + 1]
        ra, rb = rings[k], rings[k + 1]
        for i in range(n - 1):
            pa, pb = ra[i], ra[i + 1]
            qa, qb = rb[i], rb[i + 1]
            A = ((pa[0], pa[1] - Y0, za), uvmap(za, i, *pa))
            B = ((pb[0], pb[1] - Y0, za), uvmap(za, i + 1, *pb))
            C = ((qb[0], qb[1] - Y0, zb), uvmap(zb, i + 1, *qb))
            D = ((qa[0], qa[1] - Y0, zb), uvmap(zb, i, *qa))
            mesh.quad(group, mat, A, D, C, B)
        # floor between the two skirts
        A = ((ra[-1][0], ra[-1][1] - Y0, za), (0.0, 0.99)); B = ((ra[0][0], ra[0][1] - Y0, za), (0.0, 0.99))
        C = ((rb[0][0], rb[0][1] - Y0, zb), (0.0, 0.99)); D = ((rb[-1][0], rb[-1][1] - Y0, zb), (0.0, 0.99))
        mesh.quad(group, "underframe", A, D, C, B)
    for cap, z, ring, flip in ((cap_start, zs[0], rings[0], True), (cap_end, zs[-1], rings[-1], False)):
        if not cap:
            continue
        cmat, cuv = cap
        cy = sum(p[1] for p in ring) / n
        cen = ((0.0, cy - Y0, z), cuv)
        for i in range(n):
            p, q = ring[i], ring[(i + 1) % n]
            P = ((p[0], p[1] - Y0, z), cuv); Q = ((q[0], q[1] - Y0, z), cuv)
            mesh.tri(group, cmat, cen, P, Q)   # both windings: an end seen from either side
            mesh.tri(group, cmat, cen, Q, P)


def section_points(half_width, y_bottom, y_top, profile):
    """A full section from a half profile of (x fraction of the half width, y fraction from bottom to top), bottom to roof centre."""
    half = [(half_width * xf, y_bottom + (y_top - y_bottom) * yf) for xf, yf in profile]
    left = [(-x, y) for x, y in half]
    right = [(x, y) for x, y in reversed(half[:-1])]
    return left + right


# ------------------------------------------------------------------------------------------------ export

def write_obj(mesh, path_obj, path_mtl, mtl_name, textures):
    """OBJ with one material per texture; `textures` maps material -> PNG file name (beside the OBJ)."""
    lines = [f"mtllib {mtl_name}"]
    vi = 1
    vs, vts, fs = [], [], []
    for g in sorted(mesh.groups):
        fs.append(f"g {g}")
        by_mat = {}
        for m, t in mesh.groups[g]:
            by_mat.setdefault(m, []).append(t)
        for m in sorted(by_mat):
            fs.append(f"usemtl {m}")
            for t in by_mat[m]:
                idx = []
                for p, uv in t:
                    vs.append("v %.4f %.4f %.4f" % p)
                    vts.append("vt %.5f %.5f" % (uv[0], 1.0 - uv[1]))
                    idx.append(vi)
                    vi += 1
                fs.append("f " + " ".join(f"{i}/{i}" for i in idx))
    path_obj.write_text("\n".join(lines + vs + vts + fs) + "\n")
    path_mtl.write_text("".join(f"newmtl {m}\nKa 1 1 1\nKd 1 1 1\nmap_Kd {png}\n\n" for m, png in sorted(textures.items())))


def door_groups(mesh, prefix="door", slide=None):
    """Rename each door leaf group (any group starting with `prefix`) by its side and number: door_L_<n> on +x, door_R_<n> on -x
    (MTR's convention, doorXMultiplier +1 and -1). Returns {group: (signed slide direction or centre z, length along z)}.
    `slide(group, centre z)` gives a leaf's direction (+1/-1); by default each leaf slides towards the nearer end of the car."""
    out, leaves = Mesh(), []
    for g, tris in mesh.groups.items():
        if not g.startswith(prefix):
            out.groups[g] = tris
            continue
        pts = [p for _, t in tris for p, _ in t]
        xs, zs = [p[0] for p in pts], [p[2] for p in pts]
        zc = (min(zs) + max(zs)) / 2
        leaves.append((sum(xs) > 0, zc if slide is None else slide(g, zc) * 1.0, max(zs) - min(zs), tris, zc))
    info = {}
    for left in (True, False):
        for n, (_, zc, length, tris, _z) in enumerate(sorted((l for l in leaves if l[0] == left), key=lambda l: l[4]), 1):
            name = f"door_{'L' if left else 'R'}_{n}"
            out.groups[name] = tris
            info[name] = (zc, length)
    return out, info


def part(name, door_x=0.0, door_z=0.0, stage="EXTERIOR"):
    """One MTR 4 model part, positioned once at the origin; a door slides `door_z` sixteenths of a block (PLUG_FAST)."""
    return {"names": [name], "positionDefinitions": ["origin"], "condition": "NORMAL", "renderStage": stage, "type": "NORMAL",
            "displayXPadding": 0.0, "displayYPadding": 0.0, "displayColorCjk": "", "displayColor": "", "displayMaxLineHeight": 0.0,
            "displayCjkSizeRatio": 0.0, "displayOptions": [], "displayPadZeros": 0.0, "displayType": "DESTINATION", "displayDefaultText": "",
            "doorXMultiplier": door_x, "doorZMultiplier": door_z, "doorAnimationType": "PLUG_FAST",
            "renderFromOpeningDoorTime": 0, "renderUntilOpeningDoorTime": 0, "renderFromClosingDoorTime": 0, "renderUntilClosingDoorTime": 0,
            "flashOffTime": 0, "flashOnTime": 0}


def model_properties(mesh, doors, gangway):
    """Properties for a model: each group a part; each door leaf slides its own length towards the nearer end of the car."""
    parts = []
    for g in sorted(mesh.groups):
        if g in doors:
            zc, length = doors[g]
            # MTR loads OBJ models turned about y (x and z negated), so a slide towards +z in the OBJ is a negative doorZMultiplier;
            # verified in a client on Core: with the sign the other way, bi-parting leaves closed onto each other instead of parting
            parts.append(part(g, 1.0 if "_L_" in g else -1.0, round(-math.copysign(length * 16, zc), 3)))
        else:
            parts.append(part(g))
    props = {"modelYOffset": 1.0, "parts": parts}
    props.update(gangway)
    return props


POSITIONS = {"positionDefinitions": [{"name": "origin", "positions": [{"x": 0.0, "y": 0.0, "z": 0.0}], "positionsFlipped": []}]}


# ------------------------------------------------------------------------------------------------ preview

def render(mesh, textures, direction, size=(1200, 500), centre=(0, 1.8, 0), radius=14.0, bg=(214, 222, 230), up=(0, 1, 0), ambient=0.55):
    """Orthographic z-buffered render, textured, with simple directional shading. `textures` maps material -> PIL image."""
    W, H = size
    d = np.array(direction, float); d /= np.linalg.norm(d)
    right = np.cross(np.array(up, float), d); right /= np.linalg.norm(right)
    upv = np.cross(d, right)
    scale = W / (2 * radius)
    img = np.zeros((H, W, 3), float); img[:] = bg
    zbuf = np.full((H, W), -1e9)
    light = np.array([0.35, 0.85, 0.4]); light /= np.linalg.norm(light)
    tex = {m: np.asarray(im.convert("RGB"), float) for m, im in textures.items()}
    c = np.array(centre, float) - np.array([0, Y0, 0])
    for g, tris in mesh.groups.items():
        for m, t in tris:
            P = np.array([p for p, _ in t], float) - c
            UV = np.array([uv for _, uv in t], float)
            n = np.cross(P[1] - P[0], P[2] - P[0])
            ln = np.linalg.norm(n)
            if ln == 0 or np.dot(n, d) <= 0:   # back-facing
                continue
            n /= ln
            shade = ambient + (1 - ambient) * max(0.0, float(np.dot(n, light)))
            sx = W / 2 + (P @ right) * scale
            sy = H / 2 - (P @ upv) * scale
            depth = P @ d
            x0, x1 = int(max(0, np.floor(sx.min()))), int(min(W - 1, np.ceil(sx.max())))
            y0, y1 = int(max(0, np.floor(sy.min()))), int(min(H - 1, np.ceil(sy.max())))
            if x0 > x1 or y0 > y1:
                continue
            xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            den = (sy[1] - sy[2]) * (sx[0] - sx[2]) + (sx[2] - sx[1]) * (sy[0] - sy[2])
            if abs(den) < 1e-12:
                continue
            w0 = ((sy[1] - sy[2]) * (xs - sx[2]) + (sx[2] - sx[1]) * (ys - sy[2])) / den
            w1 = ((sy[2] - sy[0]) * (xs - sx[2]) + (sx[0] - sx[2]) * (ys - sy[2])) / den
            w2 = 1 - w0 - w1
            inside = (w0 >= -1e-6) & (w1 >= -1e-6) & (w2 >= -1e-6)
            if not inside.any():
                continue
            z = w0 * depth[0] + w1 * depth[1] + w2 * depth[2]
            sub = zbuf[y0:y1 + 1, x0:x1 + 1]
            vis = inside & (z > sub)
            if not vis.any():
                continue
            u = w0 * UV[0, 0] + w1 * UV[1, 0] + w2 * UV[2, 0]
            v = w0 * UV[0, 1] + w1 * UV[1, 1] + w2 * UV[2, 1]
            T = tex[m]
            th, tw = T.shape[:2]
            col = T[np.clip((v * th).astype(int), 0, th - 1), np.clip((u * tw).astype(int), 0, tw - 1)]
            reg = img[y0:y1 + 1, x0:x1 + 1]
            reg[vis] = col[vis] * shade
            sub[vis] = z[vis]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))


def render_persp(mesh, textures, eye, target, fov_deg=35.0, size=(1280, 960), bg=(200, 210, 222), ambient=0.7, up=(0, 1, 0)):
    """Perspective, z-buffered, textured preview (for matching a model to a photograph or render). `eye` and `target` are in
    model coordinates (y already has Y0 applied, like the meshes)."""
    W, H = size
    eye, target = np.array(eye, float), np.array(target, float)
    fwd = target - eye; fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, np.array(up, float)); right /= np.linalg.norm(right)
    upv = np.cross(right, fwd)
    f = (W / 2) / math.tan(math.radians(fov_deg) / 2)
    img = np.zeros((H, W, 3), float); img[:] = bg
    zbuf = np.full((H, W), np.inf)
    light = np.array([0.35, 0.85, 0.4]); light /= np.linalg.norm(light)
    tex = {m: np.asarray(im.convert("RGB"), float) for m, im in textures.items()}
    for g, tris in mesh.groups.items():
        for m, t in tris:
            P = np.array([p for p, _ in t], float)
            Q = P - eye
            n = np.cross(P[1] - P[0], P[2] - P[0])
            ln = np.linalg.norm(n)
            if ln == 0 or np.dot(n, Q[0]) >= 0:
                continue
            n /= ln
            zc = Q @ fwd
            if (zc < 0.2).any():
                continue
            sx = W / 2 + f * (Q @ right) / zc
            sy = H / 2 - f * (Q @ upv) / zc
            shade = ambient + (1 - ambient) * max(0.0, float(np.dot(n, light)))
            x0, x1 = int(max(0, np.floor(sx.min()))), int(min(W - 1, np.ceil(sx.max())))
            y0, y1 = int(max(0, np.floor(sy.min()))), int(min(H - 1, np.ceil(sy.max())))
            if x0 > x1 or y0 > y1:
                continue
            xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
            den = (sy[1] - sy[2]) * (sx[0] - sx[2]) + (sx[2] - sx[1]) * (sy[0] - sy[2])
            if abs(den) < 1e-12:
                continue
            l0 = ((sy[1] - sy[2]) * (xs - sx[2]) + (sx[2] - sx[1]) * (ys - sy[2])) / den
            l1 = ((sy[2] - sy[0]) * (xs - sx[2]) + (sx[0] - sx[2]) * (ys - sy[2])) / den
            l2 = 1 - l0 - l1
            inside = (l0 >= -1e-6) & (l1 >= -1e-6) & (l2 >= -1e-6)
            if not inside.any():
                continue
            w = 1.0 / zc
            iw = l0 * w[0] + l1 * w[1] + l2 * w[2]
            depth = 1.0 / iw
            sub = zbuf[y0:y1 + 1, x0:x1 + 1]
            vis = inside & (depth < sub)
            if not vis.any():
                continue
            UV = np.array([uv for _, uv in t], float)
            u = (l0 * w[0] * UV[0, 0] + l1 * w[1] * UV[1, 0] + l2 * w[2] * UV[2, 0]) * depth
            v = (l0 * w[0] * UV[0, 1] + l1 * w[1] * UV[1, 1] + l2 * w[2] * UV[2, 1]) * depth
            T = tex[m]
            th, tw = T.shape[:2]
            col = T[np.clip((v * th).astype(int), 0, th - 1), np.clip((u * tw).astype(int), 0, tw - 1)]
            reg = img[y0:y1 + 1, x0:x1 + 1]
            reg[vis] = col[vis] * shade
            sub[vis] = depth[vis]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
