#!/usr/bin/env python3
"""Design mock of the PROPOSED large native PIDS boards and the cancellation lifecycle (nothing here is implemented).

Draws, with the project's font and the existing board palettes, at 3x the proposed canvas pixels (1 block = 60 canvas px, as on PIDS 1A):
  * an extra-wide concourse board, 10 x 4 blocks (600 x 240 px): Departures and Arrivals side by side, 10 services each
  * a tall portrait board, 3 x 6 blocks (180 x 360 px): 18 services in one column, in FR and GB
  * the lifecycle of one service (scheduled, cancelled but still listed, reinstated) and the operator's dashboard panel
Usage: python3 scripts/pids/preview_level2.py [--out PATH]"""
import argparse, sys
from pathlib import Path
from PIL import Image, ImageDraw
sys.path.insert(0, str(Path(__file__).resolve().parent))
from preview_proposal import THEMES, STATUS, font, squeeze, ROOT

K = 3
BLOCK = 60
CANCEL = {"FR": "Supprimé", "GB": "CANCELLED", "DE": "Fällt aus"}
SVC = [  # sched, dest, plat, status word, expected, colour key
    ("14:44", "Lille Flandres", "2", "At platform", None, "ok"), ("14:46", "Bruxelles-Midi", "4", "Approaching", None, "go"),
    ("14:52", "Londres St Pancras", "1", "Delayed", "Exp 14:55", "late"), ("14:55", "Strasbourg", "3", "On time", None, "ok"),
    ("14:58", "Berlin Hbf", "5", "Awaiting live info", None, "info"), ("15:02", "Luxembourg", "2", "Scheduled", None, "info"),
    ("15:05", "Cologne", "4", "Scheduled", None, "info"), ("15:10", "Lyon Part-Dieu", "1", "Cancelled", None, "warn"),
    ("15:14", "Amsterdam", "6", "Scheduled", None, "info"), ("15:18", "Marseille St-Charles", "3", "Scheduled", None, "info"),
    ("15:22", "Bordeaux", "2", "Scheduled", None, "info"), ("15:26", "Nantes", "5", "Cancelled", None, "warn"),
    ("15:30", "Rennes", "4", "Scheduled", None, "info"), ("15:34", "Genève", "1", "Scheduled", None, "info"),
    ("15:38", "Milano Centrale", "6", "Scheduled", None, "info"), ("15:42", "Zürich HB", "3", "Scheduled", None, "info"),
    ("15:46", "Basel SBB", "2", "Scheduled", None, "info"), ("15:50", "Toulouse", "5", "Scheduled", None, "info"),
    ("15:54", "Nice Ville", "4", "Scheduled", None, "info"), ("15:58", "Dijon", "1", "Scheduled", None, "info"),
]


def lighten(c, n=14): return tuple(min(255, v + n) for v in c)


def row(img, d, T, theme, r, x, y, w, rh, phase, cancelled_strike=True):
    t, dest, pl, word, exp, ck = r
    cancelled = word == "Cancelled"
    px = rh * 0.56; ty = y + (rh - px * 1.3) / 2
    txt = CANCEL[theme] if cancelled else (exp if (exp and phase) else word)
    dim = T["muted"] if cancelled else T["text"]
    squeeze(img, d, x + w * 0.02, ty, t, px, w * 0.11, dim)
    squeeze(img, d, x + w * 0.15, ty, dest, px, w * 0.42, dim)
    if cancelled and cancelled_strike:   # the row stays; the destination is struck through so it cannot be mistaken for a live service
        sy = y + rh / 2
        d.line([x + w * 0.15, sy, x + w * 0.15 + min(w * 0.42, d.textlength(dest, font=font(px)) * 0.92), sy], fill=STATUS["warn"] if not T["mono"] else T["text"], width=max(1, int(rh / 14)))
    squeeze(img, d, x + w * 0.60, ty, txt, px * 0.95, w * 0.28, T["text"] if T["mono"] else STATUS[ck])
    d.rounded_rectangle([x + w * 0.92, y + rh * 0.15, x + w * 0.985, y + rh * 0.85], radius=3, fill=T["accent"])
    squeeze(img, d, x + w * 0.935, ty, pl, px * 0.9, w * 0.04, (0, 0, 0) if T["mono"] else T["bg"])


