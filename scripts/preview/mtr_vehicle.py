#!/usr/bin/env python3
"""Assemble MTR 4.0.5 Blockbench vehicle definitions into preview.py 3D faces for fast pre-build design previews."""
from __future__ import annotations

import io
import json
import math
import os
import urllib.request
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image

import preview

ROOT = Path(__file__).resolve().parents[2]
CACHE_DIR = ROOT / "build" / "mtr-lib"


def mtr_jar_zip() -> zipfile.ZipFile:
    """Open the pinned MTR 4.0.5 jar from build/mtr-lib cache (downloading from Modrinth if not yet cached)."""
    tp = json.loads((ROOT / "modpack" / "third-party.json").read_text(encoding="utf-8"))
    entry = next(x for x in tp if "MTR-forge-" in x["path"])
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    jar_path = CACHE_DIR / os.path.basename(entry["path"])
    if not jar_path.is_file():
        req = urllib.request.Request(entry["downloads"][0], headers={"User-Agent": "borderlink-gbr-preview"})
        jar_path.write_bytes(urllib.request.urlopen(req).read())
    return zipfile.ZipFile(jar_path, "r")


def _rot1(pts: np.ndarray, axis: str, deg: float, origin: np.ndarray) -> np.ndarray:
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    d = pts - origin
    x, y, z = d[..., 0].copy(), d[..., 1].copy(), d[..., 2].copy()
    if axis == "x":
        d[..., 1] = y * c - z * s
        d[..., 2] = y * s + z * c
    elif axis == "y":
        d[..., 0] = x * c + z * s
        d[..., 2] = -x * s + z * c
    else:
        d[..., 0] = x * c - y * s
        d[..., 1] = x * s + y * c
    return d + origin


def _group_elements(bb: dict) -> dict[str, list[dict]]:
    by_uuid = {e["uuid"]: e for e in bb.get("elements", [])}

    def collect(node) -> list[dict]:
        out = []
        for ch in node.get("children", []):
            if isinstance(ch, str) and ch in by_uuid:
                out.append(by_uuid[ch])
            elif isinstance(ch, dict):
                out.extend(collect(ch))
        return out

    groups = {}
    for g in bb.get("outliner", []):
        if isinstance(g, dict):
            groups[g["name"]] = collect(g)
    return groups


def resolve_resource_bytes(zf: zipfile.ZipFile, pack_dirs: list[Path], ref: str) -> bytes:
    ns, _, path = ref.partition(":")
    for pdir in reversed(pack_dirs):
        cand = pdir / "assets" / ns / path
        if cand.is_file():
            return cand.read_bytes()
    return zf.read(f"assets/{ns}/{path}")


