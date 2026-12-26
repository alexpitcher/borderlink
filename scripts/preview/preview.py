#!/usr/bin/env python3
"""Design preview: renders a BorderLink block/item model to a PNG contact sheet in about a second, with no Java, Minecraft or Gradle.

Use it BEFORE building and testing an in-game asset: show the picture to the owner and iterate on the design from there.

    python3 scripts/preview/preview.py security_ceiling_light                        # a runtime model (models/block|item/<name>.json)
    python3 scripts/preview/preview.py scripts/preview/recipes/security_light.json   # a recipe: scene parts plus states (idle / alarm ...)
    python3 scripts/preview/preview.py --bb assets-src/blockbench/x.bbmodel --output x   # straight from the editable source, nothing written
    options: --views iso_nw,front,top,below,gui   --dark (emissive parts glow, the rest is dim)   --state alarm   --out file.png   --size 360

Needs Pillow and numpy (``pip3 install pillow numpy``). Orthographic, nearest-neighbour textures, vanilla face shading, element rotation,
emissive faces (Forge ``forge_data``), translucent models, ``parent`` chains, flat ``item/generated`` sprites. A one-block scale bar is drawn (``--frame`` adds the block outline). Not covered (say so when showing): anything a renderer draws at runtime (give it a stand-in "extras" element in a recipe),
GUI screens, world lighting, shaders and animation. The ``gui`` view approximates the inventory icon from the model's ``display.gui``.
"""
import argparse
import io
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
RES = os.path.join(ROOT, "src", "main", "resources", "assets", "borderlink")
sys.path.insert(0, os.path.join(ROOT, "scripts"))

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}
NORMALS = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
VIEWS = {  # direction from the model towards the camera (x east, y up, z south)
    "front": (0, 0, -1), "back": (0, 0, 1), "left": (-1, 0, 0), "right": (1, 0, 0), "top": (0, 1, 0), "below": (0, -1, 0),
    "iso_ne": (1, 0.8, -1), "iso_nw": (-1, 0.8, -1), "iso_se": (1, 0.8, 1), "iso_sw": (-1, 0.8, 1), "iso_below": (-1, -0.8, -1),
}
DEFAULT_VIEWS = ["iso_nw", "iso_se", "front", "right", "top", "below"]


# ------------------------------------------------------------------------------------------------ loading

def _res_path(ref, kind):
    ns, _, path = ref.rpartition(":")
    if ns not in ("", "borderlink"):
        return None
    return os.path.join(RES, kind, path + (".json" if kind == "models" else ".png"))


def _flat(texture):
    full = {"uv": [0, 0, 16, 16], "texture": "#0"}
    return {"textures": {"0": texture}, "elements": [{"from": [0, 0, 7.5], "to": [16, 16, 8.5], "faces": {"north": dict(full), "south": dict(full)}}]}


def load_model(ref):
    """The merged model for a reference such as borderlink:block/x, block/x or just x (block, then item)."""
    cands = [ref] if "/" in ref else ["block/" + ref, "item/" + ref]
    for c in cands:
        p = _res_path(c if ":" in c else "borderlink:" + c, "models")
        if p and os.path.exists(p):
            return _merge(json.load(open(p, encoding="utf-8")), c)
    raise SystemExit(f"no model {ref!r} under {os.path.relpath(RES, ROOT)}/models")


def _merge(m, name):
    parent = m.get("parent")
    out = {"textures": {}, "display": {}}
    if parent:
        if parent.endswith("item/generated"):
            base = _flat(m.get("textures", {}).get("layer0", ""))
        elif "builtin" in parent:
            raise SystemExit(f"{name}: drawn by a renderer at runtime (builtin/entity); give it a stand-in in a recipe (see scripts/preview/recipes)")
        else:
            base = load_model(parent if ":" in parent else "borderlink:" + parent)
        out.update({k: v for k, v in base.items() if k not in ("textures", "display")})
        out["textures"].update(base.get("textures", {}))
        out["display"].update(base.get("display", {}))
    out["textures"].update(m.get("textures", {}))
    out["display"].update(m.get("display", {}))
    out.update({k: v for k, v in m.items() if k not in ("parent", "textures", "display")})
    return out


