# Shader sign visibility regression (#29)

Reported by the maintainer: enabling shaders leaves sign housings visible but removes their contents across essentially all observed signs. Exact affected blocks, shader preset/version and whether vanilla signs reproduce are not yet confirmed.

## Reproduction matrix
Use the pinned Forge 1.20.1, Oculus and Embeddium versions in modpack/pack.json. Record shader pack/version, settings and OS/GPU; reproduce in a disposable world. Place vanilla signs (ordinary/glowing), MTR station signs and BorderLink overhead displays alongside Tianjin Metro advertising panels if available. Capture identical views with shaders off/on, then another compatible shader and HDR off/on independently. Record text, graphics, background, distance, lighting and logs. Do not assume all renderers share a root cause.

## Implementation gates
Trace affected text/texture draw calls, render types, depth, alpha, lightmap and buffer flushing against the pinned Oculus/Embeddium versions. Prefer narrowly scoped compatible fixes; do not globally disable depth tests or change gameplay. If upstream-only, document verified workaround and report upstream with minimal reproduction. Keep non-shader rendering intact; validate Windows/macOS where available. No claimed fix until paired in-game evidence and relevant tests pass.

Status: reproduction plan only; no runtime fix or verification yet.
