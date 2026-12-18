#!/usr/bin/env python3
"""Fit the HS2 nose geometry and the camera to the silhouette of the Hitachi-Alstom render (scratch tool).

Target outline: traced by hand on the 1280x960 version of "HS2 train.jpg" (Hitachi Rail, CC BY 3.0, reference only).
Score: 1 - IoU of the model's silhouette and the traced outline, over the region left of x = 833 (the nose and the first car).
"""
import math, sys, json, time
from multiprocessing import Pool
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, "/tmp/blm6/scripts/fleet")
import hs2
import trainlib as tl

W, H = 320, 240
SCALE = W / 1280
CLIP_X = int(833 * SCALE)

# traced in display coordinates of /private/tmp/hs2a_trace.jpg (1.5x of a crop at (300,150) of the 1280x960 image)
TRACE = [(110, 700), (125, 640), (170, 560), (230, 470), (290, 385), (350, 300), (430, 195), (520, 120), (600, 80), (700, 52), (800, 40),
         (900, 50), (960, 78), (1000, 98), (1000, 745), (950, 775), (850, 830), (750, 880), (650, 925), (550, 955), (450, 968), (350, 968),
         (260, 945), (190, 895), (145, 830), (120, 770)]
TARGET_PTS = [((300 + x / 1.5) * SCALE, (150 + y / 1.5) * SCALE) for x, y in TRACE]


def target_mask():
    im = Image.new("L", (W, H), 0)
    ImageDraw.Draw(im).polygon(TARGET_PTS, fill=1)
    m = np.asarray(im, bool)
    m[:, CLIP_X:] = False
    return m


TARGET = target_mask()

# parameter vector: heights at d = 0,1,2.5,4.5,6.5 (above the skirt), half-widths at d = 0,1.2,3,5.5 (fraction), belly lift, camera (7)
NAMES = ["h0", "h1", "h2", "h3", "h4", "w0", "w1", "w2", "w3", "lift", "ex", "ey", "ez", "tx", "ty", "tz", "fov"]
LO = np.array([0.8, 1.2, 1.7, 2.4, 3.0, 0.5, 0.7, 0.85, 0.95, 0.0, -6.0, 1.0, -16.0, -3.0, 0.5, -2.0, 30.0])
HI = np.array([3.0, 3.2, 3.6, 3.6, 3.6, 1.0, 1.0, 1.05, 1.05, 0.5, 6.0, 7.0, -4.0, 3.0, 3.5, 12.0, 80.0])
X0 = np.array([1.6, 2.0, 2.6, 3.1, 3.4, 0.7, 0.88, 0.97, 1.0, 0.1, -2.5, 3.5, -8.0, 0.5, 1.8, 3.0, 55.0])
DS_H = [0.0, 1.0, 2.5, 4.5, 6.5, 9.0]
DS_W = [0.0, 1.2, 3.0, 5.5, 9.0]
DS = np.concatenate([np.arange(0.0, 0.6, 0.06), np.arange(0.6, 2.0, 0.2), np.arange(2.0, 14.01, 0.7)])
N = len(hs2.PROFILE)


def rings(theta):
    th = dict(zip(NAMES, theta))
    fh = hs2.pchip(DS_H, [th["h0"], th["h1"], th["h2"], th["h3"], th["h4"], 3.4])
    fw = hs2.pchip(DS_W, [th["w0"], th["w1"], th["w2"], th["w3"], 1.0])
    out = []
    for d in DS:
        h = fh(d) if d < 9 else 3.4
        wd = (fw(d) if d < 9 else 1.0) * hs2.HALF_W
        if d < 0.6:
            wd *= math.sqrt(max(d, 1e-3) / 0.6)
        yb = hs2.SKIRT + th["lift"] * max(0.0, 1 - d / 4.0) ** 2
        pts = tl.section_points(wd, yb, hs2.SKIRT + h, hs2.PROFILE)
        out.append([(x, y, d) for x, y in pts])      # model z = d - L/2; we work relative to the tip: z = d
    return np.array(out)                              # (rings, 2N-1, 3)


