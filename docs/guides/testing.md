# Testing guide — what runs where, and what has *not* been run

**BorderLink on the maintainer's Mac:** never launch Minecraft here. Run the client, screenshot harnesses, Forge GameTests
and standalone server checks on the designated jump box in a disposable test world. If the jump box is unavailable, report
the runtime checks as blocked rather than falling back to the Mac. This does not change CI.

Run all commands with JDK 17 (`export JAVA_HOME=/path/to/jdk17`).

The headless `GameTestServer` disables ambient mob spawning and uses peaceful difficulty (including reused test worlds). Mock passengers remain survival players: explicit death/disconnect scenarios and gate assertions still run. This isolates border tests from unrelated hostile mob attacks; it does not change ordinary Minecraft servers or the client showcases. See #115.

| Level | Command | What it proves | Status in this work |
|---|---|---|---|
| Unit (pure Java) | `./gradlew test` | policy, registry, lane geometry, gate state machine (scenarios + 40-seed fuzz with invariants), safe file IO, lang completeness, core isolation | run, passing |
| In-world GameTests (headless Forge server) | `./gradlew runGameTestServer` | real blocks/block entities/NBT: crossing in 4 directions, refusals, wrong holder/copied item, revoked/expired/replaced, concurrency, adjacent lanes, 2-wide lane, restart recovery, vanished player, emergency redstone, door obstruction, fail-open on controller removal, door collision per phase, persistence round trip, kiosk | run, 70 passing |
| Jar build | `./gradlew build` | reobfuscated jar, resources | run, passing |
| Client launch + screenshots (dev only) | `xvfb-run … ./gradlew runClient -Pscreenshots` | real client loads all assets, renders blocks and the bilingual display (software GL) | see PR for screenshots |
| Dedicated-server smoke | **not run** | needs the operator to accept the Minecraft EULA; the GameTest server does run the mod on the dedicated-server dist | not done |
| Two-client multiplayer | **not run** | no second client/network in this environment | manual procedure below |
| MTR 4.0.5 coexistence + map layers | real client, `-Pshowcase` (below) | MTR 4.0.5 loads beside BorderLink in the dev client; its own `update_data` pipeline delivers stations/rails/a route to the client and the map reads them | run, see `docs/evidence/dashboard/` |
| Dashboard, three countries, equipment inheritance, crossing, restart | real client, `-Pshowcase` / `-Pshowcase=2` | scripted walkthrough described below | run, see `docs/evidence/dashboard/` |

## Known limits of the automated tests
- Mock players do not run client movement: "walking" is a teleport between lane cells. Collision geometry is checked separately; timing and safety are covered by the fuzzed core.
- A real player disconnect is simulated by removing the player entity.
- "Restart" is simulated by re-creating the controller from its saved NBT, not by restarting the JVM.

## Mutation checks performed
Deliberately breaking the controller's recovery call and the exit-cell guard each made a GameTest fail; five deliberate breakages of the state machine each made a unit test fail.

## Optional integrations that need another mod on the GameTest runtime

