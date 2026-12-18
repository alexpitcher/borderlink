# Large boards: refined design, close-ups for owner approval (Stage 4c)

**Status: awaiting owner approval. Not final.**

## What is here
- `ingame/` : 12 real-client screenshots (Forge 1.20.1 client, MTR 4.0.5 + JCM 2.3.0, **software GL via Xvfb**, 1920x1080), each taken at close range from the board's own camera distance. Data on the boards is live MTR timetable data from the dev world (`bl_transit_showcase`), time frozen to noon. Not a production-GPU capture.
- `contact_sheet.jpg` : all twelve in one image.
- `preview/` : **design-preview renders** (PIL, `scripts/pids/preview_large.py`), *not in-game*. They use the real layout code with sample data to show the **Delayed + Boarding/At platform/Departing** status that the live world cannot show on demand.

## Coverage
| shot | size | theme | mode | mount |
|---|---|---|---|---|
| ds_00 | 10x4 | FRA | both | wall |
| ds_01 | 8x3 | GBR | departures | wall |
| ds_02 | 6x2 | DEU | both | wall |
| ds_03 | 2x4 | NEUTRAL | both | wall |
| ds_04 | 3x6 | RUS | departures | wall |
| ds_05 | 8x3 | GBR | both | hanging (rods + ceiling plates) |
| ds_06 | 10x4 | AUT | arrivals | hanging |
| ds_07 | 3x6 | RUS | both | post (legs + base plates) |
| ds_08 | 2x4 | FRA | departures | post |
| ds_09 | 6x2 | LUX | arrivals | post |
| ds_10 | 8x3 | IRL | departures | wall, frame off |
| ds_11 | 3x6 | BEL | arrivals | bare screen (no housing) |

ds_10 and ds_11 show the genuine empty state ("Awaiting live information" / "Pas de donnees"): MTR had no row for that platform and mode at that moment. They are kept to show the empty-state design, not as a bug.

## What changed in this pass
- Typography: larger type, a header band with the station name, separate column labels, rounded platform chips, row banding, narrow boards laid out on 2-3 lines.
- Compact two-column boards (8x3 "both") widen the time column so time and destination never touch.
- Status: delay and boarding stage are separate. A delayed train that is at the platform shows both, e.g. "Delayed +40 s" over "Boarding", in every language and on the RZD/MPS layouts.
- Housing: frame with inner bezel and light rim, casing, and three mounts: `wall` (plates), `hanging` (rods to ceiling plates), `post` (legs with base plates), plus `none`. Per-object config: `mount`, `frame`, `legs`.
- National themes unchanged (palette, fonts, language order).