def camera(theta):
    th = dict(zip(NAMES, theta))
    eye = np.array([th["ex"], th["ey"], th["ez"]])
    tgt = np.array([th["tx"], th["ty"], th["tz"]])
    fwd = tgt - eye
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0]); right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    f = (W / 2) / math.tan(math.radians(th["fov"]) / 2)
    return eye, fwd, right, up, f


def project(P, cam):
    eye, fwd, right, up, f = cam
    Q = P - eye
    z = Q @ fwd
    z = np.where(z < 0.3, 0.3, z)
    return np.stack([W / 2 + f * (Q @ right) / z, H / 2 - f * (Q @ up) / z], axis=-1)


def silhouette(theta):
    R = rings(theta)
    S = project(R.reshape(-1, 3), camera(theta)).reshape(R.shape[0], R.shape[1], 2)
    im = Image.new("L", (W, H), 0)
    d = ImageDraw.Draw(im)
    nr, npnt = R.shape[0], R.shape[1]
    for i in range(nr - 1):
        for j in range(npnt - 1):
            d.polygon([tuple(S[i, j]), tuple(S[i, j + 1]), tuple(S[i + 1, j + 1]), tuple(S[i + 1, j])], fill=1)
        d.polygon([tuple(S[i, 0]), tuple(S[i, npnt - 1]), tuple(S[i + 1, npnt - 1]), tuple(S[i + 1, 0])], fill=1)
    ring0 = [tuple(p) for p in S[0]]
    d.polygon(ring0, fill=1)
    m = np.asarray(im, bool)
    m[:, CLIP_X:] = False
    return m


def cost(theta):
    theta = np.clip(theta, LO, HI)
    m = silhouette(theta)
    inter = (m & TARGET).sum()
    union = (m | TARGET).sum()
    iou = inter / max(union, 1)
    pen = 0.0
    # priors: roughly fixed body proportions; keep the camera plausible and the nose monotone
    th = dict(zip(NAMES, theta))
    if not (th["h0"] <= th["h1"] + 0.05 and th["h1"] <= th["h2"] + 0.05 and th["h2"] <= th["h3"] + 0.05 and th["h3"] <= th["h4"] + 0.05):
        pen += 0.05
    return (1 - iou) + pen


def evolve(seed, gens=400, lam=40, mu=10):
    rng = np.random.default_rng(seed)
    span = HI - LO
    mean = np.clip(X0 + rng.normal(0, 0.08, len(X0)) * span, LO, HI)
    sigma = 0.12 * span
    best, best_c = mean.copy(), cost(mean)
    for g in range(gens):
        pop = np.clip(mean + rng.normal(0, 1, (lam, len(mean))) * sigma, LO, HI)
        cs = np.array([cost(p) for p in pop])
        order = np.argsort(cs)
        elite = pop[order[:mu]]
        mean = elite.mean(axis=0)
        sigma = np.maximum(0.5 * sigma + 0.5 * elite.std(axis=0) * 1.4, span * 0.002)
        if cs[order[0]] < best_c:
            best, best_c = pop[order[0]].copy(), cs[order[0]]
    return best_c, best


if __name__ == "__main__":
    t0 = time.time()
    seeds = list(range(int(sys.argv[1]) if len(sys.argv) > 1 else 12))
    with Pool(12) as pool:
        res = pool.map(evolve, seeds)
    res.sort(key=lambda r: r[0])
    for c, b in res[:5]:
        print(round(1 - c, 4))
    c, b = res[0]
    out = dict(zip(NAMES, [float(v) for v in b]))
    out["iou"] = 1 - c
    Path("/tmp/next/hs2fit.json").write_text(json.dumps(out, indent=1))
    print(json.dumps(out), round(time.time() - t0), "s")
