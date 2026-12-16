# Shader rendering: sign halos and the BTA ticket barriers (#207)

The owner reported two defects with a shader configuration: speckled halos around the passport and train icons on the bilingual "Have your passport ready" sign, and black, noisy geometry on British Transport Addon (BTA) ticket barriers. Status: **the sign halos are reproduced, root-caused and fixed; the barrier defect is not reproduced and stays open.**

## 1. Sign icon halos: reproduced and fixed

### Cause

The icons in `borderlink-mtr-signs` are cut from the owner-supplied sheet by `sheet_icon()` in `scripts/mtr_signs/build_pack.py`. It takes each pixel's alpha from its distance to one background pixel. The sheet's background is not flat, so every icon texture was left with thousands of nearly transparent pixels: in `have_passport_ready.png`, 5,195 pixels at alpha 1 to 12 with near-white colour, and 1,619 more at alpha 13 to 100 with dark noise. For `international_arrivals.png` the figures are 5,238 and 1,196.

With shaders off, vanilla's cutout rendering hides the lowest alpha and blends the rest, so the noise is invisible. Complementary's entity and terrain programs treat any alpha above about 1/255 as drawn (`gbuffers_entities.glsl`: `if (alphaCheck > 0.001)`), so it draws the whole noise field, and mipmaps then smear it into the edges.

### Fix

`clean_alpha()` makes every pixel below alpha 80 fully transparent, with the icon's own off-white as its (invisible) colour so mipmaps do not pull a dark or white fringe into the edges. It is applied to new icons and, by `main()`, to the textures already committed. Applying it is idempotent. The pack is smaller as a result (the generated zip went from 884 KB to 485 KB).

Thresholds 40, 80 and 110 were compared on three textures under a worst-case renderer that draws any alpha above zero; all three are clean from 80 up.

### Evidence

Real Forge 1.20.1 client on the Core jump box (Windows, Mesa llvmpipe software OpenGL 4.3, Oculus 1.8.0, Embeddium 0.3.31, MTR 4.0.5). One scene, one camera, the same four MTR signs placed through MTR's own sign screen, shaders off or on, old pack (`main`) or new pack:

![signs: off, shaders on with the old pack, shaders on with the new pack](../evidence/shader-207/signs_off_vs_shaders_old_vs_new.png)

The middle row reproduces the report: hatched speckle boxes around the gate, passport and arrow pictograms. The bottom row is the same scene with the new pack. The remaining soft glow is Complementary's bloom, which the BorderLink modpack already turns off (`modpack/README.md`, #110); this test instance did not carry the pack's shader settings file.

Shader pack: `ComplementaryReimagined_r5.9.3.zip`, the file the modpack pins (SHA-1 `838139b54cddb56b2e83cd260d8efd960ac536d6`, verified on the box).

## 2. BTA ticket barriers: not reproduced

The same scene places `jta:british_ticket_barrier_entrance` closed, open and locked, and the exit barrier. With shaders off, with stock Complementary r5.9.3, and with the Complementary HDR fork the pack documents (`rrtt217/ComplementaryReimagined-hdr`, commit `57cfcd26b7`, archive SHA-256 `f0e84fd8fb598ee892cbfbb7f626666532cdefeba53bbdea7ec76ec3215db11f`, no HDR Mod), the barriers look the same: no black, noisy or hatched geometry.

![barriers: shaders off, stock Complementary, HDR fork](../evidence/shader-207/barriers_off_vs_shaders.png)

So the reported artefacts need something this setup lacks: a real GPU, the HDR Mod's 16-bit window, or an affected area of the owner's world. Nothing was changed for the barriers.

### Observations from BTA 1.0.0-beta.3's own model (leads, not findings)

`british_ticket_barrier_base.json` and `_entrance_open.json` contain features that a shader's shadow pass could plausibly draw differently from the main pass. None of them was shown to cause the report:

- Elements 12 to 15 are zero-thickness planes (`from.z == to.z == 3`) carrying both a north and a south face, with zero-area side faces that the BTA completion recipe maps from `#missing` to `#black` (`bta_completion.json`).
- Element 7 is a single `#missing` face at z = 17.55, far outside the block, rotated about the block corner.
- Elements 2, 4 and 5 share side planes at x = 11.5 and x = 16.5.
- `lane_control_*_arrow.png` are 800 x 800 with alpha 204 to 255 in a `cutout` model.

### To get this closed

One screenshot of an affected barrier with F3 open, shaders on, plus the instance's `latest.log` and the shader pack and version in use, would let the cause be isolated. If it is a shader-side shadow-pass issue with BTA's own geometry, the remedy is likely a per-model correction in the BTA completion recipe, which `BtaRecipe` already supports.

## What was and was not tested

- Tested: sign textures before and after, shaders off and on, in a real client (above); `scripts/mtr_signs/check_counts.py` (counts unchanged: this only alters pixels); running the sign builder twice gives the same files.
- Not tested: a real GPU, actual HDR display output, the HDR Mod, other shader packs, macOS.
