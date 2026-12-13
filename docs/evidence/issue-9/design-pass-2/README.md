# Design pass 2 (owner review of PR #17)

Real client (`./gradlew runClient -Pequipment`, Xvfb + Mesa software GL, 1280×720, same FOV/lighting/daytime for every shot). Station scene: plain roof and columns, three lanes (wide, compact, premium), queue corridor, partition, floor decals, national flags.

- `before_*` = state at `7b9dcd4`; `after_*` = this pass; `pair_*` = before (top) over after (bottom).
- `r1_idle_{3,6,10}m`: standing eye height approach, **real** controller state (idle → "OPEN").
- `r2_closed_{3,6,10}m`, `r2_closed_screen_close`: **real** administrator closure through the BMS ledger (`BmsState.setOps`), not a forced client state.
- `r4_refusal_in_use_*`: the player taps the reader; the lane is really in use ("IN USE" with hourglass). The scripted player is admitted, so **no real refusal was captured**; the refusal path is covered by GameTests (`readerBroadcastsRefusalOnlyAsNotCleared` etc.), and a refusal publicly reads "not cleared" by design (privacy), so the overhead sign does not change for it.
- Not captured: emergency/fault/unlinked on the new face as screenshots (unit-tested mapping only; the earlier forced gallery scenes `e15`–`e19` still render them), a two-lane night scene, longest-translation rendering in a client (the unit test limits every public word to ≤10 characters).
- Rendered text is small at 10 blocks: the sign is one block wide by design (placement/linking contract unchanged).
