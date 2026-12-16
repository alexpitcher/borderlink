import sys, json, math
sys.path.insert(0, "/tmp/blm6/scripts/fleet"); sys.path.insert(0, "/tmp/next")
import numpy as np
from PIL import Image
import hs2, trainlib as tl
import hs2_fit as hf

th = json.load(open("/tmp/next/hs2fit.json"))
cab = hs2.Car("cab"); L = cab.length; PX = hs2.PX
tex = np.asarray(cab.texture(), float).copy()
TH, TW = tex.shape[:2]
ref = np.asarray(Image.open("/tmp/next/hs2a.jpg").convert("RGB"), float)
RH, RW = ref.shape[:2]
eye = np.array([th[k] for k in ("ex", "ey", "ez")]); tgt = np.array([th[k] for k in ("tx", "ty", "tz")])
fwd = tgt - eye; fwd /= np.linalg.norm(fwd)
right = np.cross(fwd, [0, 1, 0]); right /= np.linalg.norm(right); upv = np.cross(right, fwd)
f = (RW / 2) / math.tan(math.radians(th["fov"]) / 2)
def proj(P):
    Q = P - eye; z = Q @ fwd
    return RW / 2 + f * (Q @ right) / z, RH / 2 - f * (Q @ upv) / z
# silhouette mask at full res (model silhouette, eroded)
mask = np.asarray(Image.fromarray(hf.silhouette(np.array([th[n] for n in hf.NAMES])).astype(np.uint8) * 255).resize((RW, RH), Image.BILINEAR)) > 250
def sample(x, y):
    xi = np.clip(x, 0, RW - 1.001); yi = np.clip(y, 0, RH - 1.001)
    x0, y0 = xi.astype(int), yi.astype(int); fx, fy = (xi - x0)[:, None], (yi - y0)[:, None]
    c = ref[y0, x0] * (1 - fx) * (1 - fy) + ref[y0, x0 + 1] * fx * (1 - fy) + ref[y0 + 1, x0] * (1 - fx) * fy + ref[y0 + 1, x0 + 1] * fx * fy
    ok = (x > 2) & (x < RW - 3) & (y > 2) & (y < RH - 3) & mask[np.clip(y.astype(int), 0, RH - 1), np.clip(x.astype(int), 0, RW - 1)]
    return c, ok
NU = int((hs2.NOSE_LEN - 0.15) * PX)
for col in range(NU):
    d = (col + 0.5) / PX
    z = d - L / 2
    ring = np.array(cab.section(z))        # (x, y) with y above the rail (+Y0 applied in mesh)
    hw = hs2.HALF_W * hs2.NOSE_WIDTH(d) if d < 5.5 else hs2.HALF_W
    # side rows: leftmost x at height y
    rows = np.arange(hs2.SIDE_ROWS)
    ys = hs2.H_TOP - (rows + 0.5) / PX
    best = np.full(len(ys), np.nan)
    for i in range(len(ring) - 1):
        (xa, ya), (xb, yb) = ring[i], ring[i + 1]
        if ya == yb: continue
        lo, hi = min(ya, yb), max(ya, yb)
        m = (ys >= lo) & (ys <= hi)
        xx = xa + (ys - ya) / (yb - ya) * (xb - xa)
        best = np.where(m, np.fmin(best, xx) if True else best, best)
    ok_rows = ~np.isnan(best)
    sel = rows[ok_rows]
    P = np.stack([best[ok_rows], ys[ok_rows], np.full(ok_rows.sum(), d)], 1)
    px, py = proj(P); c, ok = sample(px, py)
    tex[sel[ok], col] = c[ok]
    # plan rows: top y at x
    pr = np.arange(hs2.PLAN_ROWS)
    xf = (pr / (hs2.PLAN_ROWS - 1)) * 2 - 1
    xs = xf * hw
    top = np.full(len(xs), np.nan)
    for i in range(len(ring) - 1):
        (xa, ya), (xb, yb) = ring[i], ring[i + 1]
        if xa == xb: continue
        m = (xs >= min(xa, xb)) & (xs <= max(xa, xb))
        yy = ya + (xs - xa) / (xb - xa) * (yb - ya)
        top = np.where(m, np.fmax(top, yy) if True else top, top)
    okp = ~np.isnan(top)
    P = np.stack([xs[okp], top[okp], np.full(okp.sum(), d)], 1)
    px, py = proj(P); c, ok = sample(px, py)
    tex[hs2.SIDE_ROWS + pr[okp][ok], col] = c[ok]
Image.fromarray(tex.astype(np.uint8)).crop((0, 0, int(hs2.NOSE_LEN * PX) + 200, TH)).save("/tmp/next/hs2_nose.png")
Image.fromarray(tex.astype(np.uint8)).save("/tmp/next/hs2_body_baked.png")
