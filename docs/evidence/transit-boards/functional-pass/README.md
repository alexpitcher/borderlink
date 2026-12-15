# Functional pass: arrivals/departures boards on live MTR data

Real client (Forge 1.20.1, MTR 4.0.5, JCM 2.3.0), software GL via xvfb, 1280x720, shaders OFF.
Harness: `./gradlew runClient -Ptransit -Pjcm -Pquick -Pfull` (existing test railway; no new world building).
Captured after the 1A wide layout was changed from 5 rows (~5 px text) to 3 rows (~9 px text) on a 186x60 board.

## Proven
- `distance-5-10-15-20m-fra-1a.png`: 1A wide layout with live arrivals. 10 m: rows, route chips and platform chips can be told apart; text is NOT readable. 15-20 m: only theme colour/chip colour is recognisable. Readable roughly at 5 m or closer at 720p. Real clients at higher resolution will do better; not measured.
- `themes-8m.png`: GBR (black/amber), DEU, AUT, BEL, IRL, LUX, neutral arrival themes all load and render live rows with distinct palettes at 8 m.
- `transit_projector_arr_deu_6m.png`: projector (136x76, platform layout) arrivals, DEU theme.
- sil_1 / sil_2 probes: both are 136x76 = platform layout (probe label in image). No stock JCM block tested uses the portrait layout, so the portrait layout stays unit-render-only.

## Not proven / caveats
- The 5 m FRA shot shows "No arrival data" for that moment (arrival window had no trains); the live-rows evidence is the 10-20 m shots and the earlier projector shots in the parent folder.
- London/Berlin terminating screenshots (8 m) are too small to read the "Terminates here" text; terminating logic is proven by the live `terminating=true` arrivals logs (docs/evidence/transit-world/) and unit renders only.
- Delayed row rendering with live data, origin column live, shader compatibility: not tested.
