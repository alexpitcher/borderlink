# Proposal: genuine passenger information and a wider sign range

Status: **proposal, nothing built.** Pinned targets: MTR 4.0.5 (jar and the 4.0.6 / Transport-Simulation-Core sources for reading only), JCM 2.3.0. Previews: `docs/evidence/design-proposals/`. Measurements: `docs/evidence/design-proposals/schedule-probe/`.

## 1. PIDS

### 1.1 What MTR and JCM actually give a board

How a JCM board gets its rows (read from the jars, `javap`): `PIDSRenderer` calls MTR's `ArrivalsCacheClient.requestArrivals(platformIds)`. The cache asks the server every 3 s (`ArrivalsCacheServer`, 1 s server cache) with `ArrivalsRequest(platformIds, maxCountPerPlatform = 10, maxCountTotal = -1)`. The server answers from `Siding.getArrivals`, which walks the depot's generated timetable and returns, per platform, the next ten services for **the next 24 hours**, nearest first.

Per service the script sees `ArrivalWrapper`: `destination, arrivalTime, departureTime, deviation, realtime, departureIndex, terminating, arrived(), departed(), route(), platform(), cars()`.

| Question | Answer |
|---|---|
| Is there an authoritative timetable? | **Yes, but only as the 10-per-platform window.** MTR builds each service from the depot's departure list (frequencies, or `realTimeDepartures` in real-time mode) plus the generated path. `arrival = scheduledArrival + deviation`; `deviation` is a separate field. The full timetable is not sent to the client; the client has the depot's frequencies but not per-platform times. |
| Is the scheduled time stable? | **Measured: yes.** `arrival - deviation` stayed within **1 ms** for all 44 services over a 9-minute probe, including 13 that changed from schedule-only to real-time. The expected time (`arrival`) did move. So the jumping is in the *displayed expected time*, which MTR's countdown shows; the scheduled time can simply be shown instead. |
| Service identity | `departureIndex` (index into the siding's departure list) plus route and platform plus the scheduled time. No duplicates in any poll. `departureIndex` alone is not unique (it repeats each cycle and across sidings). A stable key is `(platformId, routeId, departureIndex, scheduled time rounded to 2 s)`. |
| Future services | **Visible already**, up to 10 per platform, 33 minutes ahead on the test line (12 services an hour per platform). Rows with `realtime = false` are schedule-only. On a busy platform ten rows cover less time; a board serving several platforms gets ten from each. |
| Disappearing rows | MTR drops a row **at its expected departure** (last sighting: 4 s before to 0 s of departure in all 44 services). It never reports cancellation, delay cause or a departed state. **A vanished row means "departed" in normal operation; it cannot mean "cancelled".** Regenerating a depot also changes the timetable, so services can appear and disappear for administrative reasons. |
| Real-time vs schedule-only | `realtime` is true only while a vehicle is assigned to that departure (11 % of rows in the probe). Future services are schedule-only with `deviation = 0`. |
| `arrived()` / `departed()` | **Clock comparisons**, not sensors: `arrivalTime <= now`, `departureTime <= now`. They are meaningful only when `realtime` is true (the expected time then follows the vehicle). |
| Origin | Not in the response; derivable from `route().getPlatforms()` (done, live-verified earlier). Calling points: no reliable source. |
| Persistence | A script gets a per-block `state` object (JCM calls `create/render/dispose` with it), alive while the block is rendered; it is not persisted across a chunk unload or restart. |
| Cancellation | **No MTR concept.** Only an explicit confirmation can set it. |

Not measured: real delays (the healthy test line ran within 2.4 s of schedule; an earlier jam gave 20-60 s deviations but was not recorded on a board), a regenerated depot, a real-time (wall-clock) depot, more than one siding, manual sidings. The arithmetic is consistent with the 4.0.6 source, which was read for `iterateArrivals`; the jar's constructor signatures match.

Existing BorderLink code: `TransitMap` and `MtrReader` read stations, platforms, routes and rail geometry for the dashboard map; they read **no timetable, frequency or arrival**, so there is nothing there to reuse for PIDS. The `board.js` renderer already computes the scheduled time as `arrival - deviation`; what it does **not** do is keep rows in scheduled order (it sorts by expected time, so a delay reorders rows), carry a row's identity between frames, or show Approaching, Boarding, Awaiting live information or Cancelled.

### 1.2 Proposed behaviour (derived only from the data above)

Scheduled time = `arrival - deviation`, frozen per service key, shown in the first column and never replaced by the expected time. The row order is **scheduled time**, ties by platform then route. A row keeps its slot until it departs.

| Status | Rule | Reliability |
|---|---|---|
| Scheduled | `realtime` false, more than 3 min before the scheduled time | exact |
| Awaiting live information | `realtime` false and the scheduled time is within 3 min (no vehicle is assigned yet), or the board receives no rows at all | exact; says only that no live data exists |
| On time | `realtime`, `deviation` < 60 s | real-time |
| Delayed | `realtime`, `deviation` >= 60 s: scheduled time stays; the status cell alternates "Delayed" and "Exp HH:MM" every 4 s | real-time |
| Early | mirror of Delayed | real-time |
| Approaching | arrivals boards: `realtime`, not yet `arrived()`, expected within 60 s | estimate |
| At platform / Boarding | `realtime`, `arrived()` and not `departed()` (arrivals: At platform; departures: Boarding; Departing in the last 30 s) | estimate (clock-based, only while `realtime`) |
| Terminating here | `terminating` | exact |
| Departed | row vanished within 5 s of its departure: keep it 20 s as "Departed" (optional, from the per-block ledger) | inferred |
| Cancelled | **never inferred.** Needs an explicit source: a BorderLink operator action (Level 2), or the block's own custom message. | explicit only |

A row that disappears before its scheduled departure is **not** shown as cancelled. With Level 1 it is simply removed (and the ledger notes it); with Level 2 the operator can mark it.

### 1.3 Two levels of integration

**Level 1, script only (recommended first slice, no Java).** Rewrite `board.js` around a per-block ledger in JCM's script `state`: key, frozen scheduled time, first and last seen, status with hysteresis (no flicker around 60 s), the departed hold. No new block, network or save data. Delivers everything in the table except Cancelled and anything beyond MTR's 10-per-platform window. Pure logic, so it is covered by `test_board.js` with real logged rows (the probe data is committed for that).

**Level 2, a BorderLink timetable service (only if Level 1 is not enough).** A server-side cache keyed by the service identity, persisted per dimension, fed from the same `arrivals` operation. It would add: cancellation by an operator command, a horizon beyond ten rows, and continuity across restarts. JCM scripts cannot read mod data, so it needs either a custom packet to clients plus a Java hook that feeds the board script, or a BorderLink PIDS block of our own. That is a major architectural step and a dependency on the BorderLink mod (the PIDS pack is currently independent of it). I recommend deciding after Level 1 is seen in game.

Rejected: treating a snapshot of predicted arrivals as the timetable (predictions move, and rows vanish at departure); inferring cancellation from absence; reading Siding internals through reflection (server-only, unstable across versions).

### 1.3a Capacity, paging and the large boards

JCM canvas sizes are fixed by the block: PIDS 1A 186x60 (three readable rows), projector 136x76 (four), RV silhouettes 136x76. **No stock block has ten rows.** To meet "ten or more services" without a new block: *concourse slice* presets (`..._slice1`, `_slice2`, `_slice3`, `_slice4`) that show rows `[3(s-1) .. 3s)` of the same ordered list, header on the first and page marker on the last; stacked vertically they read as one table (the mock shows three slices = nine rows; four = twelve). Paging only when the list exceeds the stack: whole-page flips every 8 s, a "page 1/2" marker, rows never reordered within a page. Alternating status/expected-time cell every 4 s, in step across slices because it derives from the clock. The existing `Concourse` presets stay as the single-board layout.

All eight national themes share the renderer, so this applies to arrivals and departures in every theme; the monochrome British LED relies on words, not colour.

### 1.4 Preview

`docs/evidence/design-proposals/pids-proposal.png` (mock, drawn with the project's font at 5x the real canvas, not from board.js). Shows nine services over three slices, Delayed alternating with "Exp 14:55" while 14:52 stays fixed, Approaching, At platform, Awaiting live info, Cancelled, in FR, GB and DE palettes.

### 1.5 Decisions needed

1. Approve Level 1 as the first slice. 2. Who confirms a cancellation (operator command, a console action, or not supported)? 3. Is a "Departed" hold wanted? 4. Slice presets versus asking for a tall PIDS block upstream.

## 2. Physical signage

### 2.1 What MTR 4.0.5 supports (read from the jar and sources)

| Native equipment | Size | Custom BorderLink content? |
|---|---|---|
| Railway sign, 2 to 7 slots, even or odd, with end poles, `railway_sign_middle` between | A **slot is 0.5 x 0.5 block**; a board is 1 to 3.5 blocks wide, 0.75 block frame (12 px) with the slots 0.5 tall. Placement picks the number of middle blocks; text flows into empty slots to the side, squeezed to fit | **Yes**: our pack (448 entries). Entry flag `small: true` draws the pictogram at 75 %. One row only |
| Station name wall / wall black / grey; tall wall, tall standing, tall block (single and double sided); entrance short / tall | One block wide (12 to 14 px of it drawn); tall variants are stacked one-block segments 0.5 to 1 block deep; entrance plaque 1 x 0.5 or 1 x 1 | No (they draw the station's name and colour) |
| Route sign standing / wall, metal or light | 1 wide x 1 high, 1 to 4 deep | No (draws route names) |
| PIDS 1 to 4, single arrival, arrival projector small / medium / large | One-block models (the projectors are a 4 to 8 px hanging fitting) | No; JCM's boards are the large displays |
| Decoration Object (`mtrsteamloco:eye_candy`) | **any size**: an OBJ model and texture from a resource pack (the totems are 1 x 3) | **Yes**, static texture, any dimensions, no live text |

### 2.2 Proposed families

Same pictograms, same navy and national palettes; flags and text rendered with the repository's Barlow (PT Sans for Cyrillic). Preview: `docs/evidence/design-proposals/sign-families.png` (elevations to scale with a player silhouette; icons are the real pack textures; MTR draws sign text in its own font).

| Family | Size | Mechanism | New or existing |
|---|---|---|---|
| Compact | 0.375-block icon in a 0.5 cell | MTR sign entry, `small: true` | resource-pack entries only |
| Square pictogram | 0.5 x 0.5 per cell, 1 to 7 | MTR sign entries with empty text | resource-pack entries only |
| Standard overhead | 3 to 3.5 x 0.75 | MTR railway sign (existing 448) | exists |
| Extra-wide suspended | 6, 8 and 10 x 1 | Decoration Object with hangers | new OBJ + textures |
| Vertical | blade 0.5 x 2; pole sign 1 x 1.4; the 1 x 3 totem | Decoration Object | new OBJ; totem exists |
| Large wall-mounted | 2 x 1, 4 x 2, 6 x 3 | Decoration Object | new OBJ + textures |
| Multi-panel | stacked directory 3.6 x 2.85; lane header 3.6 x 2.2 | Decoration Objects, modular | new OBJ + textures |

Limits: Decoration Object textures are static, so each wording and each country is its own texture (the generator already does this for the totems); railway sign entries stay one row; a single MTR sign block cannot exceed 3.5 blocks, so "extra-wide" is a Decoration Object. Existing design families (navy and the four language orders, the seven national totem palettes) are reused unchanged; nothing existing is altered or renamed.

### 2.3 Plan, after approval of the previews

1. Entries for Compact and Square pictogram (generator change, no new art, count check updated). 2. One shared box-OBJ generator (the totem generator's pattern) for gantry, blade, wall panel and multi-panel, with `--check`, and a Core-jump-box placement check. 3. Sign-brush and Decoration Object screenshots as before. None of this starts before the owner accepts the previews.

## 3. Coordination

Alex's #172 carries the board fix, the delay watch and a copy of the harness from this branch; #177 (this branch) is the functional pass. Neither contains this proposal's code. Proposed split: #172 and #177 land as they are (functional validation); the ledger, slices and sign families are new branches off main after both merge, so nobody rebases around generated files (the `.mrpack` and the harness).
