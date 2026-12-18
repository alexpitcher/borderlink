# Class 196 and Class 197 (CAF Civity) source drawings

| File | Source | SHA-256 |
|---|---|---|
| `196.svg` | "Class 196 Civity, indicative only", GB Trains, https://gbtrains.uk/stock/196/ (fetched 2026-12-15), unmodified | `4dcbc22a923c277739649e4f6fe37f539f58753c57758203f94e5fffaef84e9f` |
| `197.svg` | "Class 197 Civity, indicative only", GB Trains, https://gbtrains.uk/stock/197/ (fetched 2026-12-15), unmodified | `e55115b1e2be63801e81ccf09b093db3d1c25c46ca351be11648daf167d2f868` |
| `196_side_x8.png` | `196.svg` rasterised at 80 px per metre with headless Chrome; only the scale changed | `ecedb70e6131e15f68a2d3c724aa3d626135f438cca9b1924283f20b5918c739` |
| `197_side_x8.png` | `197.svg` rasterised at 80 px per metre with headless Chrome; only the scale changed | `81366d17716ac18c9865a365b752489add081b9f6d666b41d703a45908e21991` |

Licence: CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/). Credit: **Drawing: GB Trains, gbtrains.uk, CC BY 4.0**. The rasters are adaptations under that licence.

`scripts/fleet/civity.py` reads car extents, doorways (each with two sliding leaves) and wheel positions from the SVG structure, and the side livery from the raster. The cab front, lower nose, coupler, roof pods, step boards and underframe boxes are modelled in the script. The front was checked against two Wikimedia Commons photographs (196005 at Coventry, 25 March 2025; Transport for Wales 197006), used only as visual reference; nothing from them is in the pack.

West Midlands Railway and Transport for Wales names and liveries are the operators' marks, used at the owner's direction to depict the real trains. The wordmarks are set in Barlow (`assets-src/fonts/README.md`), not copied from operator artwork.
