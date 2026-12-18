#!/usr/bin/env python3
"""Fails if docs/guides/mtr-border-signs.md, the generated sign JSON and the texture count disagree. Usage: check_counts.py"""
import json, os, re, sys
R = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
pack = os.path.join(R, "resourcepacks", "borderlink-mtr-signs", "assets")
n = len(json.load(open(os.path.join(pack, "mtr", "mtr_custom_resources.json")))["signs"])
tex = len(os.listdir(os.path.join(pack, "borderlink_signs", "textures", "sign")))
doc = open(os.path.join(R, "docs", "guides", "mtr-border-signs.md"), encoding="utf-8").read()
m = re.search(r"\*\*(\d+) sign entries\*\*", doc)
ok = bool(m) and int(m.group(1)) == n and n == tex * 10 + 112 and f"{tex} textures" in doc
print(f"json={n} textures={tex} doc={m.group(1) if m else None}", "OK" if ok else "MISMATCH")
sys.exit(0 if ok else 1)
