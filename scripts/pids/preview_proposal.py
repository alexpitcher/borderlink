#!/usr/bin/env python3
"""Design mock of the PROPOSED passenger-information behaviour (nothing here is implemented in board.js yet).

Drawn at 5x the real PIDS 1A canvas (186 x 60 px per block): three stacked "concourse slice" boards show nine services, the scheduled time is fixed,
the status column alternates between the word and the expected time. Left = phase A, right = phase B (4 s later). Themes use the existing palettes.
Usage: python3 scripts/pids/preview_proposal.py [--out PATH]"""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
FONT = ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"
K = 5; W, H = 186, 60
STATUS = {"ok": (0x6D, 0xD5, 0x9A), "late": (0xFF, 0xC6, 0x5B), "info": (0xB8, 0xCB, 0xDC), "warn": (0xFF, 0x7A, 0x7A), "go": (0x82, 0xBF, 0xFF)}
THEMES = {
    "FR": dict(bg=(0x14, 0x26, 0x3C), text=(255, 255, 255), accent=(0x7B, 0xCF, 0xFC), muted=(0xBB, 0xCF, 0xE5), mono=False),
    "GB": dict(bg=(0x13, 0x13, 0x13), text=(0xFF, 0xB6, 0x42), accent=(0xFF, 0xB6, 0x42), muted=(0xD7, 0xBB, 0x82), mono=True),
    "DE": dict(bg=(0x19, 0x33, 0x4F), text=(255, 255, 255), accent=(0xB3, 0x26, 0x32), muted=(0xBB, 0xCF, 0xE5), mono=False),
}
# sched, destination, platform, (word, expected-or-None, colour key)
ROWS = [
    ("14:44", "Lille Flandres", "2", ("At platform", None, "ok")),
    ("14:46", "Bruxelles-Midi", "4", ("Approaching", None, "go")),
    ("14:52", "Londres St Pancras", "1", ("Delayed", "Exp 14:55", "late")),
    ("14:55", "Strasbourg", "3", ("On time", None, "ok")),
    ("14:58", "Berlin Hbf", "5", ("Awaiting live info", None, "info")),
    ("15:02", "Luxembourg", "2", ("Scheduled", None, "info")),
    ("15:05", "Cologne", "4", ("Scheduled", None, "info")),
    ("15:10", "Lyon Part-Dieu", "1", ("Cancelled", None, "warn")),
    ("15:14", "Amsterdam", "6", ("Scheduled", None, "info")),
]


def font(px): return ImageFont.truetype(str(FONT), max(6, int(px)))


def squeeze(img, d, x, y, text, px, width, fill):
    f = font(px); w = int(f.getlength(text)) + 1; h = int(px * 1.4)
    t = Image.new("RGBA", (w, h), (0, 0, 0, 0)); ImageDraw.Draw(t).text((0, 0), text, font=f, fill=fill)
    if w > width: t = t.resize((max(1, int(width)), h), Image.LANCZOS)
    img.alpha_composite(t, (int(x), int(y)))


def slice_board(theme, rows, slice_no, slices, phase, title="Départs"):
    T = THEMES[theme]
    img = Image.new("RGBA", (W * K, H * K), T["bg"] + (255,)); d = ImageDraw.Draw(img)
    per = 3; head = 0.14 * H if slice_no == 0 else 0.0
    y0 = 6
    if slice_no == 0:
        squeeze(img, d, 2 * K, 2 * K, title, 8.5 * K, 60 * K, T["text"]); squeeze(img, d, (W - 36) * K, 2 * K, "14:41", 8.5 * K, 34 * K, T["text"])
        d.rectangle([2 * K, 10.5 * K, (W - 2) * K, 11 * K], fill=T["accent"]); y0 = 12
    rh = 16.0   # identical row height in every slice, so a stack reads as one table
    for i, (t, dest, pl, (word, exp, ck)) in enumerate(rows):
        y = (y0 + i * rh) * K
        if i % 2 == 1: d.rectangle([2 * K, y, (W - 2) * K, y + rh * K], fill=tuple(min(255, c + 14) for c in T["bg"]))
        px = rh * K * 0.55; ty = y + (rh * K - px * 1.3) / 2
        squeeze(img, d, 3 * K, ty, t, px, 20 * K, T["text"])
        squeeze(img, d, 25 * K, ty, dest, px, 66 * K, T["text"] if dest != "Terminates here" else T["muted"])
        col = T["text"] if T["mono"] else STATUS[ck]
        txt = exp if (exp and phase == "B") else word
        if word == "Cancelled" and T["mono"]: txt = "CANCELLED"
        squeeze(img, d, 96 * K, ty, txt, px * 0.95, 62 * K, col)
        d.rounded_rectangle([(W - 16) * K, y + rh * K * 0.15, (W - 4) * K, y + rh * K * 0.85], radius=3, fill=T["accent"])
        squeeze(img, d, (W - 12.5) * K, ty, pl, px * 0.9, 8 * K, (0, 0, 0) if T["mono"] else T["bg"])
    if slice_no == slices - 1:
        squeeze(img, d, (W - 50) * K, (H - 6) * K, "page 1/2", 5.5 * K, 46 * K, T["muted"])
    return img


def column(theme, phase, title):
    parts = [slice_board(theme, ROWS[i * 3:(i + 1) * 3], i, 3, phase, title) for i in range(3)]
    out = Image.new("RGBA", (W * K, 3 * H * K + 2 * 14), (200, 205, 212, 255))
    for i, p in enumerate(parts): out.alpha_composite(p, (0, i * (H * K + 14)))
    return out


def build():
    pad = 30
    a = column("FR", "A", "Départs"); b = column("FR", "B", "Départs")
    sheet_w = a.width * 2 + pad * 3
    gb = slice_board("GB", ROWS[0:3], 0, 1, "A", "Departures"); de = slice_board("DE", ROWS[0:3], 0, 1, "B", "Abfahrt")
    sheet = Image.new("RGBA", (sheet_w, 90 + a.height + 60 + gb.height + 40), (240, 243, 246, 255)); d = ImageDraw.Draw(sheet)
    d.text((pad, 14), "PROPOSED PIDS behaviour: design mock, nothing implemented. Three stacked PIDS 1A slices (186 x 60 px each) = nine services.", font=font(22), fill=(30, 36, 44))
    d.text((pad, 44), "Scheduled time is fixed per service (14:52 never moves). The status column alternates: phase A shows the word, phase B (4 s later) the expected time.", font=font(16), fill=(70, 78, 90))
    y = 90
    d.text((pad, y - 24), "Phase A", font=font(16), fill=(30, 36, 44)); d.text((pad * 2 + a.width, y - 24), "Phase B (4 s later)", font=font(16), fill=(30, 36, 44))
    sheet.alpha_composite(a, (pad, y)); sheet.alpha_composite(b, (pad * 2 + a.width, y))
    y += a.height + 20
    d.text((pad, y), "Same rows in the British amber LED (monochrome: words carry the state) and German themes, one slice each.", font=font(16), fill=(70, 78, 90))
    y += 28
    sheet.alpha_composite(gb, (pad, y)); sheet.alpha_composite(de, (pad * 2 + a.width, y))
    return sheet


if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default=str(ROOT / "build/preview/pids-proposal.png")); a = ap.parse_args()
    Path(a.out).parent.mkdir(parents=True, exist_ok=True); build().convert("RGB").save(a.out); print("wrote", a.out)
