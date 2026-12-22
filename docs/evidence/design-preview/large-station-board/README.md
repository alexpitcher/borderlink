# Large Station Board block: design previews (for owner approval, not built)

**Status: proposal. Nothing here is in the game. Build only after the owner accepts a design.**

What it is: a placeable block in the RailwayLink creative tab that shows the same large boards as the Decoration Objects in `borderlink-pids`
(same themes, layouts and text rules), so no JCM object menu is needed. It reads MTR's arrivals like the existing boards.

## What the images are
- Made by `scripts/preview/large_station_board.py`: the real large-board layout (`scripts/pids/preview_large.py`) painted onto a screen face in a
  housing model, rendered by `scripts/preview/preview.py`. Front, isometric, side and top views; day and night (`dark`, the screen is emissive).
- The text is the layout's output for sample data (not live), so the timetable is illustrative.
- The housing (casing, light rim, depth) is a first guess; no textures or final materials yet.

## Footprints (open question for the owner)
A block is 16 units; the screen must keep the layout's exact aspect ratio, so each size needs a footprint of the right shape:

| Layout | Aspect (w/h) | Footprint (blocks, wide x tall) | Note |
|---|---|---|---|
| 6x2 | 3.00 | 3 x 1 | fits |
| 10x4 | 2.50 | 5 x 2 | fits |
| 2x4 (portrait) | 0.50 | 2 x 4 | fits |
| 8x3 | 2.67 | 4 x 2 | owner chose 4 x 2; screen letterboxed (height is housing) |
| 3x6 (portrait) | 0.50 | 3 x 6 | fits, but six blocks tall |

## Files
- `sheet_6x2_on_3x1_blocks.png` (GBR, departures)
- `sheet_10x4_on_5x2_blocks.png` (FRA, combined)
- `sheet_2x4_on_2x4_blocks.png` (RUS, departures, Cyrillic)
- `sheet_8x3_on_4x2_blocks.png` (GBR, departures; owner-chosen footprint)

## Decisions wanted
1. Mounting: wall (as drawn), or also a post version?
2. Housing: frame and rim colour (first guesses).

Decided: 8x3 uses a 4x2 footprint (owner, 22 Dec).
