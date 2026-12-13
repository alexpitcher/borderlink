# Shaders and the experimental HDR client profile (issue #29)

Evidence from the maintainer's real Windows instance, **read-only**: its five launch logs of 13 Dec 2026 and one live reading of the running game.
Nothing in the instance, its saves or its options was changed, the game was not launched, closed or driven by this work, and no server was touched.
What the logs can show is separated below from what needs a person looking at the screen. Nothing here is a performance result: no frame rate was measured.

## Environment (as logged)

| | |
|---|---|
| OS, GPU | Windows 11, NVIDIA GeForce RTX 5080 (16,303 MiB), driver 617.42, display 3840x2160 |
| Display HDR report (HDR Mod, from Windows) | SDR white 340 nit, peak 455.5 nit, minimum 0.0002 nit |
| Launcher, Java, game | Prism 11.1.1, Java 17.0.21.1, Minecraft 1.20.1, Forge 47.4.28 |
| Shader stack (default pack) | Oculus 1.20.1-1.8.0 (sha1 `984f774e...`), Embeddium 0.3.31+mc1.20.1 (sha1 `bb2fa8f3...`) |
| HDR profile (this PR pins them) | rrtt217's HDR Mod 2.5.2-1.20.1+forge, Cubes Without Borders 5.0.0+1.20.0.forge, Architectury API 9.2.14+forge. All three are the exact Modrinth files (SHA-512 match), see `modpack/profiles/hdr-experimental.json` |
| Shaderpack | Complementary Reimagined **HDR fork**, branch `hdr-clean`, commit `57cfcd26b720...` (archive sha256 `f0e84fd8...`), 436 files in the instance |

## What was run (from the logs)

| Run | Started | What was different | GL version string | Shaders | "Game took" | Server lag | GL debug errors | Flywheel |
|---|---|---|---|---|---|---|---|---|
| A | 17:07:59 | default pack, no HDR jars | 4.6.0 (Oculus: "OpenGL 4.5 detected, enabling DSA") | off: no pack selected | 62.773 s (first launch) | 2028 ms / 40 ticks | 4 | no fallback line |
| B | 17:29:19 | HDR jars added, Forge early window on | none | none | none | none | none | **crash at init** |
| C | 17:30:09 | HDR jars, `earlyWindowControl=false` | **3.2.0** | off: no pack selected | 45.316 s | 3753 ms / 75 ticks | 3 | fell back to `off` 17:33:06 |
| D | 17:45:26 | as C, `enableShaders=false` | 3.2.0 | off by setting | 43.395 s | none | 1 | no fallback line |
| E | 18:36:34 | as C; shaders turned **on** in the UI at 18:37:31 | 3.2.0 | on: `ComplementaryReimagined-HDR`, pipeline created at world join | 42.126 s | none (to 18:44) | 1 | fell back to `off` 18:38:24 |

The "Game took" column is not a like-for-like comparison: A was the first launch of the instance (caches and extraction), and the others had
the HDR jars. Do not read a speed-up or slow-down into it.

## Findings

Reproducible, with the fix or the setting that avoids it:

1. **HDR Mod + Forge early window crashes at start-up.** Run B: `IllegalStateException: HDR Mod is currently incompatible with (Neo)Forge Early Window Control! The game will crash and auto disable Early Window Control so the next launch will be successful`
   (`crash-2026-12-13_17.29.35-client.txt`). The next launch (C) had `earlyWindowControl = false` in `config/fml.toml`. A new instance with the HDR jars therefore **crashes once** unless that is set first.
   The profile file records the setting.
2. **With the HDR Mod the game's GL context reports 3.2.0** (runs C-E) instead of 4.6.0 (run A). Oculus's "OpenGL 4.5 detected, enabling DSA" line is absent in C-E. The log does not say whether Oculus loses any feature because of it.
3. **Flywheel (Create) fell back from `flywheel:indirect` to `flywheel:off`** in the two 3.2.0 runs that ran long enough to render Create content (C, 102 s after joining; E, 4.6 s after joining, 4.4 s after the shader pipeline was created). It did not happen in the 4.6.0 run (A).
   Run C had **shaders off**, so the shaderpack is not the trigger. The log does not state a reason; the context version is the candidate. Effect: Create's contraptions/kinetics are drawn without Flywheel's instancing (CPU cost; not measured).
   Needs a check on a second machine or with the HDR jars removed to confirm the cause.

Expected compatibility warnings (present with and without shaders or HDR, or explained by the pack, and none stopped the game):

