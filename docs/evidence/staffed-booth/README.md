# Staffed passport booth: evidence (issue #61)

Real-client frames from the dev-only `BoothShowcase` (`./gradlew runClient -Pbooth`, gametest source set, never shipped). The world is a
flat creative world; the booths are built with the **real** Checkpoint Builder prefab (two of them, side by side); the client player is the
passenger; the lane is the real one. The inspection is slowed to ~13 s for capture only; frames are taken when the officer's own
animation reaches the named moment (the pose is read from the same `Choreography` the renderer uses).

| Frame | What it shows |
|---|---|
| `booth_01_overview_idle` / `booth_01b_front_straight_on` / `booth_02_officer_idle_closeup` | a left and a right booth: solid lower walls, framed frosted glazing, corner columns, the live sign band (lane number, "Passport control", the open arrow over the gate), the gate under the same band and roof, the floor marks |
| `booth_03_booth_from_the_side` | the booth from the lane's side |
| `booth_03b_night` / `booth_03c_night_closeup` / `booth_03d_night_ceiling_lights` | at night: the lit sign, status lines and the cabin's recessed downlights |
| `booth_03e_officer_watches_you_approach` | the officer turns to look at someone walking up to the window |
| `booth_04_passenger_view_before_presenting` | the passenger's own view of the handover point: the framed opening and the lit tray |
| `booth_05…09` | the passport (a cosmetic copy) handed over, read, stamped and handed back: the sign shows "processing", the gate's lights pulse amber, then turn green with the approving stamp |
| `booth_10_gate_opens_after_the_return` / `booth_10b_exit_open` | the gate beside the booth opens only after the return; then the exit |
| `booth_11_stamp_refused` / `booth_12_refused_gate_stays_shut` | a passport revoked at the desk: stamped refused, the gate's lights turn red, the gate stays shut |
| `booth_13_unstaffed_display` / `booth_14_unstaffed_overview` / `booth_15_officer_back_at_the_post` | the officer removed: the sign shows closed; a replacement arrives and it reopens |
| `booth_16_admin_settings` | an administrator's empty-hand click on the desk: the gate's setup screen with the booth section |

## How it was run
A Windows Server 2025 VM with no GPU: JDK 17.0.21 (Temurin), Mesa llvmpipe software OpenGL 4.3, Minecraft 1.20.1, Forge 47.4.28.

| Check | Result |
|---|---|
| `./gradlew test` | exit 0 (all unit tests, including `StaffedBoothFlowTest`, `ChoreographyTest`, the staffed fuzz, `CheckpointPlanTest`, `AssetValidationTest`) |
| `./gradlew runGameTestServer` | **All 223 required tests passed** (includes `BoothGameTests` and the staffed `PrefabGameTests`) |
| `./gradlew runClient -Pbooth` | ran to the end, 22 frames |

## Not verified
* **Shader packs** (issue #59): not run with or without a shader pack. The booth uses ordinary block models, translucent glass and an entity renderer; no shader-specific path was exercised. Needs a human check on a machine with a real GPU.
* **Real multiplayer**: no second client or dedicated server. Two-passenger behaviour is covered by a GameTest (a second player cannot join or disturb an inspection), not by two real clients.
* **Audio**: the VM has no sound device, so the page-turn and stamp sounds were not heard.
* Emissive parts use Forge's per-face light override; how a shader pack treats them (bloom) has not been seen.
