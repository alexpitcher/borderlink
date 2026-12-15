# Eurostar e320 (Class 374) source drawing

- `374.svg`: "Class 374 (Eurostar e320), indicative only", drawn at 10 px per metre by GB Trains, https://gbtrains.uk/stock/374/ (fetched 2026-12-15). Licence: CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/). Credit: **Drawing: GB Trains, gbtrains.uk, CC BY 4.0**. Unmodified. SHA-256 `5562957e2d3d358fe66a3ab32d187d0f401a2859a727a5e6fcb4c2b7182451db`.
- `374_side_x8.png`: the same drawing rasterised at 80 px per metre with headless Chrome (system Python cannot load cairo on macOS). This is an adaptation under CC BY 4.0: only the scale changed. SHA-256 `d3b4f47fd5bc810b4a3539647b542f844834275c13f8f9448c372d4670913641`.

`scripts/fleet/e320.py` measures the car lengths, side silhouettes, door positions and bogie centres from the PNG, and maps its colours onto the model's sides. The plan taper of the nose, the roof, windscreen, bogies, pantograph, door leaves and the branding decal are modelled in the script. The drawing is GB Trains' estimate, not a manufacturer's drawing.

The livery and the "eurostar" wordmark and star are Eurostar's trademarks, used at the owner's direction to depict the real train. The wordmark is redrawn in Playfair Display (`assets-src/fonts/README.md`), not copied from Eurostar artwork.