4. `Mod(s) [oculus] are modifying Embeddium class ...` ("taint"): 28 lines in A, 28 in C, 27 in D, 27 in E. Present with shaders off. This is Oculus patching Embeddium by design.
5. `Id must be specified in OptionPage 'Shader Packs...'` (Embeddium option page registered by Oculus): cosmetic, as in the issue.
6. Oculus: `Failed to resolve uniform inPaleGarden / inSulfurCaves / endFlashFactor0` and `The block minecraft:stone_slab has no property with the name variant, ignoring!`. The shaderpack targets newer Minecraft biomes and blocks than 1.20.1 has; Oculus ignores those uniforms and continues. The pipeline was created and **no GLSL compile or link error appears in run E**. Whether the ignored uniforms change how anything looks was not checked.
7. `Found flag CUSTOM_IMAGES / SSBO / BLOCK_EMISSION_ATTRIBUTE / ENTITY_TRANSLUCENT` (Oculus lists pack feature flags): informational. **SSBO needs OpenGL 4.3**; see Apple Silicon below.

Not caused by shaders or HDR, seen in the same logs:

8. `OpenGL debug message: id=1280 GL_INVALID_ENUM` (severity HIGH): 4 in run A (no HDR jars, no shaders), 3 in C, 1 in D, 1 in E. Reproduced without HDR and without shaders, so not caused by either. Not attributed to a mod.
9. In run E, world opens of two older worlds failed (`Overworld settings missing`, `terralith (version 2.5.4 -> MISSING)`, missing `prebeta_trafficraft:fat_train`), then a new world loaded. That is the pack no longer shipping Terralith and Fat Train, not a rendering fault. Six of E's 13 ERROR lines are these registry messages; the rest (tag, loot-table and mixin `minVersion` errors) also appear in the other runs.

## Live reading (one moment, game paused in a world, shaders on, HDR on, 3840x2160)

Read with Windows GPU process counters and `nvidia-smi` at 18:50, six samples over 21 s, all identical:

| | |
|---|---|
| `javaw` dedicated GPU memory | **4,143 MiB** (local 3,261 MiB, shared 41 MiB) |
| `javaw` working set | 8,054 MiB (the 8 GB heap is in use) |
| Whole GPU | 7.8 GiB of 15.9 GiB in use (other programs included), utilisation 44-61% |

This is a single paused scene, not a peak, and not a comparison against shaders off. The blocks atlas alone is 1 GiB of RGBA at 16384x16384, about 1.33 GiB with its 4 mip levels, see the #28 write-up.

## What the logs cannot show: still needs a person at the machine

Please run these on the instance and tick them in the PR. Each is a one-minute check, and "pass" needs the picture, not the log.

| Check | How | Record |
|---|---|---|
| HDR actually on screen | Windows HDR on; in game, with the HDR shaderpack selected: is the sky/lamps visibly brighter than SDR? | yes/no, screenshot |
| Fullscreen keeps HDR | F11 fullscreen; screen stays HDR (not black, not SDR) | yes/no. The pre-fix failure was a black screen |
| SDR fallback | Windows HDR **off**, same instance | picture normal? any error in `latest.log`? |
| Shaders off/on, reload | Video Settings > Shader Packs: None, then the pack, then None | no crash; `Using shaderpack` / `Shaders are disabled` lines |
| Day/night | `/time set day`, `/time set night` with the pack on | any flicker, black lamps, wrong sky |
| MTR trains moving | ride and watch a train in the shaders-on world | train models/glass correct, no missing textures |
| Glass / transparency | station glass, MTR windows | no see-through-to-sky artefacts |
| Create + Flywheel | a running contraption, with and without shaders | animates, no invisible parts; note the `flywheel:off` line |
| BorderLink | gate doors, readers, display text, flags, a station board | text is readable, flags not black |
| Performance | F3 FPS, same view: shaders off, on, on+HDR; and busy-station TPS with `/spark tps` | the three numbers |
| Apple Silicon | not run | see below |

## Apple Silicon and other platforms: stated, not tested

- The HDR Mod jar bundles GLFW natives for Windows x86/x86-64, Linux x86-64 and macOS aarch64/x86-64, but **nothing was run off Windows**. The HDR path described here (OpenGL-to-DXGI interop) is Windows.
- macOS's OpenGL tops out at 4.1; the pack flags `SSBO` (4.3). Expect shader-pack features that need it to be unavailable there. **Not tested.**
- Shaders and HDR are client-side only and optional; the default pack and any server do not need them (the profile files are `server: unsupported`).

## Decisions

- **No default-pack pin changes.** Oculus 1.8.0 + Embeddium 0.3.31 produced no fault attributable to them (no compile error, no crash, only the expected warnings above).
- **HDR stays an optional, client-only profile**, pinned in `modpack/profiles/hdr-experimental.json` (Modrinth only, hash-verified) with a checker: `python3 -I modpack/profiles/hdr_profile.py --check "<instance>/minecraft"` reported OK for all three jars on the live instance.
- **The HDR shaderpack is not bundled**: Complementary License Agreement 1.7 forbids redistributing it. Its source commit and archive hash are in the profile; install by hand.
- **Follow-up if wanted:** confirm finding 3 (Flywheel falls back with the HDR jars) on a second machine; it affects Create-heavy builds for anyone running HDR.
