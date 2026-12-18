# HS2 Class 895 nose livery

`trace_nose.py` holds the nose's colour regions (canopy, blue swoosh, white shell, navy belly, chin, headlight) as polygons traced by hand over Hitachi Rail's official render of the Hitachi-Alstom HS2 train ("HS2 train.jpg" on Wikimedia Commons, CC BY 3.0, https://creativecommons.org/licenses/by/3.0/). Only the traced outlines and flat colours are kept; no pixels of the render are in the repository.

- `fit_silhouette.py` fits the nose profile and the camera so the model's silhouette matches an outline traced from the render (`fit.json`, overlap about 0.955).
- `bake_nose.py` projects the traced regions through that camera onto the nose surface and writes `hs2_nose.png`, which `scripts/fleet/hs2.py` pastes over the front of the cab car's texture.
- Credit: **Design reference: Hitachi Rail render, CC BY 3.0**. Everything else (body, glazing, doors, bogies, pantographs, "HS2" wordmark in Barlow) is modelled by `scripts/fleet/hs2.py`; the 7-car formation and car lengths are estimates.

HS2 and Hitachi/Alstom names and the livery are their owners' marks, used at the owner's direction to depict the train.
