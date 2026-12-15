# Station boards (optional JCM PIDS presets)

`resourcepacks/borderlink-pids` adds eighteen PIDS presets (nine departure boards and nine matching **arrivals** boards) to **JCM 2.3.0** (MTR 4.0.5, Forge 1.20.1) that show MTR arrivals and departures:
`borderlink_board_fra`, `_gbr`, `_deu` (approved themes), `_aut`, `_bel`, `_irl`, `_lux`, `_rus` (proposed, awaiting review; Russia is Russian first, then English) and `_neutral`
(unknown country, high contrast). One shared renderer (`scripts/board.js`) chooses its layout from the block's own size:
wide concourse board (>= 2.5:1 and tall enough for five rows), portrait (taller than wide), otherwise a platform board.
No BorderLink dependency, no new block, no Java, no external API; JCM's and MTR's own presets stay available.

## Use
1. Install JCM 2.3.0 and MTR 4.0.5 and enable `borderlink-pids` in Options → Resource Packs (the BorderLink modpack ships it, off by default; otherwise copy `resourcepacks/borderlink-pids` or the built ZIP into `resourcepacks/`).
2. In JCM's config enable **scripting** (JCM does not load script presets otherwise; this is checked in `PIDSManager`).
3. Place a JCM PIDS block (PIDS 1A, LCD PIDS, RV PIDS, or the PIDS Projector for an 8x2-style wide board), open it, choose a `BorderLink ...` preset,
   select the station platforms with JCM's own platform selection. Choose the theme by hand (no coupling to BorderLink countries).