def assemble_vehicle_faces(
    zf: zipfile.ZipFile,
    pack_dirs: list[Path],
    vehicle: dict,
    car_offset: tuple[float, float, float] = (0.0, 0.0, 0.0),
    exterior_only: bool = False,
) -> list[dict]:
    """Build world-space preview.py faces (in 1/16-block Blockbench units) for one MTR vehicle entry."""
    faces_out: list[dict] = []
    bb_cache: dict[str, tuple[dict, dict[str, list[dict]]]] = {}
    json_cache: dict[str, dict] = {}
    tex_models: dict[str, dict] = {}

    def get_bb(ref: str):
        if ref not in bb_cache:
            doc = json.loads(resolve_resource_bytes(zf, pack_dirs, ref).decode("utf-8"))
            bb_cache[ref] = (doc, _group_elements(doc))
        return bb_cache[ref]

    def get_json(ref: str):
        if ref not in json_cache:
            json_cache[ref] = json.loads(resolve_resource_bytes(zf, pack_dirs, ref).decode("utf-8"))
        return json_cache[ref]

    def get_tex_model(ref: str) -> dict:
        if ref not in tex_models:
            img = Image.open(io.BytesIO(resolve_resource_bytes(zf, pack_dirs, ref))).convert("RGBA")
            tex_models[ref] = {"textures": {"0": ref}, "_tex": img}
        return tex_models[ref]

    ox, oy, oz = car_offset

    def emit_model_spec(spec: dict, extra_shift: tuple[float, float, float] = (0.0, 0.0, 0.0)):
        bb_doc, groups = get_bb(spec["modelResource"])
        rw = float(bb_doc["resolution"]["width"])
        rh = float(bb_doc["resolution"]["height"])
        props = get_json(spec["modelPropertiesResource"])
        defs_doc = get_json(spec["positionDefinitionsResource"])
        pos_defs = {d["name"]: d for d in defs_doc.get("positionDefinitions", [])}
        tmodel = get_tex_model(spec["textureResource"])
        flip_v = bool(spec.get("flipTextureV", False))
        sx, sy, sz = extra_shift
        y_offset = float(props.get("modelYOffset", 0.0)) * 16.0

        for part in props.get("parts", []):
            stage = part.get("renderStage") or part.get("type") or "EXTERIOR"
            if stage in ("DOORWAY", "FLOOR"):
                continue
            if exterior_only and stage not in ("EXTERIOR", "LIGHT", "INTERIOR_TRANSLUCENT"):
                continue
            glow = stage == "LIGHT"
            translucent = stage == "INTERIOR_TRANSLUCENT"
            placements: list[tuple[bool, float, float, float]] = []
            for pd_name in part.get("positionDefinitions", []):
                pd = pos_defs.get(pd_name, {})
                for p in pd.get("positions") or []:
                    placements.append((False, float(p.get("x", 0.0)), float(p.get("y", 0.0)), float(p.get("z", 0.0))))
                for p in pd.get("positionsFlipped") or []:
                    placements.append((True, float(p.get("x", 0.0)), float(p.get("y", 0.0)), float(p.get("z", 0.0))))

            for gname in part.get("names", []):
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
                    for fname, fdata in el.get("faces", {}).items():
                        if fdata.get("texture") is None:
                            continue
                        uv = fdata.get("uv")
                        if not uv or (abs(uv[2] - uv[0]) < 1e-6 and abs(uv[3] - uv[1]) < 1e-6):
                            continue
                        o0, u0, v0 = (np.array(g, float) for g in geo[fname])
                        if np.linalg.norm(np.cross(u0, v0)) < 1e-6:
                            continue
                        pts = np.stack([o0, o0 + u0, o0 + v0], axis=0)
                        for ax_i, ax in enumerate("xyz"):
                            if abs(rot[ax_i]) > 1e-6:
                                pts = _rot1(pts, ax, float(rot[ax_i]), orig)
                        u1, v1, u2, v2 = [float(c) for c in uv]
                        if flip_v:
                            v1, v2 = rh - v1, rh - v2
                        norm_uv = [u1 * 16.0 / rw, v1 * 16.0 / rh, u2 * 16.0 / rw, v2 * 16.0 / rh]
                        frot = int(fdata.get("rotation", 0))

                        for flipped, px, py, pz in placements:
                            p = pts.copy()
                            if flipped:
                                p[:, 0] = -p[:, 0]
                                p[:, 2] = -p[:, 2]
                            p[:, 0] += px + sx + ox
                            p[:, 1] += py + y_offset + sy + oy
                            p[:, 2] += pz + sz + oz
                            fo = p[0]
                            fu = p[1] - p[0]
                            fv = p[2] - p[0]
                            n = -np.cross(fu, fv)
                            nn = np.linalg.norm(n)
                            if nn < 1e-6:
                                continue
                            n /= nn
                            # Smooth directional studio shading so angled train noses read cleanly
                            sun = np.array([-0.42, 0.76, -0.50])
                            sun /= np.linalg.norm(sun)
                            shade = 0.56 + 0.44 * max(0.0, float(np.dot(n, sun)))
                            faces_out.append({
                                "o": fo,
                                "u": fu,
                                "v": fv,
                                "tex": "#0",
                                "uv": norm_uv,
                                "rot": frot,
                                "color": None,
                                "image": None,
                                "shade": shade,
                                "glow": glow,
                                "alpha": 0.45 if translucent else None,
                                "model": tmodel,
                                "ctx": False,
                            })

    for m in vehicle.get("models", []):
        emit_model_spec(m, (0.0, 0.0, 0.0))
    for b1 in vehicle.get("bogie1Models", []):
        emit_model_spec(b1, (0.0, 0.0, float(vehicle.get("bogie1Position", 0.0)) * 16.0))
    for b2 in vehicle.get("bogie2Models", []):
        emit_model_spec(b2, (0.0, 0.0, float(vehicle.get("bogie2Position", 0.0)) * 16.0))
    return faces_out


def track_and_platform_faces(z_min: float, z_max: float, with_platform: bool = True) -> list[dict]:
    """Simple stone ballast, sleepers, twin steel rails and UK tactile platform edge under the train."""
    els = [
        {"from": [-38, -6, z_min], "to": [38, -3, z_max], "faces": {"up": {"color": [64, 66, 72]}, "west": {"color": [50, 52, 58]}, "east": {"color": [50, 52, 58]}, "north": {"color": [50, 52, 58]}, "south": {"color": [50, 52, 58]}}},
        {"from": [-13.5, -2, z_min], "to": [-11.5, 0, z_max], "faces": {"up": {"color": [178, 184, 194]}, "west": {"color": [112, 118, 128]}, "east": {"color": [112, 118, 128]}}},
        {"from": [11.5, -2, z_min], "to": [13.5, 0, z_max], "faces": {"up": {"color": [178, 184, 194]}, "west": {"color": [112, 118, 128]}, "east": {"color": [112, 118, 128]}}},
    ]
    for z in range(int(z_min) + 6, int(z_max) - 4, 12):
        els.append({"from": [-21, -3, z - 2], "to": [21, -2, z + 2], "faces": {"up": {"color": [88, 90, 96]}, "west": {"color": [70, 72, 78]}, "east": {"color": [70, 72, 78]}}})
    if with_platform:
        # Platform on the +X side (away from -X camera) so bogies stay visible while framing a station scene
        els.append({"from": [24, -6, z_min], "to": [86, 16, z_max], "faces": {"up": {"color": [116, 120, 128]}, "west": {"color": [76, 80, 88]}, "north": {"color": [76, 80, 88]}, "south": {"color": [76, 80, 88]}}})
        els.append({"from": [24, 16, z_min], "to": [28, 16.3, z_max], "faces": {"up": {"color": [232, 234, 238]}, "west": {"color": [210, 212, 216]}}})
        els.append({"from": [30, 16, z_min], "to": [32, 16.35, z_max], "faces": {"up": {"color": [228, 186, 44]}}})
    return preview.place({"elements": els})
