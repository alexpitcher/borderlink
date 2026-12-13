# Distant MTR coverage — evidence

Design: [ADR 0006](../../adr/0006-mtr-map-integration.md) ("Beyond-vicinity viewing").

## How to reproduce (local runtime, real client, integrated server)
```
LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 \
  xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew --offline runClient -Pdistant
```
The dev harness (`src/gametest/.../dev/DistantShowcase.java`) builds a small railway beside the player and a second railway
about 6200 blocks away, both through MTR's own `update_data` operation. The far one is created **without** pushing it to the
client, so the client's MTR data holds only the nearby stations. The harness then opens the dashboard and checks the result.
It logs `[Distant] PASS/FAIL` lines.

## Result of the final run
`[Distant] finished: 5 passed, 0 failed`

1. The client's own MTR data holds only the 3 near stations (no far station).
2. With tiles switched off the map holds no far station.
3. With tiles on, a tile arrives; the merged picture holds 3 far stations, 1 far route ("Far Line") and 7 rails.
4. The client's MTR data is untouched afterwards (still 3 stations).
5. A view too wide for 6 cells reports `tooWide` (the Stations layer note then says "zoom in for distant railways").

## Screenshots
| File | Shows |
|---|---|
| `01_before_far_railway_is_not_on_the_map.png` | far view, tiles off: empty |
| `02_after_far_railway_drawn_from_server_tiles.png` | same view with tiles: Paris Nord and Berlin Hbf stations and the line |
| `03_too_wide_asks_to_zoom_in.png` | very wide view: only the near railway is drawn |
| `04_near_railway_still_from_mtr_directly.png` | near view: drawn from MTR's own data |

(The "Add a country to begin." hint in the middle is the dashboard's normal empty-state tooltip, since the harness defines
no countries here.)

## Automated tests
`DistantTilesCoreTest` (grid, radius, covering order, limiter, merge de-duplication, empty-rail safety) and `TileCodecTest`
(round trip, caps, truncation, hostile counts/enums, message round trips; a route segment of 401 and 5000 points, an over-long rail, and a worst-case tile of 400 widest-name stations, 300 routes with 200 stops, 2500 rails and full-width coordinates, asserted within the 1 MiB transport limit and flagged partial) run in `./gradlew test`.

## Not verified (be explicit)
- **Dedicated server:** not run. The server path (`MtrTiles` → MTR `get_data`) was exercised only on the integrated server.
- **Two clients / multiplayer concurrency:** not run; the per-player limiter is unit-tested only.
- Other MTR major versions than 4.0.5: not tested (they report `unavailable`).
- Far railway is created by the harness through `update_data`; a naturally built large network was not tried, so tile size
  behaviour at the caps is covered by codec tests, not by a real big network.
- The "distant railways incomplete" note (shown when a tile in view was simplified, cut for size, or failed to load) is covered by the codec tests for the flag; it was not captured in a screenshot because the harness network never exceeds the caps.
- Distant-tile layer is client-side visual only; nothing here affects crossings.
