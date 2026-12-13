# National entrance totems (optional MTR objects)

`resourcepacks/borderlink-totems/` adds 14 slim totems (7 countries x welcome / border control) as MTR 4.0.5 **objects** (`assets/mtr/mtr_custom_resources.json`, `"objects"` list: `modelResource`, `textureResource`, as MTR's own teapot object). No new Java block, no BorderLink dependency on MTR. Place them with MTR's decoration tool.

- Shared master model `models/totem.obj`: 1 x 3 blocks, 0.125 block thick, centred, standing on y=0 (units: blocks). Texture 128 x 384 per totem.
- Palettes follow the overhead signs (FR #14263C, GB #131313, DE #19334F, AT #202A36, BE #192638, IE #102C29, LU #102A40), keyline frame, dark plinth band, flag, local-language heading, footer in the second language; border variants carry a passport pictogram.
- Regenerate: `python3 scripts/totems/build_pack.py resourcepacks/borderlink-totems` (Pillow, DejaVu Sans). Flags are simple geometric drawings made in the script; no external artwork or copied crests. Text is unreviewed by native speakers (FR/DE/AT/BE/IE/LU).
- Licence: not chosen (maintainers).

## Verification status (honest)
- Generated and checked as flat textures only (`docs/evidence/totems/texture-sheet-flat.png`): **this is not an in-game render**.
- **Never loaded in MTR or Minecraft.** I have not confirmed MTR's `.obj` units/scale for objects (the built-in teapot uses scale 0.15), whether it needs `scale`/`translation` fields, or whether the thin sides sample correctly. Expect to adjust `scale`/`translation` after a first in-game placement. No player-scale screenshots exist yet.
- FR is not yet individually verified in-game before the others, as the handoff asks; all seven were generated from one data table.
- Footer text is very small on GB/LU (long strings): needs a design decision.
