# Level 2 feasibility spikes (real client, JCM 2.3.0, MTR 4.0.5, Forge 1.20.1)

Run: `cp -r docs/evidence/level2-spikes/pack run/resourcepacks/borderlink-spike` then
`LIBGL_ALWAYS_SOFTWARE=1 xvfb-run ./gradlew runClient -Ptransit -Pjcm -Pspike` (the existing transit dev world, not extended; the harness is `TransitShowcase.spike()`). Software rendering under Xvfb, so timings are an upper bound for a GPU but not a measurement of one. Date of run: 2026-12-15.

| # | Question | Result (measured) |
|---|---|---|
| 1 | Can BorderLink write a value that a JCM PIDS script reads, and the script write one back? | **Yes.** `ANTEGlobalRegisterJS` written from the client side read as `42:7:1700000000` by the PIDS script (`spike.pids.saw`), which also wrote a frame counter back (587 frames in ~20 s). Reached through `Packages.com.lx862...ANTEGlobalRegisterJS` in the PIDS script. |
| 1b | Same from an eye-candy (Decoration Object) script? | **Yes** (`GlobalRegister`/`Packages` path; value seen). |
| 2 | Can an eye-candy script draw a large board? | **Yes.** `GraphicsTexture(600, 240)` drawn with `java.awt.Graphics2D`, shown on a 10 x 4 block quad (`eye-candy-10x4-texture.png`). Font: a TTF shipped in the pack loads with `Resources.readFont(Resources.id(...))` (path must be lower-case). Draw plus `upload()` of the whole 600x240 texture averaged **5.5 to 6.1 ms** (20 uploads, software GL). A model must be uploaded through `DynamicModelHolder.uploadLater`, not `ModelManager.upload` (render runs off-thread; the latter throws). |
| 3 | Can BorderLink's server ask MTR for more than 10 arrivals per platform? | **Yes.** `Init.sendMessageC2S("arrivals", ..., new ArrivalsRequest(ids, 40, -1), ...)` from the server thread returned **40 per platform** for all three platforms. |
| 3b | Can a script read MTR's client arrivals cache? | **Yes.** `ArrivalsCacheClient.INSTANCE.requestArrivals(ids)` from the eye-candy script returned 10 rows for the chosen platform (the client cache keeps MTR's 10 per platform). |
| 4 | Station / platform selection UI for a Decoration Object | **Partly.** The object script config (`objectScripts[].customConfig.entries`, types `STRING`, `INTEGER`, `DOUBLE`, `BOOLEAN`) parses and the script reads `entity.getCustomConfig(key, default)`. Without edits the default argument is returned (the value `defaultValue` in the JSON is for the edit screen). **Not verified:** editing the values in the in-game screen and seeing them reach the script (manual client check, listed as outstanding). |
| 5 | Multi-client, restart, dimension change | **Not tested** (needs a dedicated server; stated manual check). |

Format facts learned (needed for the pack, not in any docs read): in `assets/mtr/mtr_custom_resources.json`, `objects[]` entries take `scriptId` and `isScriptControlled`; scripts are declared in a root `objectScripts[]` array (`id`, `scriptFiles` plus `scriptLocations`/`script_files` accepted, `customConfig`). With `scriptFiles` alone the script was not registered; adding `scriptLocations` made it load, so the pack carries both until the exact key is confirmed.
