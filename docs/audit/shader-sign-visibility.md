# Shader sign visibility regression (#29)

Reported by the maintainer: enabling shaders leaves sign housings visible but removes their contents across essentially all observed signs. Exact affected blocks, shader preset/version and whether vanilla signs reproduce are not yet confirmed.

## Reproduction matrix
Use the pinned Forge 1.20.1, Oculus and Embeddium versions in modpack/pack.json. Record shader pack/version, settings and OS/GPU; reproduce in a disposable world. Place vanilla signs (ordinary/glowing), MTR station signs and BorderLink overhead displays alongside Tianjin Metro advertising panels if available. Capture identical views with shaders off/on, then another compatible shader and HDR off/on independently. Record text, graphics, background, distance, lighting and logs. Do not assume all renderers share a root cause.

## Implementation gates
Trace affected text/texture draw calls, render types, depth, alpha, lightmap and buffer flushing against the pinned Oculus/Embeddium versions. Prefer narrowly scoped compatible fixes; do not globally disable depth tests or change gameplay. If upstream-only, document verified workaround and report upstream with minimal reproduction. Keep non-shader rendering intact; validate Windows/macOS where available. No claimed fix until paired in-game evidence and relevant tests pass.

## Result of the first reproduction pass (Linux, software GL)

**Not reproduced.** None of the reported symptoms appeared in the setup below. This does not show the maintainer's observations are wrong; it shows they need something this setup lacks. Nothing was changed in the runtime code.

### What was run
- Real client (not GameTests): Forge 1.20.1-47.4.28, the pinned Oculus 1.8.0 and Embeddium 0.3.31 jars, MTR 4.0.5 and the rest of the modpack instance, with the BorderLink jar built from `main` (`f09bc50`).
- Software OpenGL under Xvfb (Mesa llvmpipe, `MESA_GL_VERSION_OVERRIDE=4.3`), 1280x720. No GPU, no HDR Mod.
- Shaderpacks: Complementary Reimagined r5.10.1 (stock, not the HDR fork) and BSL v10.1.9. The log line `Using shaderpack: ...` confirms each loaded, and both visibly change sky, lighting and shadows against the shaders-off run.
- Scene (flat stone, fixed camera, daylight): a `gate_door`, a `gate_reader` (out of service: no lane), two `flag_pole`s, a `checkpoint_display` (overhead sign) and a `passport_kiosk`. Same scene and camera for each run.

### What was seen (evidence in `docs/evidence/shader-59/`)
| Renderer | Shaders off | Complementary on | BSL on |
|---|---|---|---|
| Overhead sign (`checkpoint_display`) text, tile, pictogram | drawn | drawn | drawn |
| Passport kiosk screen text and icon | drawn | drawn | drawn |
| Flag cloth | drawn, silhouette changes between frames 1 s apart | drawn, silhouette changes between frames 1 s apart | drawn (one frame only) |
| Gate door leaves (closed) | drawn | drawn | not inspected |

Files: `signs_kiosk_off_over_cr.jpg` (top off, bottom Complementary), `signs_kiosk_bsl.jpg`, `flag_series_off_over_cr.jpg` (four frames, 1 s apart; top off, bottom Complementary), `gate_flags_kiosk_off.jpg`, `gate_flags_kiosk_cr.jpg`.
The flag animation check is by eye on four frames per run, plus a pixel-difference count in the flag area that is not a clean measurement (clouds and sky also move). It shows the cloth moving with shaders on; it does not measure the wave.