def load_bb(path, output):
    import export_assets as ex
    doc = json.load(open(path, encoding="utf-8"))
    outs = doc["borderlink"]["outputs"]
    if output not in outs:
        raise SystemExit(f"{output!r} is not an output of {os.path.basename(path)}; choose one of: {', '.join(outs)}")
    model = ex.export_model(doc, outs[output])
    model["_tex"] = Image.open(io.BytesIO(ex.texture_bytes(doc))).convert("RGBA")
    return model


_cache = {}


def texture(ref, model):
    if ref.startswith("#"):
        ref = model.get("textures", {}).get(ref[1:], "")
    if "_tex" in model and ref and ref == model["textures"].get("0"):
        return model["_tex"]   # the embedded sheet of a .bbmodel, not the committed file
    if ref in _cache:
        return _cache[ref]
    p = _res_path(ref if ":" in ref else "borderlink:" + ref, "textures") if ref else None
    img = Image.open(p).convert("RGBA") if p and os.path.exists(p) else missing_texture()
    _cache[ref] = img
    return img


def image_texture(path):
    """A picture on a face (recipe stand-in for what a renderer draws, e.g. a screen mock-up); path relative to the repository root."""
    if path not in _cache:
        _cache[path] = Image.open(path if os.path.isabs(path) else os.path.join(ROOT, path)).convert("RGBA")
    return _cache[path]


def missing_texture():
    a = np.zeros((16, 16, 4), np.uint8)
    a[:] = (0, 0, 0, 255)
    a[:8, :8] = a[8:, 8:] = (255, 0, 255, 255)
    return Image.fromarray(a)


# ------------------------------------------------------------------------------------------------ geometry

def rot_axis(p, axis, deg, origin):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, y, z = (p[0] - origin[0], p[1] - origin[1], p[2] - origin[2])
    if axis == "x":
        y, z = y * c - z * s, y * s + z * c
    elif axis == "y":
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return np.array([x + origin[0], y + origin[1], z + origin[2]], float)


def _rot_quad(o, u, v, axis, deg, origin):
    o2 = rot_axis(o, axis, deg, origin)
    return o2, rot_axis(o + u, axis, deg, origin) - o2, rot_axis(o + v, axis, deg, origin) - o2


def place(model, at=(0, 0, 0), ry=0, extra=False):
    """Every face of a model as a world-space quad: origin o and the u / v edge vectors (u right, v down as seen from outside)."""
    out = []
    translucent = model.get("render_type", "").endswith("translucent")
    for el in model.get("elements", []):
        x1, y1, z1 = el["from"]
        x2, y2, z2 = el["to"]
        dx, dy, dz = x2 - x1, y2 - y1, z2 - z1
        geo = {
            "north": ((x2, y2, z1), (-dx, 0, 0), (0, -dy, 0)), "south": ((x1, y2, z2), (dx, 0, 0), (0, -dy, 0)),
            "east": ((x2, y2, z2), (0, 0, -dz), (0, -dy, 0)), "west": ((x1, y2, z1), (0, 0, dz), (0, -dy, 0)),
            "up": ((x1, y2, z1), (dx, 0, 0), (0, 0, dz)), "down": ((x1, y1, z2), (dx, 0, 0), (0, 0, -dz)),
        }
        r = el.get("rotation")
        for fname, face in el.get("faces", {}).items():
            o, u, v = (np.array(g, float) for g in geo[fname])
            if r:
                o, u, v = _rot_quad(o, u, v, r["axis"], r["angle"], r["origin"])
            if ry:
                o, u, v = _rot_quad(o, u, v, "y", ry, (8, 0, 8))
            n = -np.cross(u, v)   # outward: u x v points into the model for the tables above
            if el.get("shade") is False:
                shade = 1.0
            else:
                ax = int(np.argmax(np.abs(n)))
                shade = SHADE[(("east" if n[0] > 0 else "west"), ("up" if n[1] > 0 else "down"), ("south" if n[2] > 0 else "north"))[ax]]
            out.append({"o": o + np.array(at, float), "u": u, "v": v, "tex": face.get("texture"), "uv": face.get("uv") or [0, 0, 16, 16],
                        "rot": face.get("rotation", 0), "color": face.get("color"), "image": face.get("image"), "shade": shade,
                        "glow": bool(extra and el.get("emissive")) or "forge_data" in face,
                        "alpha": face.get("alpha", 0.6 if translucent else None), "model": model, "ctx": bool(el.get("context"))})
    return out


