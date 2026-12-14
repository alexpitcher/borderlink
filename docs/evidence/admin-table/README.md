# Country Administration tabletop

The white cross marks the placed table. North stays at the top in world space. The 128 × 128 texture covers 256 × 256 blocks, with a line every 32 blocks. Station centres have white surrounds, rails are red and platforms are white. Country colours tint terrain and outline region rectangles. Unsampled terrain is dark blue.

## Data and rendering

- The existing dashboard opens through the same server permission checks. The table never opens a session to render. Only the current dimension's local region rectangles and RGB colours enter its chunk update tag. Bounds extending past the viewport use a one-block sentinel so the cut does not draw a false border. There are no names, IDs, equipment, records or access rules in the update.
- The server compares the public projection every 40 ticks, staggered by position. A newly placed table may take two seconds to receive its first overlay. The client uses the dashboard's MapView, TerrainLayer surface lookup and optional TransitSources reader. GUI layers also depend on screen state, so the deck composites its own raster. No distant tile requests or chunk generation.
- Visible tables sample loaded columns every 40 client ticks, also refreshing on territory changes. Nearby tables share an MTR read for 20 ticks. Changed pixels trigger a texture upload. Screens expire after 100 unseen ticks or on removal or world change.
- The baked artwork remains for inventory items and beyond the renderer's 24-block range. Old worlds may require re-placing a table if the chunk has no saved block entity. MTR coverage and loaded terrain depend on client view distance. Region seams are visible even between adjoining claims of the same country.

## Reproduction

Follow the [dashboard showcase setup](../../guides/testing.md) in a fresh development run directory with Java 17, Minecraft 1.20.1, Forge 47.4.28 and MTR 4.0.5. Run `./gradlew runClient -Pshowcase`. After the three territories are saved the harness closes the dashboard and captures `run/screenshots/08_live_table.png`.

For multiplayer review, compare an admin and an ordinary player looking at the same table. Move around it, change one claim and edit nearby track. Check the centre stays fixed, both displays refresh, and only the authorised player can open the dashboard. Repeat without MTR, with short render distance and after reloading the world.

## Results on the feature branch

Java 17.0.21.1, Forge 47.4.28, Minecraft 1.20.1 and MTR 4.0.5. Real Forge client using software GL under Xvfb, 1280 × 720. The scripted showcase uses a flat grass world. This verifies that the grass backdrop shows through the country tint. Varied terrain, four facings, shader packs, Create, JCM, two-player play and runtime without MTR remain unverified.

- `./gradlew test` ran 656 tests with no skips or failures, including projection, clipping, dimension filtering and raster order.
- `python3 scripts/export_assets.py --check` passed.
- `./gradlew runGameTestServer -x downloadAssets` passed all 198 required tests. This includes the new public update tag check after the admin closes the dashboard. The client fetched the assets separately after concurrent downloads failed.
- `./gradlew runClient -Pshowcase` reported **8 passed, 5 failed**. MTR supplied three stations, seven rails and one route. All three zones saved. Later, the kiosk step expected a passport after a single interaction. BlockPassportKiosk now opens a passenger session. No passport was issued, admission and exit timed out, and both the crossing wait and record check failed. The harness still exits successfully, so use its logged checks. No kiosk or gate behaviour was changed.

[Dashboard before closing](07_all_layers_including_rails.png) · [Deck after saving](08_live_table.png)

Only Paris Nord is in range of this table at X 100, Z −6. The station square is south of the centre cross. London and Berlin are 200 blocks away on either side. The rear rack obscures part of the deck in this first view.

### After restart

`./gradlew runClient -Pshowcase=2` on the saved world reported **4 passed, 0 failed**. The camera now looks south from the front of the table. The updated western boundary leaves a strip of unclaimed grass beside France. The station and table remain in the same world positions.

![In-game front view of the table after the boundary edit and reload](50_table_after_reload.png)
