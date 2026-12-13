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