## What is shown, and the rules (all in `board.js`, tested)
- Only departures: terminating trains and departed ones are not listed. Empty feed = "No departure data", never "cancelled" (freshness cannot be established). Invalid times are omitted; valid rows are sorted by expected departure.
- Scheduled time = expected time minus deviation (MTR adds the deviation to its times; checked in `Siding`'s bytecode, not at runtime).
- Real-time and |deviation| <= 60 s = On time; late = "the planned time struck through with the expected time beside it (German-monitor style) and "+N min"; early = Early; schedule-only (no real-time) = Scheduled (never green); non-finite real-time deviation = Status unknown.
- Countdown never goes negative ("Due"). More services than rows page every 5 s (stable between flips).
- Colours/locale order follow the handoff table; the British board is monochrome amber (words carry the status). Route badges use the real route colour.

## Verification status (honest)
- `node scripts/pids/test_board.js` (CI): the script runs against a **mock** of JCM's Text/Rect/pids API; 320 theme x layout x scenario renders stay inside the board,
  status/paging/terminating logic asserted. `docs/evidence/station-boards/` are *simulated* previews drawn from those calls (not in-game).
- **Loaded by the real JCM 2.3.0 in a real client (14 December 2026, `docs/evidence/pack-load-check/`):** all eight `borderlink_board_*` presets are in JCM's custom PIDS list and none reported a script error. This check found and fixed a real defect: the pack's definition file sat in its own namespace (`assets/borderlink_pids/`), which JCM never reads (it reads only `jsblock:joban_custom_resources.json`), so before the fix none of the eight boards existed in the game at all.
- NOT done: no real trains/platforms and no board rendered in the world, so these are unverified in-game: the global names (`Text`, `Rect`, `TextUtil`, `pids`
  confirmed from the JCM 2.3.0 jar), text squeeze with JCM's font, units of `deviation` (ms assumed), 4:1 projector support, chunk boundaries/rejoin/multiple boards,
  stale-data labelling (JCM gives the script no staleness signal), calling points, delay trends, cancellation/platform change (no reliable source: omitted).

## Arrivals boards (`borderlink_arrivals_<theme>`, added 14 December 2026)
Same eight themes, same shared renderer (`board.js`, switched by `BL_THEME.mode = "arrivals"`); the departure presets are unchanged. Layouts follow the block size exactly as for departures.
- Lists services **reaching this station**, including **terminating** ones (their destination cell reads "Terminates here" / "Terminus" / "Endet hier" instead of repeating the station). Departed trains are dropped.
- The time is the **expected arrival** (MTR's arrival time, which already includes the deviation); a delay shows planned time struck through, expected time, and "+N min" exactly as on departures; schedule-only data is "Scheduled", never "On time".
- Only a train whose `arrived()` flag is explicitly set and which has not departed shows "At platform" / "En gare" / "Am Gleis".
- **Origin ("From") column - only when provable.** `ArrivalResponse` carries no origin. The board derives it from the route's own platform list (`ArrivalWrapper.route().getPlatforms()`, first stop) and shows a From column **only if every visible row has one**: non-circular route, at least two stops, this stop is not the first, first stop is a different station. Otherwise the column is omitted. The destination is never shown as an origin. Caveat: this is the route's first stop, not the previous stop; whether JCM's script sandbox lets the script call `route()` was not proven at runtime (a failure leaves the column omitted).
- Tested: `node scripts/pids/test_board.js` (mock of JCM's API; arrivals logic, origin rules, terminating, delays, 16 themes x 4 layouts x 5 scenarios, and a replay of four real MTR rows whose deviations were 124-136 s). **In game (15 December 2026, Core jump box, MTR 4.0.5 + JCM 2.3.0, shaders off):** arrivals and departures boards on a platform with trains running on a real MTR line show live rows and countdowns; units: MTR/JCM give `deviation` in milliseconds. **Not seen live:** a delayed row (MTR reported no deviation above 1 s in a 6.7-minute watch; the delayed layout is covered by the unit renders), shaders and a second client. See `docs/evidence/transit-boards/`.

## Functional test procedure (performed 15 December 2026; repeat after changes to `board.js`)
1. Dev client with MTR 4.0.5 + JCM 2.3.0, JCM scripting enabled, `borderlink-pids` selected.
2. Build two stations, a route with a depot/siding (use MtrStage-style `update_data`, plus a depot and siding), deploy, wait for trains.
3. Place a JCM PIDS block per layout, choose `BorderLink Arrivals ...` and `BorderLink ...` presets, select the platform(s).
4. Check from 3, 6, 10 m: readability, terminating row, delay row, platform; repeat with a shader pack; record screenshots in `docs/evidence/station-boards/`.

## Russian boards: RZD layout (#106)

`borderlink_board_rus` and `borderlink_arrivals_rus` use their own layout in `board.js` (`layout: "rzd"`). It follows the RZD unified wayfinding guide (2013), section 5.3, pp. 114–118.

- **Concourse board** (wide PIDS): a blue-grey frieze with the white «i» disc, the Russian title over the English one, and a black clock. Below it is a red band of column headings in Russian, with English beneath, then alternating white and light-grey rows.
- **Platform board:** the same frieze with «Путь N / Track», and yellow-green LED rows on black. The number appears only when every train shown uses that track.
- **Columns:** train, destination, time, track and delay. Trains are in timetable order.
- **Only data MTR supplies:** there is no train category or origin column. The delay cell is blank when MTR has no real-time data, so the board never shows a guessed value.
- **Portrait boards** keep the shared layout in the RZD colours.

| Guide (top) and simulated layouts | Live on Core |
|---|---|
| ![reference](../evidence/russia/rzd_reference_vs_simulated.png) | ![live](../evidence/russia/rzd_live_boards.png) |

**Live-service check (Core jump box, 14 December 2026).** Environment: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, JCM 2.3.0, and the 81-717 pack.

A fixture built MTR's own three-station line through `update_data`:
- a route;
- a depot with a two-car 81-717 formation on a siding, generated and deployed;
- five vehicles running.

The LCD and RV boards at Paris Nord, bound to its platform, showed the live departures and arrivals («Channel Line · Berlin Hbf · 22:44»), with the track number in the header. The delay column stayed blank because the depot ran on its timetable without real-time data.

![platform board, final layout](../evidence/russia/rzd_live_platform_board.png) ![train at the platform](../evidence/russia/rzd_live_train.png)

Not done: a Soviet/MPS-era board. It needs dated period references (owner scope in #106) and is still open.

## Installing the four resource packs on a server or client
Build the installable ZIPs reproducibly with `python3 scripts/packs/build_zips.py` (output in `build/resourcepacks/`, with `SHA256SUMS`; `--check` validates all four and proves the build is reproducible). The sign pack is **held** from published artifacts until the icon-rights decision (#116); build it locally with `--include-held`.
- **Client (per player):** put the ZIP(s) in `resourcepacks/` and enable them in Options -> Resource Packs, above MTR's own pack. The BorderLink modpack ships `borderlink-pids`, `borderlink-totems` and `borderlink-announcements`, off by default.
- **Server:** these are client resource packs (MTR signs, JCM PIDS scripts, totem models, chimes); a dedicated server does not load them. To make every player get them, set `resource-pack=<https URL of the ZIP>` and `resource-pack-sha1=<sha1>` in `server.properties` (host the ZIP somewhere you control; do not use the held sign pack until #116 is decided).
- **PIDS also need** MTR 4.0.5 and JCM 2.3.0 on the client; choose a `BorderLink ...` or `BorderLink Arrivals ...` preset on a JCM PIDS block and select its platform.
- **Reproducing the in-game test:** `./gradlew runClient -Ptransit -Pjcm` (see `docs/evidence/transit-boards/README.md`).
