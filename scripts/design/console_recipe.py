"""Compose the editable model with fictional screen art for visual review, not gameplay."""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
ART = Path("assets-src/console-concepts")


def studio():
    # Broad contact shadows on the preview floor only. No lighting baked into the model.
    floor = Image.new("RGB", (1024, 1024), "#7b8791")
    for blur, strength, boxes in [
        (43, 110, [(0, 0, 48, 23), (0, 16, 16, 31), (32, 16, 48, 31), (16, 21, 32, 36)]),
        (10, 155, [(1, 3, 11, 17), (37, 3, 47, 17), (4, 17, 13, 29), (35, 17, 44, 29)]),
        (4, 175, [(x-1, z-1, x+1, z+1) for x in (19.4, 28.6) for z in (24.1, 33.3)]),
    ]:
        mask = Image.new("L", floor.size)
        draw = ImageDraw.Draw(mask)
        for x, z, r, b in boxes:
            draw.rectangle(((x+40)*8, (z+48)*8, (r+40)*8, (b+48)*8), strength)
        floor.paste("#1e2730", (0, 0, *floor.size), mask.filter(ImageFilter.GaussianBlur(blur)))
    floor.save(ROOT / ART / "floor.png")
    return {"context": True, "from": [-40, -.11, -48], "to": [88, -.01, 80],
            "faces": {"up": {"image": str(ART / "floor.png")}}}


def panel(screen, image):
    x, y, z = screen["origin"]
    return {"from": [x, y+screen["v"][1], z-.01], "to": [x+math.hypot(*screen["u"]), y, z],
            "rotation": {"origin": [x, y, z], "axis": "y", "angle": screen["yaw"]},
            "emissive": True, "faces": {"south": {"image": str(ART / (image+".png"))}}}


def main():
    geo = json.loads((ROOT / ART / "console_geometry.json").read_text())
    parts = [{"bb": "assets-src/blockbench/console.bbmodel", "output": "console_"+cell, "at": pos}
             for cell, pos in geo["cells"].items()]
    views = {
        "side": {"eye": [110, 29, 26], "look": [24, 11, 17], "fov": 29, "aspect": 1.45},
        "front": {"eye": [51, 44, 86], "look": [24, 12, 17], "fov": 35, "aspect": 1.55},
        "operator": {"eye": geo["eye"], "look": [24, 17.3, 3.94], "fov": 70},
        "workstation": {"eye": [66, 45, 79], "look": [24, 11.7, 16], "fov": 35, "aspect": 1.46},
        "rear": {"eye": [-22, 35, -60], "look": [24, 12.7, 12], "fov": 31, "aspect": 1.48},
        "controls": {"eye": [24, 27, 24], "look": [24, 12.4, 12], "fov": 42},
        "chair": {"eye": [47, 23, 47], "look": [24, 11.5, 28], "fov": 46, "aspect": 1},
    }
    pictures = []
    for cell, page in (("ml", "register"), ("mc", "overview"), ("mr", "incident")):
        screen = geo["screens"][cell]
        pictures.append(panel(screen, page))
        x, y, z = [a + (u+v)/2 for a, u, v in zip(screen["origin"], screen["u"], screen["v"])]
        angle = math.radians(screen["yaw"])
        views[page] = {"eye": [x+16*math.sin(angle), y, z+16*math.cos(angle)],
                       "look": [x, y, z], "fov": 39}
    pads = []
    for name, (x, z, r, b) in geo["pads"].items():
        img = Image.new("RGB", (128, 128), "#111d25")
        d = ImageDraw.Draw(img)
        hot = name == "ack"
        color = "#ffbe61" if hot else "#76d8e2"
        d.rounded_rectangle((6, 6, 121, 121), 14, fill=color if hot else None, outline=color, width=5)
        f = ImageFont.truetype(str(ROOT / "assets-src/fonts/Barlow-SemiBold.ttf"), 42)
        d.text((64, 60), name.upper(), fill="#121c22" if hot else color, font=f, anchor="mm")
        path = ART / (name+".png")
        img.save(ROOT / path)
        pads.append({"from": [x, 12.87, z], "to": [r, 12.91, b], "emissive": True,
                     "faces": {"up": {"image": str(path)}}})
    recipe = {"name": "BorderLink", "parts": parts, "extras": [studio()], "cameras": views,
              "states": {"Gate 05": {"extras": pictures+pads}}, "views": ["front", "operator", "rear"]}
    (ROOT / "scripts/preview/recipes/console.json").write_text(json.dumps(recipe, indent=2)+"\n")


if __name__ == "__main__":
    main()
