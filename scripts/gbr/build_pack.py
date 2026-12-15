#!/usr/bin/env python3
"""Deterministic generator for BorderLink's Great British Railways (GBR) rolling stock pack (`borderlink-gbr`, #80).

Builds 18 GBR-branded vehicles across three British rolling-stock tiers using MTR 4.0.5's MIT-licensed Blockbench geometry
(`class_802.bbmodel`, `class_377.bbmodel`, `class_345.bbmodel`) and procedural 3D-projected original GBR livery textures:
  - Intercity:  GBR Class 800 Intercity Express (Cab Forwards, Cab Backwards, Standard Trailer, First Class Trailer + Mini)
  - Regional:   GBR Class 387 Electrostar Regional (Cab Forwards, Cab Backwards, Double Cab, Standard Trailer, Accessible Trailer)
  - Commuter:   GBR Class 730 Aventra Commuter (Cab Forwards, Cab Backwards, Double Cab, Trailer A, Trailer B)

Usage:
    python3 scripts/gbr/build_pack.py            # generate resourcepacks/borderlink-gbr
    python3 scripts/gbr/build_pack.py --check    # verify committed pack is byte-identical
    python3 scripts/gbr/build_pack.py --preview  # also render 3D design-preview sheets to build/preview/gbr/
"""
from __future__ import annotations

import argparse
import copy
import io
import json
import math
import os
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "resourcepacks" / "borderlink-gbr"
FONT_BOLD = ROOT / "assets-src" / "fonts" / "Barlow-SemiBold.ttf"
FONT_SANS = ROOT / "assets-src" / "fonts" / "PTSans-Bold.ttf"
PREVIEW_DIR = ROOT / "build" / "preview" / "gbr"

sys.path.insert(0, str(ROOT / "scripts" / "preview"))
import mtr_vehicle  # noqa: E402
import preview  # noqa: E402

# Palette: Great British Railways (GBR) cohesive national identity
NAVY = np.array([18.0, 38.0, 78.0])         # #12264E Royal Rail Navy
NAVY_DEEP = np.array([13.0, 27.0, 56.0])    # #0D1B38 Deep cantrail/skirt navy
WHITE = np.array([238.0, 242.0, 247.0])     # #EEF2F7 Satin Pearl White
CRIMSON = np.array([200.0, 18.0, 46.0])     # #C8122E Union-Flag Signal Crimson
YELLOW = np.array([242.0, 184.0, 12.0])     # #F2B80C RSSB Warning / First-Class Yellow
RIBBON = np.array([26.0, 32.0, 42.0])       # #1A202A Anthracite glazing band
ROOF = np.array([62.0, 68.0, 78.0])         # #3E444E Satin gunmetal roof
SKIRT = np.array([42.0, 47.0, 56.0])        # #2A2F38 Underframe equipment grey
ACCESS_BLUE = np.array([18.0, 108.0, 196.0])


def _png_bytes(img: Image.Image) -> bytes:
    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=False, compress_level=9)
    return buf.getvalue()


def _make_wordmark_strip(text: str, unit_no: str = "", first_class: bool = False, accessible: bool = False, single_line: bool = False) -> np.ndarray:
    """Render a crisp high-res RGBA strip with geometric double-chevron rail mark + GREAT BRITISH RAILWAYS wordmark."""
    W, H = 1280, 180
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    f_main = ImageFont.truetype(str(FONT_BOLD), 68 if single_line else 58)
    f_sub = ImageFont.truetype(str(FONT_SANS), 34)

    # Original geometric rail double-track chevron mark (two parallel track bars + opposing directional chevrons)
    cx, cy = 44, 90
    bar_col = (200, 18, 46, 255)
    d.rectangle([cx, cy - 26, cx + 132, cy - 16], fill=bar_col)
    d.rectangle([cx, cy + 16, cx + 132, cy + 26], fill=bar_col)
    d.polygon([(cx + 42, cy - 42), (cx + 58, cy - 42), (cx + 88, cy - 21), (cx + 58, cy), (cx + 42, cy), (cx + 72, cy - 21)], fill=bar_col)
    d.polygon([(cx + 90, cy), (cx + 74, cy), (cx + 44, cy + 21), (cx + 74, cy + 42), (cx + 90, cy + 42), (cx + 60, cy + 21)], fill=bar_col)

    d.text((200, 50 if single_line else 38), text, font=f_main, fill=(18, 38, 78, 255))
    if unit_no and not single_line:
        d.text((202, 112), unit_no, font=f_sub, fill=(58, 74, 106, 255))
    if first_class:
        d.rounded_rectangle([1120, 40, 1214, 140], radius=14, fill=(242, 184, 12, 255), outline=(18, 38, 78, 255), width=4)
        d.text((1152, 52), "1", font=f_main, fill=(18, 38, 78, 255))
    elif accessible:
        d.rounded_rectangle([1110, 40, 1222, 140], radius=14, fill=(18, 108, 196, 255), outline=(238, 242, 247, 255), width=4)
        d.text((1130, 68), "PRM", font=f_sub, fill=(255, 255, 255, 255))
    return np.asarray(im, dtype=np.float64)


def _make_symmetric_emblem() -> np.ndarray:
    """Horizontally symmetric GBR Union-chevron rail crest for shared mirrored UV bays (`window_end_exterior` on Class 800 cab)."""
    W, H = 720, 180
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    cx, cy = W // 2, H // 2
    navy = (18, 38, 78, 255)
    crimson = (200, 18, 46, 255)
    # Flanking navy speedlines
    d.rectangle([60, cy - 22, cx - 96, cy - 12], fill=navy)
    d.rectangle([60, cy + 12, cx - 96, cy + 22], fill=navy)
    d.rectangle([cx + 96, cy - 22, W - 60, cy - 12], fill=navy)
    d.rectangle([cx + 96, cy + 12, W - 60, cy + 22], fill=navy)
    # Central symmetric diamond-chevron emblem
    d.polygon([(cx, cy - 52), (cx + 74, cy), (cx, cy + 52), (cx - 74, cy)], fill=navy)
    d.polygon([(cx, cy - 38), (cx + 54, cy), (cx, cy + 38), (cx - 54, cy)], fill=(238, 242, 247, 255))
    d.polygon([(cx, cy - 26), (cx + 36, cy), (cx, cy + 26), (cx - 36, cy)], fill=crimson)
    d.rectangle([cx - 64, cy - 5, cx + 64, cy + 5], fill=navy)
    return np.asarray(im, dtype=np.float64)


