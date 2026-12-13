# Staffed passport booth: evidence (issue #61)

Real-client frames from the dev-only `BoothShowcase` (`./gradlew runClient -Pbooth`, gametest source set, never shipped). The world is a
flat creative world; the booths are built with the **real** Checkpoint Builder prefab (two of them, side by side); the client player is the
passenger; the lane is the real one. The inspection is slowed to ~13 s for capture only; frames are taken when the officer's own
animation reaches the named moment (the pose is read from the same `Choreography` the renderer uses).

| Frame | What it shows |
|---|---|
| `booth_01_overview_idle` / `booth_01b_front_straight_on` / `booth_02_officer_idle_closeup` | the booth: steel-and-glass cabin, frosted lower panels, clear glass above, flat roof, black "Passport control" sign band, glazed counter, stop line, a second booth in the row |
| `booth_03…04` | the booth from the side and the passenger's own view |
| `booth_05_handover_passport_in_flight` | the passport (a cosmetic copy) crossing the counter |
| `booth_06_inspecting_open_passport` | the officer reading the open passport |
| `booth_07_stamp_raised` / `booth_08_stamp_approved` | the stamp raised, then landed (approved) |
| `booth_09_passport_handed_back` | the passport on its way back |
| `booth_10_barrier_open_after_the_return` | the barrier lifts only after the passport is back |
| `booth_11_stamp_refused` / `booth_12_refused_entry_reopens` | a passport revoked at the desk: stamped refused, then the entrance reopens |
| `booth_13_unstaffed_display` / `booth_15_officer_back_at_the_post` | the officer removed: the booth reads "No officer" and is out of service; a replacement arrives and it reopens |

## How it was run
A Windows Server 2025 VM with no GPU: JDK 17.0.21 (Temurin), Mesa llvmpipe software OpenGL 4.3, Minecraft 1.20.1, Forge 47.4.28.

| Check | Result |
|---|---|
| `./gradlew test` | exit 0 (all unit tests, including `StaffedBoothFlowTest`, `ChoreographyTest`, the staffed fuzz, `CheckpointPlanTest`, `AssetValidationTest`) |
| `./gradlew runGameTestServer` | **All 219 required tests passed** (includes `BoothGameTests` and the staffed `PrefabGameTests`) |
| `./gradlew runClient -Pbooth` | ran to the end, 16 frames |

## Not verified
* **Shader packs** (issue #59): not run with or without a shader pack. The booth uses ordinary block models, translucent glass and an entity renderer; no shader-specific path was exercised. Needs a human check on a machine with a real GPU.
* **Real multiplayer**: no second client or dedicated server. Two-passenger behaviour is covered by a GameTest (a second player cannot join or disturb an inspection), not by two real clients.
* **Audio**: the VM has no sound device, so the page-turn and stamp sounds were not heard.
* The glass guard rail along the queue hides the counter from some low camera angles; that is the lane's existing side wall.
* The lane still uses the e-gate door housings (the compact style) at its two ends; replacing them with airport-style barrier models is not done here.
