# In-game PIDS boards on running MTR services (15 December 2026)

Reproduce: `rm -rf run/saves/bl_transit_showcase; cp -r resourcepacks/borderlink-pids run/resourcepacks/; ./gradlew runClient -Ptransit -Pjcm [-Pquick]`
(real client, software GL, shaders off, MTR 4.0.5 + JCM 2.3.0 pinned; harness `src/gametest/.../dev/TransitShowcase.java`). The world is built through MTR's own `update_data`;
trains come from MTR's simulator (existing m_train cars, nothing modified); the boards read the arrivals MTR hands to JCM.

## What the screenshots show (honest)
- `transit_paris_arrivals_projector_6m_from_north.png`: **the first genuine in-game BorderLink arrivals board** (preset `borderlink_arrivals_fra`, PIDS projector,
  platform layout) at Paris Nord, showing "Arrivées", the clock and three real Channel Line arrivals "Berlin Hbf" (2 / 2 / 4 min) from live trains.
- It is seen from the NORTH: the projector's image faces the opposite side to the block's `facing=south` in the harness, so from the south (`..._from_south`) nothing is drawn.
  Harness fix needed: place it facing north (or view from the other side) for the proper viewing shots.
- `transit_paris_arrivals_1a_*`: the PIDS 1A block renders as a thin white post in this harness and **no board content is visible** (not configured/synced correctly; unresolved).
- **Visible defect:** on the small "platform" layout the time and the destination touch ("20:52Berlin Hbf"): column spacing is too tight in JCM's real font. The mock test could not show this.
- At 6 m the platform layout text is very small (about 8 px tall in a 1280x720 frame); readability needs the larger layouts or closer viewing.
- `transit_control_*`: control shots (a plain stone block is drawn normally), proving the camera was right and that the earlier empty screenshots were the board facing away.

## Not done
Departure and terminating-row shots, origin column on live data, 3/10 m distances, wide/portrait layouts, shader pack, 1A board, other themes.