def _project_and_paint(
    zf,
    bb_ref: str,
    base_tex_ref: str,
    alt_tex_ref: str | None,
    assemblies: list[tuple[str, str]],
    painter,
    recolour_seats: bool = True,
) -> Image.Image:
    """Project every exterior UV texel into 3D coach coordinates and apply `painter(wx, wy, wz, nx, ny, nz, role, base_rgb)`."""
    bb = json.loads(zf.read(f"assets/mtr/{bb_ref.partition(':')[2]}").decode("utf-8"))
    rw = float(bb["resolution"]["width"])
    rh = float(bb["resolution"]["height"])
    base_im = Image.open(io.BytesIO(zf.read(f"assets/mtr/{base_tex_ref.partition(':')[2]}"))).convert("RGBA")
    arr = np.array(base_im, dtype=np.float64)
    th, tw = arr.shape[:2]
    alt_arr = None
    if alt_tex_ref:
        alt_arr = np.array(Image.open(io.BytesIO(zf.read(f"assets/mtr/{alt_tex_ref.partition(':')[2]}"))).convert("RGBA"), dtype=np.float64)

    groups = mtr_vehicle._group_elements(bb)
    painted = np.zeros((th, tw), dtype=bool)

    # 1. Re-upholster interior seats to deep GBR Royal Navy with subtle top headrest trim
    if recolour_seats:
        seat_navy = np.array([22.0, 42.0, 82.0])
        head_trim = np.array([138.0, 28.0, 52.0])
        for gname, els in groups.items():
            if "seat" not in gname or "floor" in gname:
                continue
            for el in els:
                tall_back = (float(el["to"][1]) - float(el["from"][1])) > 10.0
                for fname, fdata in el.get("faces", {}).items():
                    uv = fdata.get("uv")
                    if not uv:
                        continue
                    x0 = max(0, int(math.floor(min(uv[0], uv[2]) * tw / rw)))
                    x1 = min(tw, int(math.ceil(max(uv[0], uv[2]) * tw / rw)))
                    y0 = max(0, int(math.floor(min(uv[1], uv[3]) * th / rh)))
                    y1 = min(th, int(math.ceil(max(uv[1], uv[3]) * th / rh)))
                    if x0 >= x1 or y0 >= y1:
                        continue
                    patch = arr[y0:y1, x0:x1]
                    mask = patch[:, :, 3] > 200
                    lum = (0.299 * patch[:, :, 0] + 0.587 * patch[:, :, 1] + 0.114 * patch[:, :, 2]) / 255.0
                    factor = np.clip(0.62 + 0.52 * lum, 0.50, 1.12)[..., None]
                    rows_idx = np.arange(y1 - y0)[:, None]
                    is_top_band = tall_back and (fname != "up") and (rows_idx < max(1, int(0.18 * (y1 - y0))))
                    base_col = np.where(is_top_band[..., None] if isinstance(is_top_band, np.ndarray) else False, head_trim, seat_navy)
                    patch[:, :, :3] = np.where(mask[..., None], np.clip(base_col * factor, 0, 255), patch[:, :, :3])

    # 1b. Unify exterior roof modules in clean satin gunmetal
    for gname, els in groups.items():
        if "roof_exterior" not in gname:
            continue
        for el in els:
            for fdata in el.get("faces", {}).values():
                uv = fdata.get("uv")
                if not uv:
                    continue
                x0 = max(0, int(math.floor(min(uv[0], uv[2]) * tw / rw)))
                x1 = min(tw, int(math.ceil(max(uv[0], uv[2]) * tw / rw)))
                y0 = max(0, int(math.floor(min(uv[1], uv[3]) * th / rh)))
                y1 = min(th, int(math.ceil(max(uv[1], uv[3]) * th / rh)))
                if x0 >= x1 or y0 >= y1:
                    continue
                patch = arr[y0:y1, x0:x1]
                mask = (patch[:, :, 3] > 200) & (patch[:, :, :3].max(axis=2) > 40)
                lum = (0.299 * patch[:, :, 0] + 0.587 * patch[:, :, 1] + 0.114 * patch[:, :, 2]) / 255.0
                shade = np.clip(0.88 + 0.22 * lum, 0.84, 1.08)[..., None]
                patch[:, :, :3] = np.where(mask[..., None], np.clip(ROOF * shade, 0, 255), patch[:, :, :3])
                painted[y0:y1, x0:x1] |= mask

    # 2. Project exterior surfaces in exact 3D assembled coach coordinates
    for props_ref, defs_ref in assemblies:
        props = json.loads(zf.read(f"assets/mtr/{props_ref.partition(':')[2]}").decode("utf-8"))
        defs_doc = json.loads(zf.read(f"assets/mtr/{defs_ref.partition(':')[2]}").decode("utf-8"))
        pos_defs = {d["name"]: d for d in defs_doc.get("positionDefinitions", [])}

        for part in props.get("parts", []):
            stage = part.get("renderStage") or part.get("type") or ""
            if stage != "EXTERIOR":
                continue
            placements: list[tuple[bool, float, float, float]] = []
            for pd_name in part.get("positionDefinitions", []):
                pd = pos_defs.get(pd_name, {})
                for p in pd.get("positions") or []:
                    placements.append((False, float(p.get("x", 0.0)), float(p.get("y", 0.0)), float(p.get("z", 0.0))))
                for p in pd.get("positionsFlipped") or []:
                    placements.append((True, float(p.get("x", 0.0)), float(p.get("y", 0.0)), float(p.get("z", 0.0))))
            if not placements:
                continue

            for gname in part.get("names", []):
                if "floor" in gname or "doorway" in gname:
                    continue
                role = (
                    "door" if "door" in gname
                    else "head" if "head" in gname
                    else "roof" if "roof" in gname
                    else "bottom" if "bottom" in gname
                    else "end" if gname == "end_exterior"
                    else "cab_body" if "window_end_exterior" in gname
                    else "body"
                )
                for el in groups.get(gname, []):
                    x1, y1, z1 = el["from"]
                    x2, y2, z2 = el["to"]
                    dx, dy, dz = x2 - x1, y2 - y1, z2 - z1
                    geo = {
                        "north": ((x2, y2, z1), (-dx, 0.0, 0.0), (0.0, -dy, 0.0)),
                        "south": ((x1, y2, z2), (dx, 0.0, 0.0), (0.0, -dy, 0.0)),
                        "east": ((x2, y2, z2), (0.0, 0.0, -dz), (0.0, -dy, 0.0)),
                        "west": ((x1, y2, z1), (0.0, 0.0, dz), (0.0, -dy, 0.0)),
                        "up": ((x1, y2, z1), (dx, 0.0, 0.0), (0.0, 0.0, dz)),
                        "down": ((x1, y1, z2), (dx, 0.0, 0.0), (0.0, 0.0, -dz)),
                    }
                    rot = el.get("rotation") or [0.0, 0.0, 0.0]
                    orig = np.array(el.get("origin", [0.0, 0.0, 0.0]), float)

                    # Use the first placement (preferring non-flipped +X side when present) for canonical 3D UV mapping
                    non_flip = [pl for pl in placements if not pl[0]]
                    flipped, px, py, pz = non_flip[0] if non_flip else placements[0]

                    for fname, fdata in el.get("faces", {}).items():
                        if fdata.get("texture") is None:
                            continue
                        uv = fdata.get("uv")
                        if not uv:
                            continue
                        u1, v1, u2, v2 = [float(c) for c in uv]
                        if abs(u2 - u1) < 1e-6 or abs(v2 - v1) < 1e-6:
                            continue
                        o0, u0, v0 = (np.array(g, float) for g in geo[fname])
                        if np.linalg.norm(np.cross(u0, v0)) < 1e-6:
                            continue
                        pts = np.stack([o0, o0 + u0, o0 + v0], axis=0)
                        for ax_i, ax in enumerate("xyz"):
                            if abs(rot[ax_i]) > 1e-6:
                                pts = mtr_vehicle._rot1(pts, ax, float(rot[ax_i]), orig)
                        if flipped:
                            pts[:, 0] = -pts[:, 0]
                            pts[:, 2] = -pts[:, 2]
                        pts[:, 0] += px
                        pts[:, 1] += py
                        pts[:, 2] += pz

                        fo = pts[0]
                        fu = pts[1] - pts[0]
                        fv = pts[2] - pts[0]
                        n = -np.cross(fu, fv)
                        nn = np.linalg.norm(n)
                        if nn < 1e-6:
                            continue
                        n /= nn
                        # Skip inward-facing shells of zero-thickness walls when outward face exists
                        if role in ("body", "cab_body", "door") and abs(n[0]) > 0.6 and (n[0] * fo[0] < -2.0):
                            continue

                        umin, umax = min(u1, u2), max(u1, u2)
                        vmin, vmax = min(v1, v2), max(v1, v2)
                        tx0 = max(0, int(math.floor(umin * tw / rw)))
                        tx1 = min(tw, int(math.ceil(umax * tw / rw)))
                        ty0 = max(0, int(math.floor(vmin * th / rh)))
                        ty1 = min(th, int(math.ceil(vmax * th / rh)))
                        if tx0 >= tx1 or ty0 >= ty1:
                            continue

                        sub_done = painted[ty0:ty1, tx0:tx1]
                        if sub_done.all():
                            continue

                        xs = (np.arange(tx0, tx1) + 0.5) * rw / tw
                        ys = (np.arange(ty0, ty1) + 0.5) * rh / th
                        gu, gv = np.meshgrid((xs - u1) / (u2 - u1), (ys - v1) / (v2 - v1))
                        in_uv = (gu >= -0.01) & (gu <= 1.01) & (gv >= -0.01) & (gv <= 1.01) & (~sub_done)
                        if not in_uv.any():
                            continue

                        frot = int(fdata.get("rotation", 0)) % 360
                        if frot == 0:
                            a, b = gu, gv
                        elif frot == 90:
                            a, b = 1.0 - gv, gu
                        elif frot == 180:
                            a, b = 1.0 - gu, 1.0 - gv
                        else:
                            a, b = gv, 1.0 - gu

                        wx = fo[0] + a * fu[0] + b * fv[0]
                        wy = fo[1] + a * fu[1] + b * fv[1]
                        wz = fo[2] + a * fu[2] + b * fv[2]

                        base_patch = arr[ty0:ty1, tx0:tx1]
                        alt_patch = alt_arr[ty0:ty1, tx0:tx1] if alt_arr is not None else None
                        new_rgb, write_mask = painter(wx, wy, wz, n, role, base_patch, alt_patch)
                        apply_mask = in_uv & write_mask & (base_patch[:, :, 3] > 200)
                        if apply_mask.any():
                            base_patch[:, :, :3] = np.where(apply_mask[..., None], np.clip(new_rgb, 0, 255), base_patch[:, :, :3])
                            painted[ty0:ty1, tx0:tx1] |= apply_mask

    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))


