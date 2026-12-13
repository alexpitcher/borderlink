# Station pictograms (third-party handoff, CC0)

Original pictograms from the International Railway Expansion workstream's "railway symbol pack v1.0" (see `PACK_README.md`, `LICENSE.txt`,
`manifest.json`). Dedicated CC0-1.0 by their author; no third-party artwork. Committed unmodified (SVG sources only; the PNG renders are
regenerated).

BorderLink uses them, tinted by the renderer, for the reader and overhead screens (`scripts/author/icons.py` renders 16 of them into
`textures/screen/icons.png`) and the accessible-bay floor decal (`scripts/author/floor.py`). Rendering needs `cairosvg`
(authoring-time only, like Pillow; never a runtime dependency). Used: passport_scan, arrow_up, arrow_down, arrow_left, check, cross,
warning, wait, id_card, gate, no_entry, exit, passport, unavailable, accessible.
