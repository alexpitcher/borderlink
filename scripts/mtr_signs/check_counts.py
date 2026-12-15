#!/usr/bin/env python3
"""Fails if docs/guides/mtr-border-signs.md, the generated sign JSON and the texture count disagree. Usage: check_counts.py"""
import json, os, re, sys
R = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
pack = os.path.join(R, "resourcepacks", "borderlink-mtr-signs", "assets")
res = json.load(open(os.path.join(pack, "mtr", "mtr_custom_resources.json")))
n = len(res["signs"])
objs = len(res.get("objects", []))
tex = len(os.listdir(os.path.join(pack, "borderlink_signs", "textures", "sign")))
doc = open(os.path.join(R, "docs", "guides", "mtr-border-signs.md"), encoding="utf-8").read()
m = re.search(r"\*\*(\d+) sign entries\*\*", doc)
mo = re.search(r"\*\*(\d+) custom objects\*\*", doc)
ok = (
    bool(m) and int(m.group(1)) == n
    and bool(mo) and int(mo.group(1)) == objs
    and f"{tex} textures" in doc
)
print(f"signs={n} objects={objs} textures={tex} doc_signs={m.group(1) if m else None} doc_objs={mo.group(1) if mo else None}", "OK" if ok else "MISMATCH")
sys.exit(0 if ok else 1)