# ------------------------------------------------------------------------------------------------ rendering

def camera(direction):
    t = np.array(direction, float)
    t /= np.linalg.norm(t)
    up = np.array([0, 1, 0], float) if abs(t[1]) < 0.99 else np.array([0, 0, -1.0 if t[1] > 0 else 1.0])
    right = np.cross(up, t)
    right /= np.linalg.norm(right)
    return right, np.cross(t, right), t


def gui_camera(display):
    """The inventory icon: the model turned by display.gui (X then Y then Z) and seen from +z."""
    rx, ry, rz = display.get("gui", {}).get("rotation", [30, 225, 0])

    def rm(axis, deg):
        a = math.radians(deg)
        c, s = math.cos(a), math.sin(a)
        return {"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]], "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]
    m = np.array(rm("x", rx)) @ np.array(rm("y", ry)) @ np.array(rm("z", rz))
    return m[0], m[1], m[2]   # the rotated model is seen from +z, so the camera basis is the inverse: the rows of the rotation


def render(faces, basis, size, dark, centre, radius, ss=2, bg=(34, 36, 41)):
    right, upv, toward = basis
    n = size * ss
    px = n / (2.2 * radius)
    zbuf = np.full((n, n), -1e9)
    img = np.zeros((n, n, 3))
    img[:] = bg
    for f in faces:
        if not f["alpha"]:
            _raster(f, right, upv, toward, centre, px, n, zbuf, img, dark)
    for f in faces:   # translucent faces last, blended, never written to the depth buffer
        if f["alpha"]:
            _raster(f, right, upv, toward, centre, px, n, zbuf, img, dark)
    out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    return out.resize((size, size), Image.BOX) if ss > 1 else out


def _raster(f, right, upv, toward, centre, px, n, zbuf, img, dark):
    if f["tex"] is None and f["color"] is None and not f.get("image"):
        return
    o, u, v = f["o"] - centre, f["u"], f["v"]
    if np.dot(np.cross(u, v), toward) >= 0:
        return   # facing away from the camera (or edge-on): vanilla culls it
    corners = np.array([o, o + u, o + v])
    sx = n / 2 + corners @ right * px
    sy = n / 2 - corners @ upv * px
    d = corners @ toward
    ax, ay, bx, by = sx[1] - sx[0], sy[1] - sy[0], sx[2] - sx[0], sy[2] - sy[0]
    det = ax * by - ay * bx
    if abs(det) < 1e-6:
        return
    allx = np.array([sx[0], sx[1], sx[2], sx[1] + sx[2] - sx[0]])
    ally = np.array([sy[0], sy[1], sy[2], sy[1] + sy[2] - sy[0]])
    x0, x1 = int(max(0, math.floor(allx.min()))), int(min(n, math.ceil(allx.max()) + 1))
    y0, y1 = int(max(0, math.floor(ally.min()))), int(min(n, math.ceil(ally.max()) + 1))
    if x0 >= x1 or y0 >= y1:
        return
    gx, gy = np.meshgrid(np.arange(x0, x1) + 0.5 - sx[0], np.arange(y0, y1) + 0.5 - sy[0])
    a = (gx * by - gy * bx) / det
    b = (ax * gy - ay * gx) / det
    depth = d[0] + a * (d[1] - d[0]) + b * (d[2] - d[0])
    zs = zbuf[y0:y1, x0:x1]
    mask = (a >= 0) & (a < 1) & (b >= 0) & (b < 1) & (depth > zs + 1e-4)
    if not mask.any():
        return
    if f["color"] is not None:
        rgba = np.zeros(mask.shape + (4,)) + np.array(list(f["color"]) + [255] * (4 - len(f["color"])), float)
    else:
        tex = image_texture(f["image"]) if f.get("image") else texture(f["tex"], f["model"])
        tw, th = tex.size
        u1, v1, u2, v2 = f["uv"]
        r = f["rot"] % 360
        aa, bb = {0: (a, b), 90: (b, 1 - a), 180: (1 - a, 1 - b), 270: (1 - b, a)}[r]
        tu = np.clip(((u1 + aa * (u2 - u1)) * tw / 16.0).astype(int), 0, tw - 1)
        tv = np.clip(((v1 + bb * (v2 - v1)) * th / 16.0).astype(int), 0, th - 1)
        rgba = np.asarray(tex, np.float64)[tv, tu]
    shade = 1.0 if f["glow"] else f["shade"] * (0.28 if dark else 1.0)
    col = rgba[..., :3] * shade
    alpha = rgba[..., 3] / 255.0
    paint = mask & (alpha > 0.02)
    if f["alpha"]:
        w = (alpha * float(f["alpha"]))[..., None]
    else:
        w = (alpha > 0.5)[..., None].astype(float)   # cutout
        paint &= alpha > 0.5
    sub = img[y0:y1, x0:x1]
    sub[:] = np.where(paint[..., None], sub * (1 - w) + col * w, sub)
    if not f["alpha"]:
        zs[paint] = depth[paint]