def panel(theme, w_px, h_px, rows, title, rows_shown, phase=0, page=None):
    T = THEMES[theme]; W, H = w_px * K, h_px * K
    img = Image.new("RGBA", (W, H), T["bg"] + (255,)); d = ImageDraw.Draw(img)
    head = H * 0.095
    squeeze(img, d, W * 0.02, head * 0.15, title, head * 0.62, W * 0.5, T["text"]); squeeze(img, d, W * 0.86, head * 0.15, "14:41", head * 0.62, W * 0.12, T["text"])
    d.rectangle([W * 0.02, head, W * 0.98, head + max(2, H * 0.006)], fill=T["accent"])
    colh = H * 0.05; yc = head + colh * 0.1
    for lab, fx, fw in (("Time", 0.02, 0.11), ("Destination", 0.15, 0.3), ("Status", 0.60, 0.2), ("Pl.", 0.925, 0.05)):
        squeeze(img, d, W * fx, yc, lab, colh * 0.62, W * fw, T["muted"])
    top = head + colh; foot = H * 0.04; rh = (H - top - foot) / rows_shown
    for i, r in enumerate(rows[:rows_shown]):
        y = top + i * rh
        if i % 2: d.rectangle([W * 0.02, y, W * 0.98, y + rh], fill=lighten(T["bg"]))
        row(img, d, T, theme, r, 0, y, W, rh, phase)
    if page: squeeze(img, d, W * 0.80, H - foot * 0.95, page, foot * 0.7, W * 0.18, T["muted"])
    return img


def framed(img, label, d, sheet, x, y):
    sheet.alpha_composite(img, (x, y)); d.text((x, y - 24), label, font=font(17), fill=(30, 36, 44))
    d.rectangle([x - 2, y - 2, x + img.width + 1, y + img.height + 1], outline=(120, 128, 140), width=2)


def lifecycle(sheet, d, x, y):
    d.text((x, y), "One service through the operator's actions (FR theme, same row in each state)", font=font(17), fill=(30, 36, 44))
    T = THEMES["FR"]; w, rh = 560, 50; y += 34
    states = [("1  Scheduled (published timetable)", ("15:10", "Lyon Part-Dieu", "1", "Scheduled", None, "info")),
              ("2  Operator cancels: row stays listed, struck through, until 15:10 + hold", ("15:10", "Lyon Part-Dieu", "1", "Cancelled", None, "warn")),
              ("3  Operator reinstates: same row, same slot, no gap", ("15:10", "Lyon Part-Dieu", "1", "Scheduled", None, "info"))]
    for lab, r in states:
        img = Image.new("RGBA", (w, rh), T["bg"] + (255,)); dd = ImageDraw.Draw(img); row(img, dd, T, "FR", r, 0, 0, w, rh, 0)
        d.text((x, y), lab, font=font(14), fill=(70, 78, 90)); sheet.alpha_composite(img, (x, y + 20)); y += rh + 36
    return y