def _union_facet_colour(dist_from_end: np.ndarray, wy: np.ndarray, default_rgb: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """52-degree Great British Railways Union-Flag angular end/shoulder facets: Navy wedge + White/Crimson/White/Navy slashes."""
    s = dist_from_end - 0.62 * np.clip(wy, 0.0, 38.0)
    col = default_rgb.copy()
    in_facet = s < 35.0
    col = np.where((s < 14.0)[..., None], NAVY, col)
    col = np.where(((s >= 14.0) & (s < 17.5))[..., None], WHITE, col)
    col = np.where(((s >= 17.5) & (s < 26.5))[..., None], CRIMSON, col)
    col = np.where(((s >= 26.5) & (s < 30.0))[..., None], WHITE, col)
    col = np.where(((s >= 30.0) & (s < 35.0))[..., None], NAVY, col)
    return col, in_facet


def _overlay_wordmark(
    rgb: np.ndarray,
    wx: np.ndarray,
    wy: np.ndarray,
    wz: np.ndarray,
    nx: float,
    strip: np.ndarray,
    z_centre: float,
    z_span: float,
    y_low: float,
    y_high: float,
) -> np.ndarray:
    """Project left-to-right readable bodyside branding onto side walls (`|nx| > 0.75`)."""
    if abs(nx) < 0.75:
        return rgb
    # Outside viewer on +X looks toward -X: left-to-right is +Z -> -Z. On -X: left-to-right is -Z -> +Z.
    u = ((z_centre - wz) if nx > 0 else (wz - z_centre)) / z_span + 0.5
    v = (y_high - wy) / (y_high - y_low)
    inside = (u >= 0.0) & (u < 1.0) & (v >= 0.0) & (v < 1.0)
    if not inside.any():
        return rgb
    sh, sw = strip.shape[:2]
    px = np.clip((u * sw).astype(int), 0, sw - 1)
    py = np.clip((v * sh).astype(int), 0, sh - 1)
    sample = strip[py, px]
    alpha = (sample[:, :, 3] / 255.0) * inside
    out = rgb.copy()
    out = out * (1.0 - alpha[..., None]) + sample[:, :, :3] * alpha[..., None]
    return out


def make_800_painter(wordmark: np.ndarray, cab_emblem: np.ndarray, first_class: bool = False):
    def paint(wx, wy, wz, n, role, base_patch, alt_patch):
        rgb_base = base_patch[:, :, :3]
        maxc = rgb_base.max(axis=2)
        diff_mask = np.abs(rgb_base - alt_patch[:, :, :3]).max(axis=2) > 6.0 if alt_patch is not None else (maxc > 35.0)
        is_yellow_nose = (rgb_base[:, :, 0] > 180) & (rgb_base[:, :, 1] > 150) & (rgb_base[:, :, 2] < 60)
        paint_mask = diff_mask | is_yellow_nose
        if role == "bottom":
            return np.broadcast_to(SKIRT, rgb_base.shape).copy(), maxc > 45.0
        if role == "roof":
            return np.broadcast_to(ROOF, rgb_base.shape).copy(), paint_mask

        tumble = np.clip(0.93 + 0.07 * np.clip(wy / 34.0, 0.0, 1.0), 0.90, 1.02)[..., None]

        if role == "door":
            col = np.broadcast_to(CRIMSON, rgb_base.shape) * tumble
            col = np.where((wy > 32.8)[..., None], NAVY, col)
            col = np.where(((wy >= 31.6) & (wy <= 32.8))[..., None], YELLOW if first_class else CRIMSON, col)
            return col, paint_mask & (maxc > 18.0)

        if role == "end":
            col = np.broadcast_to(NAVY_DEEP, rgb_base.shape) * tumble
            return col, paint_mask

        col = np.broadcast_to(WHITE, rgb_base.shape).copy()
        col = np.where((wy < 6.8)[..., None], NAVY, col)
        col = np.where(((wy >= 6.8) & (wy < 8.3))[..., None], CRIMSON, col)
        col = np.where(((wy >= 8.3) & (wy < 9.5))[..., None], WHITE, col)
        col = np.where(((wy >= 18.2) & (wy < 30.8))[..., None], RIBBON, col)
        col = np.where(((wy >= 31.8) & (wy < 33.0))[..., None], CRIMSON, col)
        col = np.where((wy >= 33.0)[..., None], YELLOW if first_class else NAVY, col)
        col = np.where((wy >= 36.8)[..., None], ROOF, col)

        end_dist = np.minimum(np.abs(wz - (-165.0)), np.abs(wz - 165.0))
        col, _ = _union_facet_colour(end_dist, wy, col)

        if role == "head":
            nose_dist = np.abs(wz - (-195.0))
            cheek, _ = _union_facet_colour(np.maximum(0.0, nose_dist - 42.0), wy + 4.0, col)
            col = np.where((wz < -92.0)[..., None], cheek, col)
            front_mask = (wz < -146.0) & (wy >= 18.5) & (np.abs(wx) < 17.5)
            col = np.where(front_mask[..., None], RIBBON, col)
            yellow_hatch = (wz < -176.0) & (wy >= -2.5) & (wy < 19.2) & (np.abs(wx) < 9.2)
            col = np.where(yellow_hatch[..., None], YELLOW, col)
            col = np.where((wy < -2.5)[..., None], SKIRT, col)
        elif role == "cab_body":
            # Class 800 cab flank uses a shared mirrored UV island across +X/-X: use the horizontally symmetric GBR rail crest
            col = _overlay_wordmark(col, wx, wy, wz, float(n[0]), cab_emblem, z_centre=30.0, z_span=88.0, y_low=9.5, y_high=16.8)
        else:
            col = _overlay_wordmark(col, wx, wy, wz, float(n[0]), wordmark, z_centre=0.0, z_span=146.0, y_low=9.5, y_high=16.8)

        return col * tumble, paint_mask & ((maxc > 16.0) | (rgb_base[:, :, 1] > 12.0) | is_yellow_nose)

    return paint


def make_387_painter(wordmark: np.ndarray, accessible: bool = False):
    def paint(wx, wy, wz, n, role, base_patch, _alt):
        rgb_base = base_patch[:, :, :3]
        maxc = rgb_base.max(axis=2)
        minc = rgb_base.min(axis=2)
        sat = maxc - minc
        is_painted = (sat > 10.0) | (maxc > 192.0)
        if role == "roof":
            # Unify all Class 387 roof modules (including above doors) in clean satin gunmetal
            return np.broadcast_to(ROOF, rgb_base.shape).copy(), maxc > 42.0
        tumble = np.clip(0.93 + 0.07 * np.clip(wy / 33.0, 0.0, 1.0), 0.90, 1.02)[..., None]

        if role == "door":
            col = np.broadcast_to(CRIMSON, rgb_base.shape) * tumble
            col = np.where((wy > 31.2)[..., None], NAVY, col)
            edge = (np.abs(np.abs(wz) - 64.0) > 10.2) & (wy < 31.2)
            col = np.where(edge[..., None], WHITE, col)
            return col, is_painted

        if role == "end":
            return np.broadcast_to(NAVY_DEEP, rgb_base.shape) * tumble, is_painted

        col = np.broadcast_to(WHITE, rgb_base.shape).copy()
        col = np.where((wy < 6.8)[..., None], NAVY, col)
        col = np.where(((wy >= 6.8) & (wy < 8.1))[..., None], CRIMSON, col)
        col = np.where(((wy >= 15.2) & (wy < 29.2))[..., None], RIBBON, col)
        col = np.where(((wy >= 30.2) & (wy < 31.4))[..., None], CRIMSON, col)
        col = np.where((wy >= 31.4)[..., None], ACCESS_BLUE if accessible else NAVY, col)

        end_dist = np.minimum(np.abs(wz - (-136.0)), np.abs(wz - 136.0))
        col, in_facet = _union_facet_colour(end_dist, wy, col)
        in_window_band = (~in_facet) & (wy >= 15.2) & (wy < 29.2) & (np.abs(n[0]) > 0.7)

        if role == "head":
            # Forward-facing gangway cab front (n[2] < -0.82) gets RSSB Warning Yellow; side cheeks (|n[0]| > 0.5) stay Royal Navy
            is_front_plane = (n[2] < -0.82) & (wz < -130.0)
            gangway = (np.abs(wx) < 6.8) & (wy < 31.5)
            front_yellow = is_front_plane & (~gangway) & (wy >= 1.0) & (wy < 30.5) & (np.abs(wx) < 19.8)
            col = np.where((~is_front_plane)[..., None], NAVY, col)
            col = np.where(front_yellow[..., None], YELLOW, col)
            col = np.where((is_front_plane & (gangway | (wy >= 30.5) | (wy < 1.0)))[..., None], NAVY_DEEP, col)
            return col * tumble, is_painted | (front_yellow & (maxc > 24.0))
        else:
            col = _overlay_wordmark(col, wx, wy, wz, float(n[0]), wordmark, z_centre=0.0, z_span=94.0, y_low=8.3, y_high=14.9)

        return col * tumble, is_painted | (in_window_band & (maxc > 60.0))

    return paint


def make_730_painter(wordmark: np.ndarray):
    def paint(wx, wy, wz, n, role, base_patch, _alt):
        rgb_base = base_patch[:, :, :3]
        maxc = rgb_base.max(axis=2)
        minc = rgb_base.min(axis=2)
        sat = maxc - minc
        is_painted = (sat > 12.0) | (maxc > 188.0)
        if role == "roof":
            return np.broadcast_to(ROOF, rgb_base.shape).copy(), is_painted
        tumble = np.clip(0.93 + 0.07 * np.clip(wy / 34.0, 0.0, 1.0), 0.90, 1.02)[..., None]

        if role == "door":
            col = np.broadcast_to(CRIMSON, rgb_base.shape) * tumble
            col = np.where((wy > 30.5)[..., None], NAVY, col)
            return col, is_painted

        col = np.broadcast_to(WHITE, rgb_base.shape).copy()
        col = np.where((wy < 6.5)[..., None], NAVY, col)
        col = np.where(((wy >= 6.5) & (wy < 8.0))[..., None], CRIMSON, col)
        col = np.where(((wy >= 16.5) & (wy < 29.8))[..., None], RIBBON, col)
        col = np.where(((wy >= 30.8) & (wy < 32.0))[..., None], CRIMSON, col)
        col = np.where((wy >= 32.0)[..., None], NAVY, col)

        end_dist = np.minimum(np.abs(wz - (-152.0)), np.abs(wz - 152.0))
        col, _ = _union_facet_colour(end_dist, wy, col)

        if role == "head":
            nose_dist = np.abs(wz - (-182.0))
            cheek, _ = _union_facet_colour(np.maximum(0.0, nose_dist - 22.0), wy + 2.0, col)
            col = np.where((wz < -118.0)[..., None], cheek, col)
            is_front = (n[2] < -0.55) & (wz < -158.0)
            front_skirt = (wz < -158.0) & (wy < 1.5)
            col = np.where(front_skirt[..., None], SKIRT, col)
            if np.any(is_front):
                yellow_beam = is_front & (wy >= 1.5) & (wy < 10.5) & (np.abs(wx) < 15.5)
                dark_mask = is_front & (wy >= 10.5) & (wy < 33.5) & (np.abs(wx) < 17.0)
                col = np.where(dark_mask[..., None], RIBBON, col)
                col = np.where(yellow_beam[..., None], YELLOW, col)
                return col * tumble, is_painted | front_skirt | yellow_beam
            return col * tumble, is_painted | front_skirt
        else:
            for bay_z in (-56.0, 56.0):
                col = _overlay_wordmark(col, wx, wy, wz, float(n[0]), wordmark, z_centre=bay_z, z_span=78.0, y_low=8.1, y_high=16.4)

        return col * tumble, is_painted

    return paint


def _swap_tex(models: list[dict], tex_ref: str) -> list[dict]:
    out = copy.deepcopy(models)
    for m in out:
        m["textureResource"] = tex_ref
    return out


def build_files() -> dict[str, bytes]:
    zf = mtr_vehicle.mtr_jar_zip()
    mtr_res = json.loads(zf.read("assets/mtr/mtr_custom_resources.json").decode("utf-8"))
    by_id = {v["id"]: v for v in mtr_res["vehicles"]}

    wm_800 = _make_wordmark_strip("GREAT BRITISH RAILWAYS", "INTERCITY EXPRESS  ·  800 101")
    wm_800_1st = _make_wordmark_strip("GREAT BRITISH RAILWAYS", "FIRST CLASS  ·  800 101", first_class=True)
    cab_emblem = _make_symmetric_emblem()
    wm_387 = _make_wordmark_strip("GREAT BRITISH RAILWAYS", "REGIONAL EXPRESS  ·  387 401")
    wm_387_prm = _make_wordmark_strip("GREAT BRITISH RAILWAYS", "ACCESSIBLE COACH  ·  387 401", accessible=True)
    wm_730 = _make_wordmark_strip("GREAT BRITISH RAILWAYS", single_line=True)

    assemblies_800 = [
        ("mtr:properties/vehicle/class_802_head_1.json", "mtr:properties/definition/class_802.json"),
        ("mtr:properties/vehicle/class_802_window_1a.json", "mtr:properties/definition/class_802.json"),
        ("mtr:properties/vehicle/class_802_window_1b.json", "mtr:properties/definition/class_802.json"),
        ("mtr:properties/vehicle/class_802_window_default.json", "mtr:properties/definition/class_802.json"),
        ("mtr:properties/vehicle/class_802_end_1.json", "mtr:properties/definition/class_802.json"),
        ("mtr:properties/vehicle/class_802_end_2.json", "mtr:properties/definition/class_802.json"),
        ("mtr:properties/vehicle/class_802_common.json", "mtr:properties/definition/class_802.json"),
    ]
    tex_800_std = _project_and_paint(
        zf, "mtr:models/vehicle/class_802.bbmodel",
        "mtr:textures/vehicle/class_802_gwr.png", "mtr:textures/vehicle/class_802_tpe.png",
        assemblies_800, make_800_painter(wm_800, cab_emblem, first_class=False),
    )
    tex_800_1st = _project_and_paint(
        zf, "mtr:models/vehicle/class_802.bbmodel",
        "mtr:textures/vehicle/class_802_gwr.png", "mtr:textures/vehicle/class_802_tpe.png",
        assemblies_800, make_800_painter(wm_800_1st, cab_emblem, first_class=True),
    )

    assemblies_387 = [
        ("mtr:properties/vehicle/class_377_head_1.json", "mtr:properties/definition/class_377.json"),
        ("mtr:properties/vehicle/class_377_end_1.json", "mtr:properties/definition/class_377.json"),
        ("mtr:properties/vehicle/class_377_end_2.json", "mtr:properties/definition/class_377.json"),
        ("mtr:properties/vehicle/class_377_common.json", "mtr:properties/definition/class_377.json"),
    ]
    tex_387_std = _project_and_paint(
        zf, "mtr:models/vehicle/class_377.bbmodel",
        "mtr:textures/vehicle/class_377_southern.png", None,
        assemblies_387, make_387_painter(wm_387, accessible=False),
    )
    tex_387_prm = _project_and_paint(
        zf, "mtr:models/vehicle/class_377.bbmodel",
        "mtr:textures/vehicle/class_377_southern.png", None,
        assemblies_387, make_387_painter(wm_387_prm, accessible=True),
    )

    assemblies_730 = [
        ("mtr:properties/vehicle/class_345_cab_1.json", "mtr:properties/definition/class_345_cab_1.json"),
        ("mtr:properties/vehicle/class_345_1_trailer.json", "mtr:properties/definition/class_345_1_trailer.json"),
        ("mtr:properties/vehicle/class_345_2_trailer.json", "mtr:properties/definition/class_345_2_trailer.json"),
    ]
    tex_730 = _project_and_paint(
        zf, "mtr:models/vehicle/class_345.bbmodel",
        "mtr:textures/vehicle/class_345.png", None,
        assemblies_730, make_730_painter(wm_730),
    )

    t800 = "mtr:borderlink_gbr/class_800_gbr_intercity.png"
    t800f = "mtr:borderlink_gbr/class_800_gbr_first.png"
    t387 = "mtr:borderlink_gbr/class_387_gbr_regional.png"
    t387a = "mtr:borderlink_gbr/class_387_gbr_accessible.png"
    t730 = "mtr:borderlink_gbr/class_730_gbr_commuter.png"

    def clone_vehicle(base_id: str, new_id: str, name: str, color: str, tex: str, desc: str, tags: list[str]) -> dict:
        v = copy.deepcopy(by_id[base_id])
        v["id"] = new_id
        v["name"] = name
        v["color"] = color
        v["description"] = desc
        v["tags"] = tags
        v["models"] = _swap_tex(v["models"], tex)
        return v

    desc_800 = (
        "United Kingdom — Great British Railways (GBR) Class 800/802 AT300 bi-mode intercity express unit. "
        "Concept GBR national livery (Royal Navy, Satin White, Union-Flag end facets and PRM Crimson doors) on MTR's MIT Class 802 base."
    )
    desc_387 = (
        "United Kingdom — Great British Railways (GBR) Class 387 Electrostar dual-voltage regional and outer-suburban EMU. "
        "GBR national livery with RSSB yellow corridor gangway front and PRM Crimson doors on MTR's MIT Class 377/387 base."
    )
    desc_730 = (
        "United Kingdom — Great British Railways (GBR) Class 730/345 Aventra high-capacity commuter and suburban EMU. "
        "Concept GBR national livery with three wide PRM Crimson doorways per side on MTR's MIT Aventra base."
    )

    vehicles = [
        # Class 800 Intercity (Normal + Mini)
        clone_vehicle("class_802_gwr_cab_1", "borderlink_gbr_800_cab_1",
                      "United Kingdom — GBR Class 800 Intercity (Cab 1)", "12264E", t800, desc_800,
                      ["family:gbr_class_800", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:cab_1"]),
        clone_vehicle("class_802_gwr_cab_2", "borderlink_gbr_800_cab_2",
                      "United Kingdom — GBR Class 800 Intercity (Cab 2)", "12264E", t800f, desc_800,
                      ["family:gbr_class_800", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:cab_2"]),
        clone_vehicle("class_802_gwr_trailer", "borderlink_gbr_800_trailer",
                      "United Kingdom — GBR Class 800 Intercity (Trailer)", "12264E", t800, desc_800,
                      ["family:gbr_class_800", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:trailer"]),
        clone_vehicle("class_802_gwr_trailer", "borderlink_gbr_800_first_trailer",
                      "United Kingdom — GBR Class 800 Intercity (1st Class)", "C8122E", t800f, desc_800,
                      ["family:gbr_class_800", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:trailer"]),
        clone_vehicle("class_802_gwr_mini_cab_1", "borderlink_gbr_800_mini_cab_1",
                      "United Kingdom — GBR Class 800 Mini (Cab 1)", "12264E", t800, desc_800,
                      ["family:gbr_class_800_mini", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:cab_1"]),
        clone_vehicle("class_802_gwr_mini_cab_2", "borderlink_gbr_800_mini_cab_2",
                      "United Kingdom — GBR Class 800 Mini (Cab 2)", "12264E", t800f, desc_800,
                      ["family:gbr_class_800_mini", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:cab_2"]),
        clone_vehicle("class_802_gwr_mini_trailer", "borderlink_gbr_800_mini_trailer",
                      "United Kingdom — GBR Class 800 Mini (Trailer)", "12264E", t800, desc_800,
                      ["family:gbr_class_800_mini", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:trailer"]),
        clone_vehicle("class_802_gwr_mini_trailer", "borderlink_gbr_800_mini_first_trailer",
                      "United Kingdom — GBR Class 800 Mini (1st Class)", "C8122E", t800f, desc_800,
                      ["family:gbr_class_800_mini", "iso_3166:GB", "operator:GBR", "service:intercity", "doors:2", "type:trailer"]),

        # Class 387 Regional Electrostar
        clone_vehicle("class_377_southern_cab_1", "borderlink_gbr_387_cab_1",
                      "United Kingdom — GBR Class 387 Regional (Cab 1)", "12264E", t387, desc_387,
                      ["family:gbr_class_387", "iso_3166:GB", "operator:GBR", "service:regional", "doors:2", "type:cab_1"]),
        clone_vehicle("class_377_southern_cab_2", "borderlink_gbr_387_cab_2",
                      "United Kingdom — GBR Class 387 Regional (Cab 2)", "12264E", t387, desc_387,
                      ["family:gbr_class_387", "iso_3166:GB", "operator:GBR", "service:regional", "doors:2", "type:cab_2"]),
        clone_vehicle("class_377_southern_cab_3", "borderlink_gbr_387_cab_3",
                      "United Kingdom — GBR Class 387 Regional (Double Cab)", "12264E", t387, desc_387,
                      ["family:gbr_class_387", "iso_3166:GB", "operator:GBR", "service:regional", "doors:2", "type:cab_3"]),
        clone_vehicle("class_377_southern_trailer", "borderlink_gbr_387_trailer",
                      "United Kingdom — GBR Class 387 Regional (Trailer)", "12264E", t387, desc_387,
                      ["family:gbr_class_387", "iso_3166:GB", "operator:GBR", "service:regional", "doors:2", "type:trailer"]),
        clone_vehicle("class_377_southern_trailer", "borderlink_gbr_387_accessible_trailer",
                      "United Kingdom — GBR Class 387 Regional (Accessible)", "126CC4", t387a, desc_387,
                      ["family:gbr_class_387", "iso_3166:GB", "operator:GBR", "service:regional", "doors:2", "type:trailer"]),

        # Class 730 Aventra Commuter
        clone_vehicle("class_345_cab_1", "borderlink_gbr_730_cab_1",
                      "United Kingdom — GBR Class 730 Commuter (Cab 1)", "C8122E", t730, desc_730,
                      ["family:gbr_class_730", "iso_3166:GB", "operator:GBR", "service:commuter", "doors:3", "type:cab_1"]),
        clone_vehicle("class_345_cab_2", "borderlink_gbr_730_cab_2",
                      "United Kingdom — GBR Class 730 Commuter (Cab 2)", "C8122E", t730, desc_730,
                      ["family:gbr_class_730", "iso_3166:GB", "operator:GBR", "service:commuter", "doors:3", "type:cab_2"]),
        clone_vehicle("class_345_cab_3", "borderlink_gbr_730_cab_3",
                      "United Kingdom — GBR Class 730 Commuter (Double Cab)", "C8122E", t730, desc_730,
                      ["family:gbr_class_730", "iso_3166:GB", "operator:GBR", "service:commuter", "doors:3", "type:cab_3"]),
        clone_vehicle("class_345_1_trailer", "borderlink_gbr_730_trailer_1",
                      "United Kingdom — GBR Class 730 Commuter (Trailer A)", "C8122E", t730, desc_730,
                      ["family:gbr_class_730", "iso_3166:GB", "operator:GBR", "service:commuter", "doors:3", "type:trailer"]),
        clone_vehicle("class_345_2_trailer", "borderlink_gbr_730_trailer_2",
                      "United Kingdom — GBR Class 730 Commuter (Trailer B)", "C8122E", t730, desc_730,
                      ["family:gbr_class_730", "iso_3166:GB", "operator:GBR", "service:commuter", "doors:3", "type:trailer"]),
    ]

    mcmeta = {
        "pack": {
            "pack_format": 15,
            "description": "BorderLink Great British Railways (GBR) Intercity, Regional & Commuter Fleet",
        }
    }
    custom_res = {"vehicles": vehicles, "signs": [], "rails": [], "objects": []}

    return {
        "pack.mcmeta": (json.dumps(mcmeta, indent=2) + "\n").encode("utf-8"),
        "assets/mtr/mtr_custom_resources.json": (json.dumps(custom_res, indent=2) + "\n").encode("utf-8"),
        "assets/mtr/borderlink_gbr/class_800_gbr_intercity.png": _png_bytes(tex_800_std),
        "assets/mtr/borderlink_gbr/class_800_gbr_first.png": _png_bytes(tex_800_1st),
        "assets/mtr/borderlink_gbr/class_387_gbr_regional.png": _png_bytes(tex_387_std),
        "assets/mtr/borderlink_gbr/class_387_gbr_accessible.png": _png_bytes(tex_387_prm),
        "assets/mtr/borderlink_gbr/class_730_gbr_commuter.png": _png_bytes(tex_730),
    }


def write_pack(files: dict[str, bytes]):
    for rel, content in files.items():
        out = PACK / rel
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_bytes(content)


def check_pack(files: dict[str, bytes]):
    errors = []
    actual = sorted(p.relative_to(PACK).as_posix() for p in PACK.rglob("*") if p.is_file() and p.name != "README.md")
    expected = sorted(files.keys())
    if actual != expected:
        errors.append(f"file list mismatch: expected {expected}, found {actual}")
    for rel, data in files.items():
        p = PACK / rel
        if p.is_file() and p.read_bytes() != data:
            errors.append(f"{rel} differs from generator output")
    if errors:
        raise SystemExit("borderlink-gbr check failed:\n  " + "\n  ".join(errors))
    print(f"borderlink-gbr check ok ({len(files)} generated files match)")


def render_previews():
    PREVIEW_DIR.mkdir(parents=True, exist_ok=True)
    zf = mtr_vehicle.mtr_jar_zip()
    res = json.loads((PACK / "assets" / "mtr" / "mtr_custom_resources.json").read_text(encoding="utf-8"))
    by_id = {v["id"]: v for v in res["vehicles"]}
    f_title = ImageFont.truetype(str(FONT_BOLD), 26)
    f_sub = ImageFont.truetype(str(FONT_SANS), 17)

    # 1. Hero 2-car coupled Class 800 Intercity (Cab Forwards + First Class Trailer)
    cab800 = by_id["borderlink_gbr_800_cab_1"]
    trl800 = by_id["borderlink_gbr_800_first_trailer"]
    car_pitch_800 = (float(cab800["length"]) + float(cab800.get("couplingPadding2", 0)) + float(trl800.get("couplingPadding1", 0))) * 16.0
    faces_800 = (
        mtr_vehicle.assemble_vehicle_faces(zf, [PACK], cab800, (0.0, 0.0, 0.0))
        + mtr_vehicle.assemble_vehicle_faces(zf, [PACK], trl800, (0.0, 0.0, car_pitch_800))
        + mtr_vehicle.track_and_platform_faces(-250, car_pitch_800 + 240)
    )
    hero_800 = preview.render_persp(faces_800, eye=(-182, 48, -365), look=(10, 17, 75), fov=30, w=1440, h=760, dark=False, ss=2, bg=(22, 27, 36))
    d = ImageDraw.Draw(hero_800)
    d.text((28, 20), "GBR Class 800 Intercity Express  ·  Cab + First Class Coupled Set", font=f_title, fill=(240, 244, 250))
    d.text((28, 52), "United Kingdom — Great British Railways  |  Royal Navy #12264E · Satin White #EEF2F7 · Signal Crimson #C8122E · RSSB Yellow #F2B80C", font=f_sub, fill=(172, 186, 210))
    hero_800.save(PREVIEW_DIR / "gbr_01_class800_intercity.png")

    # 2. Hero 2-car coupled Class 387 Regional Electrostar (Cab Forwards + Accessible Trailer)
    cab387 = by_id["borderlink_gbr_387_cab_1"]
    trl387 = by_id["borderlink_gbr_387_accessible_trailer"]
    pitch_387 = (float(cab387["length"]) + float(cab387.get("couplingPadding2", 0)) + 1.0) * 16.0
    faces_387 = (
        mtr_vehicle.assemble_vehicle_faces(zf, [PACK], cab387, (0.0, 0.0, 0.0))
        + mtr_vehicle.assemble_vehicle_faces(zf, [PACK], trl387, (0.0, 0.0, pitch_387))
        + mtr_vehicle.track_and_platform_faces(-210, pitch_387 + 180)
    )
    hero_387 = preview.render_persp(faces_387, eye=(-162, 46, -295), look=(8, 16, 48), fov=31, w=1440, h=760, dark=False, ss=2, bg=(22, 27, 36))
    d = ImageDraw.Draw(hero_387)
    d.text((28, 20), "GBR Class 387 Electrostar Regional  ·  Gangwayed Cab + Accessible Trailer", font=f_title, fill=(240, 244, 250))
    d.text((28, 52), "RSSB regulation yellow gangway surround, high-contrast PRM Crimson doors, and inter-car Union-Flag chevron facets", font=f_sub, fill=(172, 186, 210))
    hero_387.save(PREVIEW_DIR / "gbr_02_class387_regional.png")

    # 3. Hero 2-car coupled Class 730 Aventra Commuter (Cab Forwards + Trailer A)
    cab730 = by_id["borderlink_gbr_730_cab_1"]
    trl730 = by_id["borderlink_gbr_730_trailer_1"]
    pitch_730 = (float(cab730["length"]) + 1.0) * 16.0
    faces_730 = (
        mtr_vehicle.assemble_vehicle_faces(zf, [PACK], cab730, (0.0, 0.0, 0.0))
        + mtr_vehicle.assemble_vehicle_faces(zf, [PACK], trl730, (0.0, 0.0, pitch_730))
        + mtr_vehicle.track_and_platform_faces(-230, pitch_730 + 210)
    )
    hero_730 = preview.render_persp(faces_730, eye=(-172, 46, -330), look=(8, 16, 62), fov=31, w=1440, h=760, dark=False, ss=2, bg=(22, 27, 36))
    d = ImageDraw.Draw(hero_730)
    d.text((28, 20), "GBR Class 730 Aventra Commuter  ·  High-Capacity 3-Door Suburban EMU", font=f_title, fill=(240, 244, 250))
    d.text((28, 52), "Three wide PRM Crimson double doorways per coach side, glazed Aventra cab mask with RSSB yellow lower beam", font=f_sub, fill=(172, 186, 210))
    hero_730.save(PREVIEW_DIR / "gbr_03_class730_commuter.png")

    # 4. Side-by-side Fleet Lineup & Broadside Elevation Sheet
    lineup = Image.new("RGB", (1500, 960), (18, 22, 30))
    dl = ImageDraw.Draw(lineup)
    dl.text((32, 20), "Great British Railways (GBR) Fleet Lineup  ·  Broadside & Nose Comparison", font=f_title, fill=(240, 244, 250))
    dl.text((32, 52), "Cohesive national livery across Intercity (Class 800), Regional (Class 387) and Commuter (Class 730) tiers", font=f_sub, fill=(168, 182, 206))

    rows = [
        ("Class 800 Intercity (25 m AT300)", faces_800, (-340, 26, 175), (0, 22, 175), (-95, 34, -295), (0, 18, -140)),
        ("Class 387 Regional (20 m Electrostar)", faces_387, (-295, 25, 120), (0, 20, 120), (-82, 32, -235), (0, 18, -110)),
        ("Class 730 Commuter (22 m Aventra)", faces_730, (-320, 25, 145), (0, 20, 145), (-90, 32, -265), (0, 18, -125)),
    ]
    for idx, (label, fc, side_eye, side_look, nose_eye, nose_look) in enumerate(rows):
        y0 = 92 + idx * 284
        side_im = preview.render_persp(fc, eye=side_eye, look=side_look, fov=28, w=980, h=256, dark=False, ss=2, bg=(26, 31, 41))
        nose_im = preview.render_persp(fc, eye=nose_eye, look=nose_look, fov=34, w=436, h=256, dark=False, ss=2, bg=(26, 31, 41))
        lineup.paste(side_im, (32, y0))
        lineup.paste(nose_im, (1030, y0))
        dl.text((44, y0 + 10), label, font=f_sub, fill=(236, 240, 246))
        dl.text((1042, y0 + 10), "Cab Front & Headlights", font=f_sub, fill=(236, 240, 246))
    lineup.save(PREVIEW_DIR / "gbr_04_fleet_lineup.png")
    print("Rendered 4 GBR design preview sheets to", PREVIEW_DIR)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--preview", action="store_true")
    args = ap.parse_args()
    files = build_files()
    if args.check:
        check_pack(files)
    else:
        write_pack(files)
        print(f"Wrote {len(files)} files to {PACK}")
    if args.preview:
        render_previews()


if __name__ == "__main__":
    main()