`./gradlew runGameTestServer -Ptianjin` also loads the pinned Tianjin Metro and Filters API jars (fetched once, SHA-1 checked, never bundled)
and runs `TianjinPidsGameTests`: a click on a Tianjin PIDS whose data block is missing is ignored instead of crashing (#211), and a click on one
that has its data block is left alone. The first test also proves the failure it guards against, by calling Tianjin's own handler directly and
expecting its NullPointerException. Without the flag those tests pass trivially, since there is no such block. Result on the Core box: 263 of 263.

## Border Operations Console

On Java 17, run `./gradlew build runGameTestServer`. `ConsoleGameTests` covers rotated multiblock removal, identity,
two seats, live revocation, ACK and gate confirmation. `ConsoleLayoutTest` exercises rays at both edges and the middle
of each surface in all four placements. The persistence test covers save, restore, duplicate ACK and pruning.

For the client, use a disposable run directory with `onboardAccessibility:false`, `pauseOnLostFocus:false` and
the default 70-degree FOV. Run `./gradlew runClient -Pconsole` with no existing `run/saves/bl_console` world.
The scripted operator uses the setup menu, sits, follows a real gate refusal from a synthetic passenger, focuses
the right screen, operates the two pads, uses the BMS controls, exits focus and dismounts. Look for `[ConsoleShowcase]`
in the log and `run/screenshots/console_*.png`. Add `-PconsoleFrames` to save additional silent gameplay frames.
For manual multiplayer checks, use two consoles on one checkpoint. Check that bystanders see standby glass, a
second operator sees the first ACK, and removing the role or desk during focus restores normal input.

## Manual two-client procedure
1. Start a server with the jar in `mods/`; join with two accounts A and B.
2. As op: `/borderlink example import`, build a lane (door, 2-cell chamber, door; reader beside the first door), `/borderlink bind gate <readerPos> borderlink_example:borealis_to_aurelia`, place a kiosk and `/borderlink bind kiosk <pos> borderlink_example:borealis`.
3. A uses the kiosk, taps the reader, walks through. B watches from the side: both must see identical door states. `/borderlink crossings` shows exactly one record.
4. Repeat while B tries to follow A in (must be refused), while A logs out in the chamber (lane must recover), and after restarting the server mid-check.


## Visual assets and screenshots (issue #3)

0. Design first: `python3 scripts/preview/preview.py ...` renders the model to a PNG in about half a second and is shown to the owner **before** any of the steps below ([design preview guide](design-preview.md)). It does not replace the real-client check.
1. `python3 scripts/export_assets.py --check` — runtime models/textures equal the export of `assets-src/blockbench/*.bbmodel` (CI runs this; stdlib only).
2. `./gradlew test` — includes `AssetValidationTest` (model/blockstate references, UV bounds, texture sizes, hinge/glass contracts) and the display-string checks in `LangCompletenessTest`.
3. `./gradlew runGameTestServer` — includes door collision per phase/direction and the 0.7-block corridor test.
4. Real-client screenshots (software GL under Xvfb, 1280×720; needs `run/options.txt` with `onboardAccessibility:false`):
   ```
   LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 \
     xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pscreenshots
   ```
   The dev-only `ScreenshotHarness` (gametest source set, never shipped) builds a lane in a flat creative world and drives the **real** state machine for the idle/approved/denied/out-of-service scenes, slows the door to 80 ticks for the opening sequence, spawns a NoAI villager for player scale, and *forces* some display states onto the client block entity for the `50_…55_` gallery (labelled as such). Output: `run/screenshots/*.png` (copied to `docs/evidence/visuals/`). `00_warmup` is a throw-away first frame.


## Dashboard showcase (issue #4) — real client, scripted
The first build needs network access: `build.gradle` downloads MTR 4.0.5 once into `build/mtr-lib/` and verifies its SHA-1. It also fetches WorldEdit 7.2.15 (the release the modpack ships), the same way, for the GameTests only: `WorldEditCopyGameTests` runs the real `//pos1 //pos2 //copy //paste` on a lane and checks the copy gets its own identity and does not keep a hand binding into another country. WorldEdit is GPL-3.0, so it is a runtime-only test dependency: nothing is compiled against it and it is never bundled. **Create** is not loaded in any test: its schematics are vanilla structure NBT, which `CopyGameTests` already pastes with the same `StructureTemplate` machinery, but pasting with Create's own schematicannon has not been run. The dev-only `DashboardShowcase` (gametest source set, never shipped) drives the **real** client screens with synthetic mouse/keyboard events:
```
rm -rf run/saves/bl_showcase run/screenshots/*.png
LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 \
  xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pshowcase      # phase 1: build, save world bl_showcase, quit
LIBGL_ALWAYS_SOFTWARE=1 ... xvfb-run ... ./gradlew runClient -Pshowcase=2    # phase 2: reopen the saved world, verify persistence
```
Phase 1 builds an MTR network (three stations, rails, one route) through MTR's own server operation, adds France/Germany/United Kingdom from the picker, draws their zones with the mouse, directs the gates through the UI, checks each country's equipment look, issues a passport at the French kiosk, crosses the French arrival lane, edits a boundary (an overlapping edit is refused, a legal one saved), `/clone`s a lane, and saves. Every `PASS`/`FAIL` is logged with the prefix `[Showcase]`. Screenshots land in `run/screenshots/`.

Not covered: a second client or a dedicated server (not available here), real mouse/keyboard input from a person, other GUI scales and resolutions beyond 1280×720 at scale 2.


## Issue #9 equipment

- Unit: `OverheadTest` (state mapping, geometric linking incl. ambiguous/unlinked/height window), `WelcomePolicyTest`, `FlagRasterTest` (all eight bundled flags + custom), `AssetValidationTest` (new models, overhead/deck/flag geometry vs. renderers).
- GameTests: `WideGateGameTests` (contiguity, real `Player.move` walk-through, all four facings, adjacent standard lane, refusal, emergency, remote closure, pair integrity, structure copy + rotation + restart), `CheckpointEquipmentGameTests` (overhead sync/unlink/ambiguous, barriers, decoration, flags), `WelcomeGameTests` (welcome only on a fresh ENTRY, never on refusal).
- Real client: `./gradlew runClient -Pequipment` (dev-only `EquipmentShowcase`) builds a checkpoint with every piece and writes `run/e*.png`. Needs `run/options.txt` with `onboardAccessibility:false`; headless: `LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pequipment`. Branding scenes force a country `Look` onto the client block entities (presentation only); gate state scenes use the real state machine.

## Equipment ownership (ADR 0010)

- Unit: `LaneResolutionTest` (layout choice and ownership verdicts, pure).
- GameTests (`OwnershipGameTests`, real server level, real blocks and block entities, mock players only where noted): tandem lanes keep their own chambers; removing a reader or breaking a lane opens only its own doors; ambiguity refuses and resolves; a pre-upgrade reader keeps its reading; a door line has one controller and ownership passes on removal; stale owner records (a pasted copy) are reclaimed; a replacement reader resumes; opposing lanes side by side; flipping the reader's side; owner and layout survive save/load of the block entity data.
- Not covered by these tests: a real client, a dedicated-server process restart (block entity NBT round-trips are tested, a JVM restart of this feature is not), WorldEdit or Create themselves (see `docs/guides/schematics.md` once written).
- Before this change the first three scenarios failed on `main` (run recorded in the PR).


## Staffed passport booths (issue #61, ADR 0013)

- Unit: `ChoreographyTest` (stage order and timing, pose continuity, the stamp lands once), `StaffedBoothFlowTest` (the officer's inspection in front of the shut entry: nothing opens early, the approval is looked at again when the officer is done, refusal is immediate, walking away / restart / emergency / out-of-service / an intruder during the inspection, one passenger per lane; and the general release hold of a chamber-scan lane), `GateFuzzTest` (a staffed-booth soak of the same invariants, 40 seeds, plus one for the release hold), `CheckpointPlanTest` (the front-facing booth: desk, counter sections, post, three-high walls, service window, roof, sign, stop line, lane side), `OfficerPathTest`, `AssetValidationTest` (the new models), `LangCompletenessTest`.
- GameTests (`BoothGameTests`, `PrefabGameTests`): one invulnerable officer at the post and the lane open; displaced officer returned and a duplicate removed; missing officer → out of service and reopens on a replacement; broken desk → ordinary gate again; misaligned desk reported; desk link survives a reload without a new officer; approved crossing in four directions (officer shown serving the passenger, cosmetic proxy carries no id/holder/serial, the real passport never leaves the inventory and is never duplicated, the entry opens only after the officer is done, one crossing, one CLEARED event); revocation while the officer stamps keeps the entry shut and is recorded once; document refusal as a quick stamp; no passport in hand; walking away; officer vanishing mid-inspection; restart mid-inspection; a second passenger cannot join or disturb; the prefab builds the whole booth in four orientations, mirrored or not.
- Real client (dev-only `BoothShowcase`, gametest source set, never shipped): `./gradlew runClient -Pbooth` builds a left and a right booth in a flat creative world with the real prefab, lets the client player walk up to the front of one, drives an approved inspection, a refusal and an unstaffed booth through the real lane, and captures a frame whenever the officer's own animation reaches a named moment. Output: `run/screenshots/booth_*.png` (see `docs/evidence/staffed-booth/`). It needs a display: run it on a machine with a desktop session (software GL via Mesa works). It slows the inspection for capture only.
- Real client (dev-only `SignBrushShowcase`, same source set): `./gradlew runClient -Psignbrush` drives MTR's own sign-selection screen (#81). Put `resourcepacks/borderlink-mtr-signs` in `run/resourcepacks`, select it in `run/options.txt` (`resourcePacks:["vanilla","mod_resources","file/borderlink-mtr-signs"]`, `incompatibleResourcePacks:[]`) and delete `run/saves/bl_signbrush_showcase`. It gives the player MTR's brush, right-clicks a board, pages to six BorderLink signs by clicking the screen's own buttons, closes the screen and checks the server-side board; output `run/screenshots/signbrush_*.png` (see `docs/evidence/signs/brush/`). The sign grid's buttons are one per sign and only the current page's are visible, so it pages by visibility with a cooldown (visibility refreshes on the render pass, which lags the client tick under software GL).
- Real client (dev-only `RailwayShowcase`, same source set): `./gradlew runClient -Prailway` builds a British platform from the `borderlink-railway` MTR objects (#85). Copy `resourcepacks/borderlink-railway` to `run/resourcepacks`, select it in `run/options.txt` (`resourcePacks:["vanilla","mod_resources","file/borderlink-railway"]`) and delete `run/saves/bl_railway`. It logs `[Railway] object <id> loaded by MTR` (or `NOT loaded`) for each object and writes `run/screenshots/railway_*.png` (see `docs/evidence/british-coverage-85/`).
- Not covered: a second client or a dedicated server (the two-passenger case is a GameTest, not two real clients), shader packs, real input from a person. The manual procedure for the two-client check is the one above, with a booth in place of the e-gate: passenger A presents to the officer, passenger B waits behind the stop line and must not be able to start or disturb the inspection.
