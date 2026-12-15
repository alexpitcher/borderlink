#!/usr/bin/env python3
"""Draws the proposed floor plan of the BorderLink test terminals (design preview for owner approval; nothing is built from this yet).
Usage: terminal_plan.py [out.png]   (needs Pillow)"""
import sys
from PIL import Image, ImageDraw, ImageFont

S = 14  # px per block
W_BLK, H_BLK = 96, 60
img = Image.new("RGB", (W_BLK * S, H_BLK * S + 70), (236, 238, 240))
d = ImageDraw.Draw(img)
try:
    F = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 13); FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 16)
except OSError:
    F = FB = ImageFont.load_default()

def box(x0, z0, x1, z1, fill, label=None, outline=(60, 60, 60), tc=(20, 20, 20)):
    d.rectangle([x0 * S, z0 * S, x1 * S, z1 * S], fill=fill, outline=outline)
    if label: d.text((x0 * S + 5, z0 * S + 4), label, fill=tc, font=F)

# platforms (east-west, track at the bottom), concourse above, forecourt/entrances on the north edge
box(0, 0, 96, 6, (206, 214, 222), "Forecourt / street (north)  - entrances N")
box(6, 6, 90, 30, (244, 240, 230), "Concourse (check-in hall)")
box(0, 30, 96, 33, (170, 176, 184), "Passport control wall (domestic side north | international side south)")
box(6, 33, 90, 44, (232, 236, 244), "Departures / international zone (after control)")
box(6, 44, 90, 52, (190, 196, 204), "Platform 1 (island, 40 blocks, PIDS + totem)")
box(0, 52, 96, 56, (96, 96, 100), "Track (shared line, trains both directions)")
# entrances
for x in (14, 44, 74):
    box(x, 0, x + 6, 3, (120, 160, 120), "Entrance", tc=(255, 255, 255))
# domestic gates
box(10, 18, 42, 21, (200, 214, 230), "MTR fare gates (domestic)")
# passport control: arrivals (inbound) and departures (outbound) lanes using BorderLink e-gates
box(48, 28, 88, 33, (255, 232, 170), "BorderLink e-gates: 3 lanes OUT | 3 lanes IN")
for i, x in enumerate(range(50, 86, 6)):
    box(x, 29, x + 3, 32, (70, 110, 170))
box(48, 22, 88, 28, (248, 224, 210), "Queue area (barrier posts, overhead lane sign)")
box(10, 8, 30, 14, (225, 240, 225), "Ticket machines")
box(56, 8, 82, 14, (225, 225, 245), "Large PIDS concourse board (arrivals | departures)")
box(34, 8, 54, 14, (245, 235, 225), "National totem + flags + chime speaker")
# flow arrows
def arrow(x0, z0, x1, z1, col):
    d.line([x0 * S, z0 * S, x1 * S, z1 * S], fill=col, width=3)
    d.polygon([(x1 * S, z1 * S), (x1 * S - 6, z1 * S - 9), (x1 * S + 6, z1 * S - 9)] if z1 > z0 else [(x1 * S, z1 * S), (x1 * S - 6, z1 * S + 9), (x1 * S + 6, z1 * S + 9)], fill=col)
arrow(17, 3, 17, 17, (200, 60, 60)); arrow(26, 21, 26, 46, (200, 60, 60))      # domestic: entrance -> fare gates -> platform
arrow(77, 3, 77, 22, (40, 90, 170)); arrow(66, 33, 66, 46, (40, 90, 170))      # international: entrance -> queue -> e-gate -> platform
d.rectangle([0, H_BLK * S, W_BLK * S, H_BLK * S + 70], fill=(255, 255, 255))
d.text((8, H_BLK * S + 6), "Red = domestic passenger flow (entrance > MTR fare gates > platform).  Blue = international flow (entrance > queue > BorderLink e-gate > platform).", fill=(0, 0, 0), font=F)
d.text((8, H_BLK * S + 28), "Same plan at all three stations; national palette, language order, flags/totem and PIDS theme change per territory (UK | France | Germany).", fill=(0, 0, 0), font=F)
d.text((8, H_BLK * S + 46), "Scale: 1 block = 14 px. DRAFT for owner approval - not built.", fill=(150, 0, 0), font=FB)
img.save(sys.argv[1] if len(sys.argv) > 1 else "terminal_plan.png")
