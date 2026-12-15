# PIDS ledger evidence (PR for #82, Level 1)

Everything here was produced with MTR 4.0.5 / JCM 2.3.0 on Forge 1.20.1, dev client under Xvfb + llvmpipe, `-Ptransit -Pschedule -Pregen`
(`TransitShowcase`, one depot, one siding, two routes). **Not tested on a dedicated server.**

| File | What it is |
|---|---|
| `regen-realtime-probe.txt` | 3300 rows: 110 polls of `ArrivalsRequest(ids, 10, -1)` (the request JCM's client cache makes), ~5 s apart |
| `events.txt` | the two events injected during that run: depot regeneration before poll 35, "real-time depot" switch before poll 70 |
| `regen-realtime-replay.txt` | output of `node scripts/pids/replay_probe.js regen-realtime-probe.txt <poll35 now> <poll70 now>` (the real `board.js` ledger) |
| `stack-12-rows-phase-a.png`, `stack-12-rows-phase-b-expected-time.png` | **simulated** (Pillow, repo font, mock of the JCM API) four-slice 12-row stack, two 4 s phases of the same page: identical row geometry across slices, stripes continue, "Erw. HH:MM" alternates with the delayed status. Not an in-game screenshot |

## What the replay shows

* Whole run: 110 polls, 36 distinct services, **scheduled time drift 0 ms, 0 row-order violations**.
* **Depot regeneration (poll 35):** MTR drops all live vehicles; every row becomes schedule-only (`rt` 6 -> 0) and the timetable is recomputed.
  22 of 26 `(platform, route, departureIndex)` keys survived, but `departureIndex` was renumbered on the survivors (max key shift 1200 s) and 5 of 26
  future services moved or disappeared (21 were present again within 5 s). The ledger treats those as new services: 4 rows replaced, none reported as
  Departed (they were never live, so nothing is claimed). MTR has no persistent service id, so a regeneration cannot be hidden; the board follows the new timetable.
* **"Real-time depot" switch (poll 70):** the 26 listed services kept identical scheduled times (max shift 0 s). **Caveat:** I did not independently confirm
  that MTR applied the change (the depot was re-sent through an `UpdateDataRequest` and regenerated, and the feed stayed schedule-only afterwards), so this
  shows only that nothing moved, not that real-time mode was exercised. Treat real-time depots as untested in game.
* **Departed:** shown in 21 polls (the 15 s hold after each of the real-time services that vanished at its departure with a live feed). In the schedule-only
  stretch after regeneration it was never shown, as designed.

## Not tested live

* **Delayed rows on a physical board:** no service exceeded 60 s here (healthy line), so "Delayed" and the "Exp" alternation are covered by unit tests
  and the 124-136 s rows captured earlier (`docs/evidence/transit-boards/`), not by a live board.
* **Multiple sidings:** not tested; the harness has one siding and a second needs a connected track (no further world construction was allowed).
* **Chunk reload:** the ledger lives in the JS block state, so a reload recreates it; unit-tested (a fresh ledger fed the same rows gives the same order and
  scheduled times) but not exercised in a running client.
* **Real stacked displays in game** (the slices above are a simulation); JCM's custom-message UI for `k/n` is untested.