def render_persp(faces, eye, look, fov, w, h, dark, ss=2, bg=(34, 36, 41)):
    """A perspective camera (e.g. the seated operator's eyes): every face is intersected with the pixel rays, so it is exact."""
    eye = np.array(eye, float)
    fwd = np.array(look, float) - eye
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0])
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    W, H = w * ss, h * ss
    th = math.tan(math.radians(fov) / 2)   # vertical field of view
    px = (np.arange(W) + 0.5) / W * 2 - 1
    py = 1 - (np.arange(H) + 0.5) / H * 2
    gx, gy = np.meshgrid(px * th * (w / h), py * th)
    d = fwd[None, None, :] + gx[..., None] * right + gy[..., None] * up   # ray directions, one per pixel
    img = np.zeros((H, W, 3))
    img[:] = bg
    zbuf = np.full((H, W), 1e9)
    cam = (right, up, fwd, th, w / h)
    for late in (False, True):
        for f in faces:
            if bool(f["alpha"]) == late:
                _raster_persp(f, eye, d, zbuf, img, dark, cam)
    out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    return out.resize((w, h), Image.BOX) if ss > 1 else out


def _raster_persp(f, eye, d, zbuf, img, dark, cam):
    if f["tex"] is None and f["color"] is None and not f.get("image"):
        return
    o, u, v = f["o"], f["u"], f["v"]
    n = np.cross(u, v)
    if np.linalg.norm(n) < 1e-9 or np.dot(n, o - eye) <= 0:
        return   # edge-on, or seen from behind (culled); n = u x v points INTO the model, so a visible face has n . (face - eye) > 0
    H, W = zbuf.shape
    right, up, fwd, th, aspect = cam
    corners = np.array([o, o + u, o + v, o + u + v]) - eye
    z = corners @ fwd
    if (z <= 0).all():
        return
    if (z <= 0.05).any():
        x0, x1, y0, y1 = 0, W, 0, H   # crosses the camera plane: test every pixel
    else:
        sx = (corners @ right) / z / (th * aspect)
        sy = (corners @ up) / z / th
        px, py = (sx + 1) / 2 * W, (1 - sy) / 2 * H
        x0, x1 = int(max(0, math.floor(px.min()) - 1)), int(min(W, math.ceil(px.max()) + 2))
        y0, y1 = int(max(0, math.floor(py.min()) - 1)), int(min(H, math.ceil(py.max()) + 2))
        if x0 >= x1 or y0 >= y1:
            return
    dd = d[y0:y1, x0:x1]
    nd = np.einsum("...i,i->...", dd, n)
    t = np.divide(np.dot(n, o - eye), nd, out=np.zeros_like(nd), where=nd > 1e-10)
    a = (np.dot(eye - o, u) + t * np.einsum("...i,i->...", dd, u)) / np.dot(u, u)
    b = (np.dot(eye - o, v) + t * np.einsum("...i,i->...", dd, v)) / np.dot(v, v)
    mask = (t > 0) & (a >= 0) & (a < 1) & (b >= 0) & (b < 1) & (t < zbuf[y0:y1, x0:x1])
    if not mask.any():
        return
    ys, xs = np.nonzero(mask)
    a, b, t = a[ys, xs], b[ys, xs], t[ys, xs]
    ys, xs = ys + y0, xs + x0
    if f["color"] is not None:
        rgba = np.zeros((len(a), 4)) + np.array(list(f["color"]) + [255] * (4 - len(f["color"])), float)
    else:
        tex = image_texture(f["image"]) if f.get("image") else texture(f["tex"], f["model"])
        tw, th_ = tex.size
        u1, v1, u2, v2 = f["uv"]
        aa, bb = {0: (a, b), 90: (b, 1 - a), 180: (1 - a, 1 - b), 270: (1 - b, a)}[f["rot"] % 360]
        tu = np.clip(((u1 + aa * (u2 - u1)) * tw / 16.0).astype(int), 0, tw - 1)
        tv = np.clip(((v1 + bb * (v2 - v1)) * th_ / 16.0).astype(int), 0, th_ - 1)
        rgba = np.asarray(tex, np.float64)[tv, tu]
    shade = 1.0 if f["glow"] else f["shade"] * (0.28 if dark else 1.0)
    col = rgba[:, :3] * shade
    alpha = rgba[:, 3] / 255.0
    if f["alpha"]:
        w = (alpha * float(f["alpha"]))[:, None]
        keep = alpha > 0.02
    else:
        w = np.ones((len(a), 1))
        keep = alpha > 0.5
    ys, xs, t, col, w = ys[keep], xs[keep], t[keep], col[keep], w[keep]
    img[ys, xs] = img[ys, xs] * (1 - w) + col * w
    if not f["alpha"]:
        zbuf[ys, xs] = t