### What was NOT tested (so cannot be ruled out)
- **The maintainer's stack:** Complementary Reimagined **HDR fork** plus HDR Mod, which makes the GL context report 3.2.0 (see `hdr-shader-matrix-29.md`), on a real NVIDIA GPU. The most likely missing ingredient.
- **Door opening and closing.** Not captured. In the first scene the reader had no lane, so the leaves only ever stood closed. A second attempt built a real lane with the e-gate assembly item and bound it to the example checkpoint (`gate info`: `lane=ok`, phase IDLE), and with shaders off a tap did get as far as the screens reading "Entry permitted" and the LED turning green, but the frames did not show the leaves moving, and later repeats of the scripted run did not place the lane again (placement by simulated right-click was unreliable under Xvfb). No door-transition evidence is committed. "Leaves disappear rather than animating open" is therefore untested.
- Vanilla signs and MTR signs (the vanilla sign placed in the scene was not in a captured frame), distance and angle sweeps, chunk-border and relog cases, resource reload.
- Any other shaderpack, and macOS.

### Code read (no change made; these are leads, not findings)
- **Door leaves snap instead of animating in one case.** `BlockEntityGateDoor.progress` jumps straight to the end position when the door has not been rendered for more than 40 game ticks (`now - lastNow > 40`). A door that changes phase while it is out of view, or while the chunk/block-entity renderer is not drawing it, appears already open or closed with no animation. This is intended ("do not replay a stale animation") and happens with shaders off too, so it may explain "leaves vanish instead of animating" without any shader involvement. Not confirmed against the report.
- **Leaves are drawn only by the block entity renderer** (`RenderGateDoor`), into the translucent cull block sheet via `ModelBlockRenderer.renderModel`; the block's own model carries no leaves. If that renderer is skipped for a frame, the leaves are absent while collision and server state stay intact. `RenderGateDoor` does not override `getRenderBoundingBox`, so the default one-block box applies.
- **Sign contents sit a hair above the housing.** `RenderCheckpointDisplay` offsets its plane by 0.0006 blocks and layers panel, tile and text by 0.0 / 0.1 / 1.0 model units, all in `RenderType.text`. At distance, depth precision can swallow offsets this small, and shader packs can change the depth range. This is a hypothesis about a possible cause of "housing visible, content missing"; it was not reproduced at the distances used here (about 3 m) and was not tested farther out.
- **Flag cloth animation clock** is `level.getGameTime() + partialTick` and is drawn with `entityCutoutNoCull`; a frozen game-time (for example a paused singleplayer game) would freeze it with shaders on or off.

## Next steps (need the maintainer's setup or a real lane)
1. Repeat with the HDR fork and HDR Mod on a real GPU, or send the instance's `latest.log` and a screenshot of one affected sign with F3 open, shaders on and off.
2. Build a real lane in the scene (checkpoint builder) and capture the door through open and close with shaders off/on, including turning away while it moves.
3. Distance sweep (2, 8, 20, 40 blocks) for the overhead sign with shaders on.

Status: first reproduction pass done, not reproduced; no runtime fix; the issue stays open.

## Second pass: maintainer's stack on Windows (14 Dec 2026)

This pass supersedes the "next steps" above. It ran on the maintainer's machine with a disposable copy of the instance and a new flat world; the real instance was only read.

### Stack and method
- Windows 11, RTX 5080 (NVIDIA 617.42), Forge 1.20.1-47.4.28, Oculus 1.8.0, Embeddium 0.3.31, HDR Mod 2.5.2 (the GL context reports 3.2.0), ComplementaryReimagined-HDR fork, MTR 4.0.5, 3840x2160.
- A throwaway harness mod drove commands, camera and screenshots. Door phases were set with `setblock` on a standalone `gate_booth` (16-tick duration), not by a real authorised passage. A slow server was simulated by sleeping each server tick.
- Builds: the maintainer's installed jar (dated before PR #70), an older checkout (`405fae0`), and `main` (`f60629c`) merged into this branch, before and after the fix.
- Screenshots are framebuffer captures, taken before HDR display output. The test display reported different HDR levels from the maintainer's log.

### Maintainer's log
The latest log shows the RTX 5080, GL 3.2.0, HDR Mod's 16-bit window and `Using shaderpack: ComplementaryReimagined-HDR`, later followed by `Shaders are disabled because enableShaders is set to false in iris.properties`. It has no BorderLink rendering errors. The screenshots present in the instance were all taken with shaders off.

