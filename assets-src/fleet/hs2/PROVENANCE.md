# HS2 Class 895 nose texture

`hs2_nose.png` is the nose end of the HS2 cab car's body texture. Its pixels are sampled from Hitachi Rail's official render of the Hitachi-Alstom HS2 train ("HS2 train.jpg", Wikimedia Commons, used on the Wikipedia article "British Rail Class 895"), licensed CC BY 3.0 (https://creativecommons.org/licenses/by/3.0/). The render itself is not in the repository.

Credit: **Render: Hitachi Rail, CC BY 3.0**. The texture is an adaptation: the render was projected onto the model through a fitted camera (`bake_nose.py`) and resampled into the texture's UV layout.

- `fit_silhouette.py` fits the nose profile and the camera so the model's silhouette matches an outline traced from the render; `fit.json` is its result (IoU about 0.955).
- `bake_nose.py` projects the render's colours onto the nose surface and writes `hs2_nose.png`. It needs the render saved as `/tmp/next/hs2a.jpg` (1920x1440).
- Everything else (body, windows, doors, bogies, pantograph, "HS2" wordmark in Barlow) is modelled and drawn by `scripts/fleet/hs2.py`. The 7-car formation and the car lengths are estimates.

HS2 and Hitachi/Alstom names and the livery are their owners' marks, used at the owner's direction to depict the train.
