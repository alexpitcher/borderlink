"""Render the generated box OBJ and textures offline, without writing to the pack."""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

import build_pack

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "preview"))
import preview


def faces(texture):
    # This generator emits rectangular OBJ quads in bottom-left-first order, V up.
    vertices, uv = [], []
    model = {"textures": {"0": "totem"}, "_tex": texture}
    for line in build_pack.obj().splitlines():
        kind, *values = line.split()
        if kind == "v":
            vertices.append(np.array(values, dtype=float) * 16)
        elif kind == "vt":
            u, v = map(float, values)
            uv.append((16 * u, 16 * (1 - v if build_pack.FLIP_TEXTURE_V else v)))
        elif kind == "f":
            indices = [tuple(map(int, ref.split("/"))) for ref in values]
            _, br, tr, tl = [vertices[i - 1] for i, _, _ in indices]
            yield {"o": tl, "u": tr - tl, "v": br - tr, "model": model, "tex": "#0",
                   "uv": [*uv[indices[3][1] - 1], *uv[indices[1][1] - 1]],
                   "rot": 0, "alpha": None, "color": None, "glow": False,
                   "shade": 0.65 if indices[0][2] in (3, 4) else 1.0}


def main():
    out = Path(preview.ROOT) / "build/preview"
    out.mkdir(parents=True, exist_ok=True)
    for variant in ("welcome", "border"):
        sheet = Image.new("RGB", (220 * len(build_pack.C), 592), (217, 224, 231))
        for i, code in enumerate(build_pack.C):
            model = list(faces(build_pack.totem(code, variant)))
            view = preview.camera((0.38, 0.12, 1) if variant == "border" else (0, 0, 1))
            image = preview.render(model, view, 592, False, np.array([0, 24, 0]), 24,
                                   bg=sheet.getpixel((0, 0)))
            sheet.paste(image.crop((186, 0, 406, 592)), (220 * i, 0))
        sheet.save(out / f"totems-{variant}.png")


if __name__ == "__main__":
    main()
