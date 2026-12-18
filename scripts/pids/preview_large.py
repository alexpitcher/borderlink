#!/usr/bin/env python3
"""Paints the draw calls of scripts/pids/preview_large.js with PIL, using the shipped fonts and the in-game text rules (size from the height,
shrunk to fit the width, then an ellipsis; never stretched). usage: preview_large.py <theme> <size> <mode> <out.png> [scenario]"""
import json, subprocess, sys, os
from PIL import Image, ImageDraw, ImageFont
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
fonts = os.path.join(root, "resourcepacks", "borderlink-pids", "assets", "borderlink_pids", "fonts")
theme, size, mode, out = sys.argv[1:5]; scen = sys.argv[5] if len(sys.argv) > 5 else "normal"
d = json.loads(subprocess.check_output(["node", os.path.join(root, "scripts", "pids", "preview_large.js"), theme, size, mode, scen]))
PX = 100; K = PX / 60; W, H = d["w"] * PX, d["h"] * PX
img = Image.new("RGB", (W, H)); dr = ImageDraw.Draw(img)
rgb = lambda c: ((c >> 16) & 255, (c >> 8) & 255, c & 255)
cache = {}
def font(cyr, sz):
    k = (cyr, int(sz)); 
    if k not in cache: cache[k] = ImageFont.truetype(os.path.join(fonts, "ptsans-bold.ttf" if cyr else "barlow-semibold.ttf"), int(sz))
    return cache[k]
for c in d["calls"]:
    k = c[0]
    if k == "rect": _, x, y, w, h, col = c; dr.rectangle([round(x*K), round(y*K), round(x*K)+max(1, round(w*K))-1, round(y*K)+max(1, round(h*K))-1], fill=rgb(col))
    elif k == "rrect": _, x, y, w, h, r, col = c; dr.rounded_rectangle([round(x*K), round(y*K), round(x*K)+max(1, round(w*K))-1, round(y*K)+max(1, round(h*K))-1], radius=round(r*K), fill=rgb(col))
    elif k == "strike": _, a, b, c2, e, col = c; dr.line([round(a*K), round(b*K), round(c2*K), round(e*K)], fill=rgb(col), width=max(1, round(K*0.9)))
    else:
        _, s, x, y, w, h, col, al, bold = c
        if not s: continue
        cyr = any("\u0400" <= ch <= "\u04ff" for ch in s); sz = max(6, h*K*0.82); fl = sz*0.7; f = font(cyr, sz); maxw = w*K
        while f.getlength(s) > maxw and sz > fl: sz -= 1; f = font(cyr, sz)
        while f.getlength(s) > maxw and len(s) > 2: s = s[:-2].rstrip() + "\u2026"
        tw = f.getlength(s); px = x*K - (tw if al == "r" else tw/2 if al == "c" else 0)
        asc, desc = f.getmetrics(); dr.text((px, y*K + (h*K + asc - desc)/2 - asc), s, font=f, fill=rgb(col))
img.save(out); print(out, W, H)
