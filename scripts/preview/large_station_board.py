#!/usr/bin/env python3
"""Design preview of the proposed Large Station Board block (RailwayLink creative tab), before anything is built.

For each footprint it (1) paints the real large-board layout for one theme and size with the same painter as
scripts/pids/preview_large.py, (2) builds a housing recipe (casing, frame, a screen face carrying that picture) and (3) renders
it with scripts/preview/preview.py. The screen keeps the layout's exact aspect ratio inside the footprint, so the text is never stretched;
any space left over is housing.

    python3 scripts/preview/large_station_board.py            # writes build/preview/large_board/*.png (git-ignored)

These are design previews: the housing is a box model and the picture is the layout's output, not an in-game render.
"""
import json
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "build", "preview", "large_board")
PY = sys.executable

# name, theme, size, mode, footprint (blocks wide, blocks tall), what the sheet is for
FOOTPRINTS = [
    ("fp_3x1_gbr_6x2", "gbr", "6x2", "departures", 3, 1),
    ("fp_5x2_fra_10x4", "fra", "10x4", "both", 5, 2),
    ("fp_2x4_rus_2x4", "rus", "2x4", "departures", 2, 4),
    ("fp_4x2_gbr_8x3", "gbr", "8x3", "departures", 4, 2),   # 8x3 has no clean footprint: 4x2 blocks, screen letterboxed by its aspect
]

BEZEL = 1.5          # units (1/16 block) between the outer casing and the screen, on every side
CASE_DEPTH = 3.0     # casing thickness
SCREEN_Z = -0.1      # the screen is on the front (north, -z) side, just proud of the casing
CASE_COLOUR = [42, 46, 52]
RIM_COLOUR = [106, 114, 125]


def layout_size(size):
    w, h = (int(v) for v in size.split("x"))
    return w, h


def fit_screen(W, H, aspect):
    """Largest rectangle of the given aspect (w / h) inside the footprint minus the bezel, centred."""
    avail_w, avail_h = 16 * W - 2 * BEZEL, 16 * H - 2 * BEZEL
    if avail_w / avail_h > aspect:
        h = avail_h
        w = h * aspect
    else:
        w = avail_w
        h = w / aspect
    x0 = (16 * W - w) / 2
    y0 = (16 * H - h) / 2
    return x0, y0, w, h


def paint_board(theme, size, mode, path):
    """The layout's draw calls painted to PNG by the existing large-board preview (same fonts and text rules)."""
    subprocess.run([PY, os.path.join(ROOT, "scripts", "pids", "preview_large.py"), theme, size, mode, path], check=True,
                   stdout=subprocess.DEVNULL)


def recipe_for(name, W, H, board_png, aspect):
    x0, y0, w, h = fit_screen(W, H, aspect)
    cx0, cy0, cx1, cy1 = 0, 0, 16 * W, 16 * H
    extras = [
        {"from": [cx0, cy0, 0], "to": [cx1, cy1, CASE_DEPTH], "faces": {f: {"color": CASE_COLOUR} for f in
                                                                       ("up", "down", "east", "west", "north", "south")}},
    ]
    # light rim around the screen, four bars proud of the casing
    rim = RIM_COLOUR
    t = 1.0
    bars = [
        ([x0 - t, y0 + h, -1.0], [x0 + w + t, y0 + h + t, 0.0]),   # top
        ([x0 - t, y0 - t, -1.0], [x0 + w + t, y0, 0.0]),            # bottom
        ([x0 - t, y0, -1.0], [x0, y0 + h, 0.0]),                    # left
        ([x0 + w, y0, -1.0], [x0 + w + t, y0 + h, 0.0]),            # right
    ]
    for fr, to in bars:
        extras.append({"from": fr, "to": to, "faces": {f: {"color": rim} for f in ("up", "down", "east", "west", "north", "south")}})
    # the screen itself: the board picture on the front face, emissive so it stays bright at night
    extras.append({"from": [x0, y0, SCREEN_Z], "to": [x0 + w, y0 + h, 0.0], "emissive": True,
                   "faces": {"north": {"image": board_png}}})
    return {
        "name": name,
        "parts": [],
        "extras": extras,
        "states": {"day": {}, "night": {"dark": True}},
        "views": ["front", "iso_nw", "right", "top"],
    }


def main():
    os.makedirs(OUT, exist_ok=True)
    results = []
    for name, theme, size, mode, W, H in FOOTPRINTS:
        lw, lh = layout_size(size)
        aspect = lw / lh
        board = os.path.join(OUT, f"{name}_board.png")
        paint_board(theme, size, mode, board)
        rec = recipe_for(name, W, H, board, aspect)
        rec_path = os.path.join(OUT, f"{name}.json")
        with open(rec_path, "w", encoding="utf-8") as f:
            json.dump(rec, f, indent=1)
        sheet = os.path.join(OUT, f"{name}.png")
        subprocess.run([PY, os.path.join(ROOT, "scripts", "preview", "preview.py"), rec_path, "--out", sheet, "--size", "420"],
                       check=True, stdout=subprocess.DEVNULL)
        results.append((name, board, sheet))
        print(f"{name}: footprint {W}x{H} blocks, screen aspect {aspect:.2f} -> {sheet}")
    return results


if __name__ == "__main__":
    main()
