# Border Management System — evidence

Everything here was produced on the pinned target (Minecraft 1.20.1, Forge 47.4.28, Java 17) in a sandbox with **software OpenGL
(Mesa llvmpipe) under Xvfb**. Read the labels: they say what kind of evidence each item is.

## Real Minecraft client, integrated server (local runtime)
Driver: `src/gametest/.../dev/BmsShowcase.java` (dev-only, inert unless `-Pbms`).
Run: delete `run/saves/bl_bms_showcase`, then `./gradlew runClient -Pbms` (workflow on a fresh world), then `./gradlew runClient -Pbms=2` (reopens the saved world).
(Linux sandbox command used: `LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew --offline runClient -Pbms`.)

What is real:
- The real client, the real integrated server, the real network channel and codecs between them, the real BMS screens.
- Two gates stand in the territory of Aurelia (territory drawn through the same API the dashboard uses: Borealis | Aurelia),
  configured by `TerritoryService.configureGate` as *arrival from Borealis* and *departure to Borealis*; the readers adopted
  their checkpoints from that configuration (no hand binding).
- **Every record in the registers comes from a real gate transaction** run by `GateMachine` and the reader adapter:
  tap → entry opens → passenger in chamber → checks → exit opens → passenger on exit side. Nothing is injected into the ledger.
- Real UTC timestamps, persisted by the normal save path, and read back after a full game restart.

What is simulated (be sceptical accordingly):
- Nobody presses movement keys. Positions are set directly (`teleport` for the real player, `moveTo` for others) and gate
  taps call the same `tap` entry point as a right-click.
- Only one real client exists. The other travellers (Marta, Jonas, Pierre, Sam, Lena) are **server-side mock `ServerPlayer`s**
  with an in-memory connection, so their *skins* are the default skins chosen by their UUID.
- The BMS is opened by calling the same server entry (`BmsSessions.open`) that the block's right-click uses, not by a
  simulated mouse click on the block. Tab changes use `BmsScreen.show`; table rows are clicked through the real click handler.
- Single-player owner is a **global** administrator. Country-scoped access is therefore **not** shown here.

Checks performed by the run (log: `showcase-log.txt`): ledger has 2 entries, 2 departures, 2 refusals, 1 abandoned and no
legacy or undated records; a name search narrows the entry register to 1 row on the server; the Close action creates a
server-side override and the gate then shows *closed by administrator* and does not admit; Reopen removes it; a CSV file is
written; after restarting the game the ledger is intact and the entry register lists its rows.

## Screenshots
| File | Shows |
|---|---|
| 01_overview | 24 h/7 d/30 d cards, daily chart, checkpoint and passport facts |
| 02–04 | Entry register, entry detail with skin portrait, departure register |
| 05–07 | Refusals (reasons), interrupted/abandoned, visitor register (last recorded status) |
| 08 | Server-side search by traveller name |
| 09–10 | Traveller profile with documents; passport register |
| 11–13 | Checkpoint monitoring; close confirmation; gate closed (state, who, since) |
| 14–16 | CSV export done; audit log; notification settings |
| 20–22 | After a full restart: overview, entries, audit log |

`sample-export.csv` is the file the export wrote (fictional showcase travellers only).

## Not done / not verified
- **Dedicated server**: not run. Starting it needs `eula=true` in `eula.txt`, which was deliberately not written on the
  maintainers' behalf. Server-side logic is the same code as the integrated server, but nothing here proves a dedicated
  process.
- **Two-client multiplayer**: not run. Country-scoped visibility is covered by `BmsServiceTest` (service level) and
  `BorderLedgerTest` (scope), not by a second logged-in client.
- **Real walking** through a gate with keyboard input and real skins of real accounts: not exercised.
- Restart in the middle of a transaction (`server_restart` reason): implemented, not tested.
- fr/de localisation: complete (a test checks every key), but not reviewed by a native speaker; not shown in screenshots
  (all are English).
- Rendering was software GL at 1280×720; performance on real GPUs is untested.

## Gate opening hours (added with the Checkpoints tab control)

`11a_opening_hours_invalid.png` (an entry that is not a time of day is refused on the screen, nothing is sent), `11b_opening_hours_set.png` (hours set from the real widgets; the server holds them and the gate list shows them), `11c_opening_hours_cleared.png`. Real client on the dedicated test box, vanilla rendering. `showcase-log.txt` is the full run of main plus the fix for #113: phase 1 9 passed / 0 failed, phase 2 2 passed / 0 failed.

**Why two steps failed for a while (#113).** The ledger step failed because the sequence tapped Lena's reader while the lane was still in the security hold raised by Pierre's revoked passport (the alarm added in #77); a tap during the hold is ignored, so her abandoned attempt never happened. The showcase now waits for the lane to be ready again first. The register-search step failed only on a world left over from an earlier run (the same mock players, so "Marta" had several rows); it passes on a fresh world, and the showcase now checks that the world is fresh first. Always delete `run/saves/bl_bms_showcase` before `-Pbms`. The gate logic itself was not at fault: `BorderRecordingGameTests` and `ImmigrationGameTests` cover the abandoned outcome headlessly.