def ruler(im, radius, size):
    """A one-block scale bar in the corner of a view."""
    px = size / (2.2 * radius) * 16
    d = ImageDraw.Draw(im)
    x, y = 10, size - 14
    d.line([(x, y), (x + px, y)], fill=(235, 235, 240), width=2)
    for xx in (x, x + px):
        d.line([(xx, y - 4), (xx, y + 4)], fill=(235, 235, 240), width=2)
    d.text((x, y - 18), "1 block", fill=(235, 235, 240), font=ImageFont.load_default(size=11))


def frame(im, basis, centre, radius, size):
    """The 1x1x1 block outline (--frame; not occluded; faint)."""
    right, upv, _ = basis
    px = size / (2.2 * radius)
    pts = [np.array([x, y, z], float) for x in (0, 16) for y in (0, 16) for z in (0, 16)]
    d = ImageDraw.Draw(im, "RGBA")
    for i, p in enumerate(pts):
        for q in pts[i + 1:]:
            if np.count_nonzero(p != q) == 1:
                a = (size / 2 + (p - centre) @ right * px, size / 2 - (p - centre) @ upv * px)
                b = (size / 2 + (q - centre) @ right * px, size / 2 - (q - centre) @ upv * px)
                d.line([a, b], fill=(255, 255, 255, 38), width=1)


# ------------------------------------------------------------------------------------------------ recipes and CLI

