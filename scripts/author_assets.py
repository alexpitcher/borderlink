#!/usr/bin/env python3
"""AUTHORING tool: (re)creates BorderLink's Blockbench sources and the screen icon sheet from code.

Normal contributors edit ``assets-src/blockbench/*.bbmodel`` in Blockbench and run ``scripts/export_assets.py``.
This script exists so the initial models are reproducible and reviewable as code; running it OVERWRITES the .bbmodel
files and screen icons, so use it only when deliberately regenerating from code. Needs Pillow.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from author import admin_table, bms, booth_counter, booth_cubicle, booth_desk, flag, gate, floor, gate_variants, icons, kiosk, overhead, passport, queue, reader, security_beacon, security_light, security_sounder  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "assets-src", "blockbench")
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "borderlink", "textures", "screen")

os.makedirs(SRC, exist_ok=True)
os.makedirs(OUT, exist_ok=True)
for mod, tex in ((gate, "gate"), (gate_variants, "gate_variants"), (queue, "queue"), (overhead, "overhead"), (flag, "flag"), (floor, "floor"), (passport, "passport"), (reader, "reader"), (kiosk, "kiosk"), (admin_table, "admin_table"), (bms, "bms"), (booth_desk, "booth_desk"), (booth_counter, "booth_counter"), (booth_cubicle, "booth_cubicle"), (security_light, "security_ceiling_light"), (security_sounder, "security_sounder"), (security_beacon, "security_beacon")):
    mod.model().write_bbmodel(os.path.join(SRC, tex + ".bbmodel"), tex)
icons.build(os.path.join(OUT, "icons.png"), os.path.join(OUT, "pixel.png"))
print("authored", sorted(os.listdir(SRC)))