def dashboard(sheet, d, x, y):
    w, h = 520, 330
    d.rounded_rectangle([x, y, x + w, y + h], radius=8, fill=(34, 38, 46), outline=(90, 98, 112))
    d.text((x + 14, y + 10), "Country Administration  >  Timetable  (France, Gare du Nord)", font=font(16), fill=(235, 238, 242))
    cols = (("Time", 14), ("Route / destination", 80), ("Pl.", 330), ("State", 365), ("", 450))
    for c, dx in cols: d.text((x + dx, y + 44), c, font=font(13), fill=(150, 160, 175))
    rows = [("14:52", "RER B  Londres St Pancras", "1", "Delayed +3", "Cancel"), ("14:55", "TGV  Strasbourg", "3", "On time", "Cancel"),
            ("15:02", "TER  Luxembourg", "2", "Scheduled", "Cancel"), ("15:10", "TGV  Lyon Part-Dieu", "1", "Cancelled", "Reinstate"),
            ("15:14", "TER  Amsterdam", "6", "Scheduled", "Cancel"), ("15:18", "TGV  Marseille", "3", "Scheduled", "Cancel")]
    for i, (a, b, c, s, act) in enumerate(rows):
        yy = y + 70 + i * 34
        if s == "Cancelled": d.rectangle([x + 8, yy - 4, x + w - 8, yy + 26], fill=(70, 40, 44))
        for txt, dx in ((a, 14), (b, 80), (c, 330), (s, 365)): d.text((x + dx, yy), txt, font=font(14), fill=(255, 150, 150) if s == "Cancelled" else (225, 230, 236))
        d.rounded_rectangle([x + 445, yy - 2, x + 505, yy + 24], radius=5, fill=(70, 130, 90) if act == "Reinstate" else (150, 70, 70)); d.text((x + 452, yy + 2), act, font=font(13), fill=(255, 255, 255))
    d.text((x + 14, y + h - 42), "Cancel / Reinstate need the administrator of the country that operates the platform.", font=font(12), fill=(150, 160, 175))
    d.text((x + 14, y + h - 24), "Recorded in the audit log. Services never listed by the depot cannot be cancelled here.", font=font(12), fill=(150, 160, 175))


def build():
    pad = 34; wide = panel("FR", 600, 240, SVC, "Départs", 10); wide2 = panel("FR", 600, 240, SVC[2:], "Arrivées", 10, 1)
    wide_row_w = wide.width
    tall_fr = panel("FR", 180, 360, SVC, "Départs", 16, 0, "page 1/2"); tall_gb = panel("GB", 180, 360, SVC[:], "Departures", 16, 1, "page 1/2")
    total_w = max(wide_row_w, tall_fr.width * 2 + pad + 560 + pad) + pad * 2
    H = 110 + wide.height + 50 + wide2.height + 50 + tall_fr.height + 120
    sheet = Image.new("RGBA", (total_w, H + 140), (240, 243, 246, 255)); d = ImageDraw.Draw(sheet)
    d.text((pad, 14), "PROPOSED large native PIDS boards and cancellation lifecycle: design mock, nothing implemented.", font=font(24), fill=(30, 36, 44))
    d.text((pad, 48), "Canvases drawn at 3x. One block = 60 canvas px (as on PIDS 1A, 186 x 60). Same palettes and row logic as board.js; row heights are 12 to 13 px, the size of the 5-row 1A mode.", font=font(16), fill=(70, 78, 90))
    y = 110; framed(wide, "Extra-wide concourse board, 10 x 4 blocks (600 x 240): Departures, 10 services", d, sheet, pad, y)
    sheet.alpha_composite(wide2, (pad, y + wide.height + 40)) if False else None
    framed(wide2, "Same canvas as Arrivals (phase B: Delayed shows the expected time)", d, sheet, pad + 0, y + wide.height + 50)
    y2 = y + wide.height + 50 + wide2.height + 50
    framed(tall_fr, "Tall portrait, 3 x 6 blocks (180 x 360): 16 of 20 services, paged", d, sheet, pad, y2)
    framed(tall_gb, "British amber LED: words carry the state", d, sheet, pad * 2 + tall_fr.width, y2)
    lx = pad * 3 + tall_fr.width * 2
    lifecycle(sheet, d, lx, y2 - 24)
    dashboard(sheet, d, lx, y2 + 270)
    return sheet.crop((0, 0, sheet.width, max(y2 + tall_fr.height + 40, y2 + 270 + 330 + 30)))


if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default=str(ROOT / "docs/evidence/design-proposals/level2-large-boards.png")); a = ap.parse_args()
    Path(a.out).parent.mkdir(parents=True, exist_ok=True); build().convert("RGB").save(a.out); print("wrote", a.out)
