# Sign objects (optional MTR resource pack)

`resourcepacks/borderlink-sign-objects/` adds **666 static wayfinding signs** as MTR 4.0.5 **Decoration Objects** (the `mtrsteamloco:eye_candy` block) in nine national palettes: FR, GB, DE, AT, BE, IE, LU, RU and SU (the historical Soviet Union, #106). No BorderLink installation is needed and placing one does not create a crossing. The existing `borderlink-mtr-signs`, `borderlink-totems` and all other packs are unchanged apart from 112 new pictogram-only entries in `borderlink-mtr-signs` (below).

**Static means permanent wayfinding only.** Passport eligibility, gate status and passenger information are not signs: they stay live in BorderLink's readers and displays and in the JCM PIDS boards (`docs/guides/station-boards.md`).

Visual catalogue (drawn from the real textures): [1: suspended and wall](../evidence/sign-objects/catalogue-1-suspended-wall.png), [2: vertical, modular, native, finding a sign](../evidence/sign-objects/catalogue-2-vertical-modular-native.png).

## The families

| Family | Size (blocks) | Faces | Objects | Variants |
|---|---|---|---|---|
| **Gantry** (suspended) | 6, 8 or 10 wide x 1 high, 0.08 deep, two hanger rods 0.7 long | double | 324 | 4 wordings (passport control, international departures, international arrivals, exit) x ahead / left / right |
| **Wall panel** | 2x1, 4x2, 6x3, 0.06 deep | single | 54 | Welcome, Border control (the 2x1 has no icon row) |
| **Vertical blade** | 0.75 x 2.5, 0.06 deep | double | 72 | exit, platforms, tickets, info; text rotated (bottom to top) or upright (stacked capitals) |
| **Modular row** | 4 x 1, 0.04 deep | single | 144 | 4 wordings x left / right / ahead / down |
| **Modular tile** | 1 x 1, 0.04 deep | single | 72 | passports, departures, arrivals, exit, platforms, tickets, info, border control |
| **Compact / square cells** (MTR's own sign block) | 0.5 x 0.5 cell, 2 to 7 per board | single | 112 entries | `_square` full-size icon, `_compact` icon at 75 % (MTR's `small` flag) |

Down arrows exist on the modular rows and on MTR's own direction variants. Hanging signs with an `ahead` arrow read the same from both faces.

**Both faces of a double-faced sign are correct.** The back face is its own artwork on the same texture: a left arrow in front is a right arrow behind, so the arrow points the same real-world way from either side. `scripts/signs/test_objects.py` checks this for every country and wording; the in-game screenshots below confirm it.

**Modular panels connect cleanly.** Rows and tiles are full-bleed (no frame on any outer edge), so adjacent panels touch with no gap and no doubled border; each seam carries a single separator line, at the bottom of a row. `test_objects.py` checks that the left, right and top edges carry no frame.

## Languages and palettes

| Code | Panel colour | Line 1 / line 2 |
|---|---|---|
| FR | navy 14263C | French / English |
| GB | black 131313 | English / French |
| DE | blue 19334F | German / English |
| AT | slate 202A36 | Austrian German / English |
| BE | navy 192638 | Dutch / French |
| IE | green 102C29 | English only (Irish text needs a native review and is not shipped) |
| LU | blue 102A40 | French / German |
| RU | navy 14244A | Russian / English |
| SU | dark crimson 5A1519, gold E6B83A | Russian / English (historical Soviet Union, separate from RU; its flag and emblem are read from `Flag.java`) |

The Russian and Dutch wording and the Austrian "Bahnsteige" were written by the author and have **not** been checked by native speakers.

## Finding a sign in MTR's selection screen

Place MTR's **Decoration Object** and press **Select model**. The list is ordered country by country, then family (gantry, wall panel, vertical blade, modular row, modular tile). Every name reads `<COUNTRY> · <family size> · <wording> · <direction>`, e.g. `FR · Gantry 08 · Exit · right`, `DE · Wall panel 4x2 · Welcome`, `RU · Modular row 4x1 · Passport control · down`. The list has a **Search** box: type the country code (`LU`), then a family (`Gantry 10`) or a wording (`Exit`). The colour swatch beside each name is the country's panel colour. It is 99 pages of six entries, so search rather than page.

## Placing them (what was checked in a real client)

MTR's Decoration Object screen has **Translate X/Y/Z** (blocks), **Rotate X/Y/Z** (degrees) and a full-brightness tick, so any sign can be raised, lowered, shifted and turned. The block's **facing** decides which way the front looks: facing `north` puts the front toward a player standing to the south.

1. **Gantry.** Put the block under a ceiling, with its bottom at the sign's bottom edge. Rods rise 0.7 above the sign: a block at Y+2 under a ceiling at Y+4 needs **Translate Y +0.3**. Rotate Y 90 turns the sign along a corridor (checked). Because it is a model larger than a block, it is centred on the block: 6 wide covers three blocks either side.
2. **Wall panel.** Put the block against the wall facing away from it and set **Translate Z -0.47** to sit flush.
3. **Modular rows and tiles.** Same as a wall panel. A row is 4 wide, centred on its block: stack rows straight down one block apart; to butt a row against a 1x1 tile use **Translate X +0.5** (or -0.5). Use one country code throughout a directory.
4. **Vertical blade.** Place on the floor or hang it; the face on both sides is identical.
5. **Compact / square cells.** Use MTR's Brush on a Railway Sign board and pick `borderlink_<sign>_square` or `_compact` in MTR's sign screen; they take one cell each and leave the text slots to the next entry.

## Real-client verification (15 December 2026, Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Mesa llvmpipe, 1280x720)

`./gradlew runClient -Psignobjects` (dev-only `SignObjectsShowcase`) places the objects in a flat world, flies a camera to each and saves `run/screenshots/signobjects_*.png`; the log line `borderlink sign objects loaded by MTR: 592` shows every object registered. Screenshots in `docs/evidence/sign-objects/ingame/`:

| What | Image |
|---|---|
| Gantry 6, FR exit right, from the front | `gantry_fr06_front.png` |
| The same sign from behind: arrow now left | `gantry_fr06_back.png` |
| Gantry 8, GB departures left, from behind: arrow now right | `gantry_gb08_back.png` |
| Gantry 6 turned 90 degrees and raised | `gantry_rotated_ru.png` |
| Wall panels 2x1, 4x2, 6x3 flush on a wall | `wall_panels_wide.png` |
| Four modular rows stacked, butted to a tile strip | `modular_rows.png`, `modular_close.png` |
| Vertical blades, rotated and upright text, both faces | `blades.png`, `blades_back.png` |
| MTR boards with compact / square cells and a text entry | `mtr_boards_compact.png`, `mtr_boards_square.png` |
| MTR's Decoration Object screen and its object list with Search | `gui_object_screen.png`, `gui_object_list.png` |

Not checked: other times of day, shaders, other resolutions or GUI scales, a second client, a dedicated server, and the exact in-game readability at distance beyond these shots. The signs render somewhat darker than pure white under MTR's shading; the full-brightness tick keeps them readable.

## Generating and checking

```
python3 scripts/signs/build_objects.py            # writes resourcepacks/borderlink-sign-objects (needs Pillow and cairosvg)
python3 scripts/signs/build_objects.py --check    # regenerates in a temp dir and compares (tolerant of anti-aliasing differences)
python3 scripts/signs/test_objects.py             # ids, OBJ indices and UVs, texture sizes, both-faces arrows, seamless modular edges
python3 scripts/signs/build_catalogue.py          # redraws docs/evidence/sign-objects/catalogue-*.png from the real textures
python3 scripts/mtr_signs/build_pack.py resourcepacks/borderlink-mtr-signs   # the existing sign pack, now with _square / _compact entries
```

Sources: pictograms `assets-src/symbols` (CC0), type `assets-src/fonts` (Barlow SemiBold, PT Sans Bold for Cyrillic). Flags in the wall panels are drawn in code (the Union flag by the totem generator).

## Design notes and rejected alternatives

- **Static textures, not live text.** MTR objects take a fixed texture; one object per wording and country is the price. Live content belongs to the PIDS and BorderLink displays.
- **Every gantry is double-faced** instead of offering separate single-faced variants: it halves the list and costs nothing against a wall (the back is simply unseen).
- **Wall-panel, row and tile sizes** follow MTR's own 0.5-block cell and 4-block canopy modules so they line up with MTR geometry.
- **Rejected:** a separate pack per country (more files in the modpack, a longer search across packs); stretching one texture across every width (blurry type); live text via a script (no MTR object API for it).