def build(args):
    """(title, [(state, faces, display, dark)], default views) from a recipe, a model name or a bbmodel output."""
    if args.bb:
        m = load_bb(args.bb, args.output)
        return args.output, [("", place(m), m.get("display", {}), False)], None, {}
    if args.what.endswith(".json") and os.path.exists(args.what):
        rec = json.load(open(args.what, encoding="utf-8"))
        parts = [(load_bb(p["bb"], p["output"]) if "bb" in p else load_model(p["model"]), p.get("at", [0, 0, 0]), p.get("ry", 0)) for p in rec["parts"]]
        base = [f for m, at, ry in parts for f in place(m, at, ry)]
        rows = []
        for name, st in rec.get("states", {"": {}}).items():
            if args.state and name not in args.state.split(","):
                continue
            extra = [f for e in ([] if args.no_context else rec.get("extras", [])) + st.get("extras", []) for f in place({"elements": [e], "textures": {}}, extra=True)]
            rows.append((name, base + extra, parts[0][0].get("display", {}) if parts else {}, st.get("dark", False)))
        return rec.get("name", os.path.splitext(os.path.basename(args.what))[0]), rows, rec.get("views"), rec.get("cameras", {})
    m = load_model(args.what)
    return args.what, [("", place(m), m.get("display", {}), False)], None, {}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("what", nargs="?", default="", help="model name (e.g. security_beacon) or a recipe .json")
    ap.add_argument("--bb", help="a .bbmodel source to preview directly (needs --output)")
    ap.add_argument("--output", help="the runtime model name inside the .bbmodel")
    ap.add_argument("--views", help="comma list of: " + ", ".join(list(VIEWS) + ["gui"]))
    ap.add_argument("--state", help="recipe state(s) to draw, comma separated")
    ap.add_argument("--dark", action="store_true", help="dim the world so only emissive faces stay bright")
    ap.add_argument("--no-context", action="store_true", help="hide recipe context (ceiling, floor ...)")
    ap.add_argument("--frame", action="store_true", help="draw the 1x1x1 block outline")
    ap.add_argument("--size", type=int, default=360)
    ap.add_argument("--out")
    args = ap.parse_args()
    if not args.what and not args.bb:
        ap.error("give a model name, a recipe or --bb")
    if args.bb and not args.output:
        ap.error("--bb needs --output")
    title, rows, rec_views, cameras = build(args)
    views = args.views.split(",") if args.views else rec_views or DEFAULT_VIEWS
    size, label_h = args.size, 20
    font = ImageFont.load_default(size=13)
    cells = []   # per row: [(label, image)]
    for state, faces, display, row_dark in rows:
        dark = args.dark or row_dark
        pts = np.array([c for f in faces if not f["ctx"] for c in (f["o"], f["o"] + f["u"], f["o"] + f["v"], f["o"] + f["u"] + f["v"])])
        lo, hi = pts.min(0), pts.max(0)
        centre, radius = (lo + hi) / 2, max(np.linalg.norm(hi - lo) / 2 * 1.02, 4.0)
        row = []
        for vname in views:
            if vname == "gui":
                basis = gui_camera(display)
                im = render([f for f in faces if not f["ctx"]], basis, size, dark, np.array([8.0, 8.0, 8.0]), 10.5 / max(display.get("gui", {}).get("scale", [1])[0], 0.01))
            elif vname in cameras:   # a named perspective camera from the recipe (e.g. the seated operator's eyes)
                c = cameras[vname]
                aspect = c.get("aspect", 16 / 9)
                im = render_persp(faces, c["eye"], c["look"], c.get("fov", 70), int(size * aspect), size, dark or c.get("dark", False))
            elif vname in VIEWS:
                basis = camera(VIEWS[vname])
                im = render(faces, basis, size, dark, centre, radius)
                if args.frame:
                    frame(im, basis, centre, radius, size)
                ruler(im, radius, size)
            else:
                raise SystemExit(f"unknown view {vname!r}")
            row.append((f"{title} {state}".strip() + f"  |  {vname}" + ("  (dark)" if dark else ""), im))
        cells.append(row)
    width = max(sum(im.width for _, im in row) for row in cells)
    sheet = Image.new("RGB", (width, (size + label_h) * len(cells)), (24, 25, 29))
    for ri, row in enumerate(cells):
        x, y = 0, ri * (size + label_h)
        for label, im in row:
            sheet.paste(im, (x, y + label_h))
            ImageDraw.Draw(sheet).text((x + 8, y + 3), label, fill=(200, 204, 210), font=font)
            x += im.width
    out = args.out or os.path.join(ROOT, "build", "preview", title.replace(":", "_").replace("/", "_") + ".png")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    sheet.save(out)
    print(out)


if __name__ == "__main__":
    main()
