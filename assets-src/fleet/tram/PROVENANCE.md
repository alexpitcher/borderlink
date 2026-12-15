# Alstom Citadis 302 (Nottingham Express Transit) source drawing

| File | Source | SHA-256 |
|---|---|---|
| `net-citadis.svg` | "Alstom Citadis 302 (Nottingham Express Transit), indicative only", GB Trains, https://gbtrains.uk/stock/net-citadis/ (fetched 2026-12-15), unmodified | `9f385fa7bface42551c067a887cf63f361f43ade4d4d688903aac7869faa994a` |
| `net-citadis_side_x8.png` | the SVG rasterised at 80 px per metre with headless Chrome (geometry is measured from this) | `c31890c871b665006b7c3538d107a613c373b5463f3d449f4764b6269798a3fc` |
| `net-citadis_side_x20.png` | the SVG rasterised at 200 px per metre (the side textures come from this) | `498fa5ec006205e60cfb88b2aceee2690ee23888482c943d328c3c998aa470b6` |

Licence: CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/). Credit: **Drawing: GB Trains, gbtrains.uk, CC BY 4.0**. The rasters are adaptations under that licence; only the scale changed.

`scripts/fleet/tram.py` reads the five modules, doorways, leaf slides and glazing from the SVG. The raked nose, its head-on and side textures, the lit interiors painted into the glazing, roof equipment, pantograph, trim and decals are modelled in the script, checked against a Wikimedia Commons photograph of NET 229 ("20200810 NET 229.jpg"), used only as visual reference; nothing from it is in the repository. Nottingham Express Transit's name and livery are its marks, used at the owner's direction to depict the real tram.
