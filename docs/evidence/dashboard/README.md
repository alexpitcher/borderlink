# Evidence: country administration, territory map and equipment inheritance (issue #4)

All screenshots are from a **real Minecraft 1.20.1 / Forge 47.4.28 client** (software GL under Xvfb, 1280×720, GUI scale 2) with **Minecraft Transit Railway 4.0.5** loaded beside BorderLink, produced by the scripted `DashboardShowcase` (procedure in `docs/guides/testing.md`). The script uses synthetic mouse/keyboard events on the real screens; it is not a person at the keyboard.

## Results of the final run (same commit as these files)
| Command | Result |
|---|---|
| `./gradlew test` | BUILD SUCCESSFUL, 289 tests, 0 failures |
| `./gradlew runGameTestServer` | All 70 required tests passed |
| `python3 scripts/export_assets.py --check` | runtime assets match the Blockbench sources |
| `./gradlew runClient -Pshowcase` (phase 1) | 10 passed, 0 failed |
| `./gradlew runClient -Pshowcase=2` (phase 2, game restarted, world reloaded from disk) | 4 passed, 0 failed |

Phase 1 checks: MTR's own data reached the client (3 stations, 3 platforms, 7 rails, 1 route); three countries added from the picker; three zones drawn with the mouse and saved on the server; every gate directed through the UI; UK gate+kiosk speak English only, France French then English, Germany German then English, each kiosk carrying its country's look; the French kiosk issued a French passport; a crossing through the French arrival lane was recorded exactly once; a `/clone` of that lane got its own identity, stayed disabled with no checkpoint, and showed the German look. Phase 2: countries, zones, equipment, the one still-undirected copy and the French reader's language survived a full client+server restart.

## Screenshots
| File | Shows |
|---|---|
| `01`, `02` | empty dashboard with MTR layers; the layers panel with MTR 4.0.5 status |
| `03_preset_picker` | the seven bundled countries |
| `04`, `05`, `06`, `07` | three countries over MTR stations/route/rails; each layer toggled independently |
| `10_reader_*_unassigned` | gates before any direction is chosen |
| `11`–`14` | equipment needing attention, the gate setup screen, directed equipment, the equipment list |
| `20_reader_*_branded`, `21_kiosk_*` | each country's reader and kiosk: flag, colour, languages |
| `30`, `31` | the French lane admitting a traveller; after the crossing |
| `40`–`42` | overlapping boundary edit refused; a legal edit pending; saved |
| `43_copied_lane_in_germany` | a cloned lane, disabled, presenting as the country it stands in |
| `50_after_restart_dashboard` | the dashboard after restarting |

## Review-fix verification (this revision)
- Administrative data is filtered **on the server** (`DashboardServiceTest`): a country administrator receives audit entries tagged with their own countries only, no passport totals or administrator lists for other countries, no online-player list, and equipment of other countries with authority/origin/destination/setting blanked. Server-wide (untagged, e.g. pre-existing) audit entries are global-only. Public geography (regions, equipment positions) remains shared.
- MTR map cache and route accuracy: `MtrReaderAccuracyTest`, `FingerprintTest` (unit tests against MTR's real classes). Route lines are drawn solid / dashed / dotted for exact / inferred / approximate; the showcase screenshots were re-captured in this revision (`04`, `07`): with no depot path on the client the scripted route is drawn dashed (inferred), as designed.
- Equipment reassignment (GameTests, 73/73): idle gate follows a moved/removed/swapped border, a reshaped region, a deleted country; an occupied gate finishes its passage under the binding it was accepted under and rebinds when idle; a hand-bound gate is never rebound; copied gates (idle, and cloned **mid-passage**) get their own identity, replay no crossing and come up safe. The deleted-country test skips its assertions when the persistent local world already holds passports for that country (removal is then correctly refused).

## Honest limitations
- Viewing MTR infrastructure beyond the player's vicinity is designed but not implemented (see ADR 0006).
- **One client only.** No second client and no dedicated server were available, so server-enforced permissions (operators vs. country administrators vs. others) are verified by GameTests/unit tests on the server logic, not by a second player in a live session.
- MTR sends its network only for the area around the player, so the map draws only what the client has received (and, with no depot path on the client, route lines through junctions are inferred and drawn dashed). The terrain layer likewise shows only chunks the client has loaded.
- The scripted MTR network is straight track built through MTR's own `update_data` operation; real, curved networks are covered by `MtrReaderTest` against MTR's real classes, but were not screenshotted.
- Terminal text exists in English, French and German. The French and German strings have not had a native-speaker review. Other language codes fall back to English.
- The other bundled countries beyond the three scripted (Ireland, Belgium, Luxembourg, Austria) were added to the picker and validated by `BundledPresetsTest`; their equipment was not individually screenshotted.
- Software rendering: colours and font smoothing may differ on a GPU.
