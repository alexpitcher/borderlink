# In-game PIDS boards on running MTR services (15 December 2026)

Reproduce: `rm -rf run/saves/bl_transit_showcase; cp -r resourcepacks/borderlink-pids run/resourcepacks/; ./gradlew runClient -Ptransit -Pjcm [-Pquick]`
(real client, software GL, shaders off, MTR 4.0.5 + JCM 2.3.0 pinned; harness `src/gametest/.../dev/TransitShowcase.java`). The world is built through MTR's own `update_data`;
trains come from MTR's simulator (existing m_train cars, nothing modified); the boards read the arrivals MTR hands to JCM.

## What the screenshots show (honest)
Second run, after fixing the harness (projector placed facing the viewer) and the platform-layout column spacing in `board.js` (time column 0.18 -> 0.20 W, destination at 0.27 W):
- `transit_paris_arrivals_projector_{3,6,10}m_from_south.png`: BorderLink **arrivals** board (`borderlink_arrivals_fra`) at Paris Nord with live trains: "Arrivees", clock, "20:59 Berlin Hbf 2 min" rows. Time and destination no longer touch.
- `transit_paris_departures_projector_{3,6,10}m_from_south.png`: the **departure** preset (`borderlink_board_fra`) on the same platform, same live trains ("21:02 Berlin Central 4 min").
- Readability: legible at 3 m, small but readable at 6 m, hard to read at 10 m on this small platform layout. In the 3 m shot my camera frames the board low and the hotbar covers its bottom row (camera issue, not a board fault).
- `transit_control_*` (earlier run, see git history of this folder): a plain stone block drew normally, so earlier empty frames were the board facing away.
- Titles/destinations alternate between the theme's languages (JCM cycles `a|b` strings), so a still frame shows one of them.

## Not done / unverified
Terminating-row and origin-column shots on live data (the Paris platform only has through trains to Berlin in this single-direction world), delay row, 1A block (renders as a bare post, unresolved), wide/portrait layouts, other themes, shader pack, border checkpoints and signage in this world, return direction (needs a turn-back rail).