### 1. Sign contents missing: not reproduced, nothing changed
Overhead sign text, tile and pictogram were drawn at 3, 10 and 30 blocks with shaders off, the HDR fork, stock Complementary Reimagined r5.9.3, and the HDR fork without HDR Mod and with these Embeddium performance options off: block face culling, compact vertex format, translucent face sorting, entity culling, fog occlusion, deferred chunk updates, animate-only-visible textures. With shaders on, the older checkout also drew it at 50 and 60 blocks, at night, in a roofed room, behind glass and at a steep angle. The depth-offset lead in `RenderCheckpointDisplay` therefore remains unproven.

### 2. Gate leaves vanishing or not animating: two BorderLink causes, neither shader-related
- **Leaves nearly invisible (installed jar):** closed `gate_booth` leaves showed only hinges and an edge bar, with shaders off and on. PR #70, already on `main`, fixes this. Workaround: update the jar.
- **Animation cut short:** the leaf animation used the level's game time. The server overwrites the client's value every 20 server ticks, so below 20 TPS it jumps backwards, and `BlockEntityGateDoor.progress` treats that as a stale animation and jumps to the end.

| Simulated server tick delay | Backward jump seen | Openings cut before | after |
|---|---|---|---|
| none | none | 0/6 | 0/6 |
| 57 ms (about 17.5 TPS) | 3 ticks | 7/12 | 0/12 |
| 100 ms (about 10 TPS) | 20 ticks | 2/6 | 0/6 |
| 200 ms (about 5 TPS) | 60 ticks | 1/6 | 0/6 |

"Cut" means fewer than 10 intermediate frames were probed, out of about 13. Whether the maintainer's server runs below 20 TPS has not been measured.

### 3. Flags freezing or stuttering
The wave used the same server-overwritten clock, so the same backward jumps replay or stall it. This follows from the measured jumps and the wave formula; a flag rewinding was not captured before and after. Flags did wave with shaders off and on in a lag-free run.

### Fix
`AnimationClock` counts client ticks (stopping while paused) and drives the leaves and flag cloth. Gate access and collision are unchanged, as is the 40-tick unseen snap. `AnimationClockTest` covers the clock and checks that neither renderer reads game time.

`BlockEntityGateReader`'s passport animation also reads game time. It was not reported or changed; it is a possible follow-up.

### Checks
- `gradlew build runGameTestServer`: build successful, 201 required GameTests passed, `AnimationClockTest` 2/2.

### Evidence (`docs/evidence/shader-59/windows/`)
`signs_fork_off_on_3_10_30_f3.jpg`, `signs_30_blocks_zoom.jpg`, `signs_stock_and_no_hdr.jpg`, `booth_door_installed_jar_off_on.jpg`, `booth_door_fixed_off_on.jpg`, `booth_door_fixed_turned_away.jpg`, `flags_frames_off_on.jpg` (older checkout). The door images have no F3 overlay.

### Not tested
- A real dedicated server or the maintainer's server, and a real authorised passage.
- Actual HDR display output.
- Embeddium options other than those listed, and option combinations one at a time.
- Relog, resource reload, chunk edges; linked-country signs with flags or categories; MTR signs; the gate reader screen; wide, compact and premium gates; macOS.

Status: clock fix for the door animation and flags; sign contents still not reproduced. To pursue the sign symptom, a shaders-on screenshot with F3 open of an affected sign is needed.

### Follow-up: symptoms reported with shaders off too
The overhead sign is one-sided: seen from behind it is a plain black panel. In a test world, with shaders off and after reloading the world, the front drew its contents and the back of the same sign was blank (`windows/sign_front_and_back.jpg`). Similar black panels appear in the maintainer's screenshots, behind signs that draw correctly. Not yet confirmed that these are the panels the report means.

