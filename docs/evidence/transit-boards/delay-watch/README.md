# Delay watch on live MTR data (15 December 2026)

`./gradlew runClient -Ptransit -Pjcm -Pdelay` (real client, MTR 4.0.5, JCM 2.3.0, `borderlink-pids`, shaders off, Core jump box). It places the Paris arrivals and departures boards, deploys MTR's own trains, and waits up to 8000 ticks for a live row on the Paris platform with `realtime` and more than 90 s of deviation, then photographs the boards. Nothing is injected.

**Result: no such row appeared.** In the 6.7 minutes watched, every live row had deviation 0 or 1 s (`live-rows.txt`), so the watch timed out. The screenshots show the boards with live, on-time data (arrivals "11:28 Berlin Central 11 min"). A delayed row has therefore **not** been seen on screen.

What does back the delay path:
- Units: JCM's `ArrivalWrapper.deviation()` returns `ArrivalResponse.getDeviation()` unchanged, in milliseconds (read from the JCM jar); `board.js` and the harness both treat it so.
- Real rows with real deviation: an earlier run on the same railway logged four live rows with 124-136 s (`../arrivals-log-excerpt.txt`). `scripts/pids/test_board.js` replays those values and requires "delayed, +2 min".
- The delayed layout renders in the 360 unit renders.
