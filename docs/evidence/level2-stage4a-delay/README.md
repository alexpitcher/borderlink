# Stage 4a live delay test: NOT demonstrated

Command: `./gradlew --offline runClient -Ptransit -Pjcm -Pdelaytest` (real client, MTR 4.0.5, JCM 2.3.0, Forge 47.4.28).

What was observed (real client, two runs, about 10 minutes each):
- The French departures board works with no dashboard block placed (`board_running_without_dashboard.png`).
- MTR's clock offset changed 2 to 4 times per 10 s throughout, so the freshness heuristic has a live signal to use.
- No live service ever reported a deviation of 15 s or more. All live vehicles were within 5 s of schedule; the remaining rows were schedule-only. The test world has no signal block or other mechanism that holds a train, and MTR's start-up lateness did not recur.

So "Delayed + revised time, then recovery" is verified only by the JS scenario tests (`scripts/pids/test_board.js`, held train 20 s, 30 s, recovery), not on a live train. The seconds-countdown phase was not reached. The harness (`-Pdelaytest`) is kept so the live run can be repeated once a hold exists.