### Correction after reading the server logs (14 Dec)
The maintainer reports that in the screenshot session flags did not move and gate leaves disappeared instead of moving, with shaders off, while collision stayed correct; signs were only right with shaders off. These are the reports of record.

The server logged no tick-lag warnings from 20:20 to 21:25 on 13 Dec, covering the screenshots, and both dimensions' clocks advance normally now. So the slow-server mechanism above is a real defect but is **not shown to explain these reports**. The blank-back explanation for signs does not match them either. Client and server jars are identical now (the server's file is timestamped after the screenshots). None of the three reports is explained yet.

## Cause found for flags and gate leaves (14 Dec)
The screenshot session ran in an old world, not the one queried above. Its saved game time is **3,462,046,740** ticks. The released jar computes `(float) level.getGameTime() + partialTick`, and at that size a `float` changes only every 256 ticks (about 13 s). So flags held one pose, and leaves jumped from closed to open in a single step. Collision is server-side and was unaffected. Shaders play no part.

Reproduced in a test world with its game time set to that value, shaders off, with the maintainer's exact jar, then repeated with this branch:

| | Released jar | This branch |
|---|---|---|
| Leaf progress on each tick of 3 openings (~19 ticks probed) | 0.00 throughout | 0.00 to 1.00 over 16 ticks |
| Flag, 6 frames 3 ticks apart | identical pose | waves |

Evidence: `windows/aged_world_flags_released_vs_fixed.jpg`. `AnimationClock` no longer uses game time, which fixes both. The passport animation in `BlockEntityGateReader` subtracts two `long` values before converting, so it is not affected.

**Signs missing with shaders on: still not reproduced**, including at this game time.

## Cause found for the missing sign contents: MTR signs, not BorderLink (14 Dec)
The maintainer clarified that the affected signs are MTR's. This supersedes the earlier "not reproduced" results, which looked at BorderLink's signs.

**Repro:** MTR 4.0.5 railway signs, an arrival board and a platform-door route strip, in a temporary local copy of the affected station, with Oculus 1.8.0 and Embeddium 0.3.31. With shaders off all draw their contents. With shaders on, signs are blank white, the board is blank black and the route strip is gone.

| Change | Result with shaders on |
|---|---|
| Complementary HDR fork | missing |
| Stock Complementary Reimagined r5.9.3 | missing |
| HDR Mod and BorderLink both removed | missing |
| Pack's beacon-beam program patched to remove its glow | missing |
| MTR `disableShadowsForShaders: true` (`config/mtr.json`), unmodified HDR fork | **drawn** |

**Workaround:** close the game, set `"disableShadowsForShaders": true` under `client` in `config/mtr.json`. This is upstream MTR behaviour; BorderLink has no change to make. The setting's effect on shadows cast by MTR objects was not checked, and the mechanism inside MTR was not traced. World screenshots are not committed.

## White signs blown out with shaders (14 December 2026)
**Cause:** Complementary's bloom. Not BorderLink, and not the HDR fork: it happens with stock Complementary Reimagined r5.9.3.

Tested on Windows 11, RTX 5080, Forge 47.4.28, Oculus 1.8.0, Embeddium 0.3.31, HDR Mod 2.5.2, 3840x2160, in a throwaway copy of the area with an RATP-icon
Tianjin Metro wall sign, at time 12000:

| Setting | Sign icons |
|---|---|
| Bloom on, strength 0.12 (default) | washed out, glare around the sign |
| Bloom strength 0.027 (lowest) | still washed out |
| `BLOOM_ENABLED=-1` | full colour, close to shaders off |
| Shaders off | full colour |

BorderLink's overhead sign and passport kiosk looked the same with bloom on, bloom off and shaders off, so their rendering is unchanged. The modpack now
ships the bloom setting. Cost: lamps lose their glow.

Not tested: the HDR fork in this scene, HDR Mod off, and a close view of a vanilla glowing sign. The comparison used screenshots, not the raw HDR values, and
was not judged on the HDR display by eye.
