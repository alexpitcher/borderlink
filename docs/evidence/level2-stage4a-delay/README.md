# Stage 4a live delay test (real client, MTR 4.0.5, JCM 2.3.0, Forge 47.4.28)

Command: `./gradlew --offline runClient -Ptransit -Pjcm -Pdelaytest` (the existing dev world and the existing test line; harness `TransitShowcase.delayTest`).

## How the delay was created (genuine MTR simulation, nothing injected)
The harness picks a vehicle that is standing at a stop before the Paris platform and puts it into MTR's own manual-driving hold
(`Vehicle.manualCooldown`, the state a driver handover leaves a train in; MTR keeps a manually held train stationary until the
cooldown, here 60 s, runs out). It is set by reflection **in the dev harness only**. Nothing is written to any board, rail, depot or
timetable, no production code path changes train behaviour, and the hold ends by itself. The boards read MTR's own arrival prediction.

## What the log shows (`dl.log`, `timeline.md`)
One service followed for about 90 s, sampled from MTR's own arrivals response:
- **Scheduled time stays fixed**: `scheduled` is 1797620002249 ms in every sample (`timeline.md`); the board's scheduled column stays 18:53.
- **Expected time changes automatically**: expected minus scheduled grows 15.6 s, 21.6 s, 27.6 s ... 60 s as the held train misses its slot,
  then settles at about 58 to 60 s once the train is moving.
- **Delayed appears above the threshold**: with the default 15 s threshold the French board shows `+30 s` (amber) beside the unchanged
  scheduled time (`dl_1_delayed_fra_1.png`); the British board shows `+1 min` for the same service (`dl_1_delayed_gbr_0.png`).
- **All associated displays update**: the French and British boards (two separate blocks, two themes) both show the delayed rows without any
  action; the two following services carry the same propagated deviation (57 s), which the client cache confirms.
- Seconds countdown phase (`dl_4_seconds_fra_*.png`) uses the server option `{"secs": true}`.

## What was NOT demonstrated live
- **Recovery of the same service to schedule.** A train that was held leaves late and stays about 58 s late until it departs. The services after it
  were later back on schedule (the last service in `timeline.md`, deviation +0.4 s, and board shots `dl_3_recovered_*`), but that is a different
  service, not the delayed one returning to schedule. Recovery of the same service (20 s, 30 s, 2 s) is covered only by the JS scenario test
  (`node scripts/pids/test_board.js`).
- The run reports one harness failure (`FAIL: step 'MTR revises the prediction again ... timed out'`) because the prediction settled rather than moving again.
- Dedicated server and multi-client were not tested.

## Product bug found by this test
A train held at the platform past the threshold said "Departing" instead of Delayed. Fixed in `board.js` `classify` (a delayed record is no longer
overridden by boarding/departing) and covered in `test_board.js` ("a train held at the platform past the threshold keeps saying Delayed").
