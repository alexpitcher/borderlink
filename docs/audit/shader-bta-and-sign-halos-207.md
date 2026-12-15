# Shader / HDR rendering audit: BTA ticket barriers & passport sign icons (#207)

Root-cause findings from code, model, texture, and shader-source inspection against the pinned modpack stack (`Oculus 1.8.0`, `Embeddium 0.3.31`, `BTA 1.0.0-beta.3`, `MTR 4.0.5`, and `ComplementaryReimagined-HDR` commit `57cfcd26b7`).

## 1. Passport & train sign icon halos (`Have your passport ready / Préparez votre passeport`)

### Confirmed cause in `scripts/mtr_signs/build_pack.py`
`sheet_icon()` extracts icons from `assets-src/ai-icons/sheet.png` by comparing against a single corner pixel `(5, 5)` and un-mixing RGB:

```python
diff = a - bg; alpha = np.clip(np.abs(diff).max(2) / 120.0, 0, 1)
rgb = np.clip(bg + diff / np.maximum(alpha, 0.05)[..., None], 0, 255)
rgb[alpha < 0.05] = 255
```

Because `assets-src/ai-icons/sheet.png` has subtle AI background diffusion/noise around each icon (`1..35` RGB units from `(5, 5)`), the generated `128×128` PNGs contain thousands of non-zero low-alpha pixels with bright white or amplified noise RGB:

| Texture (`resourcepacks/borderlink-mtr-signs`) | `alpha = 1..12` (set to bright white `RGB ~224–239`) | `alpha = 13..26` | `alpha = 27..100` | `alpha > 200` (actual icon) |
|---|---:|---:|---:|---:|
| `have_passport_ready.png` (`passport` cell) | **5,195 px** | 1,113 px | 506 px | 3,318 px |
| `international_arrivals.png` (`train` cell) | **5,238 px** | 774 px | 422 px | 4,704 px |

- **Why shaders off hides most of it:** Vanilla `rendertype_entity_cutout` discards `alpha < 0.1` (`alpha < 26/255`), hiding all `6,308` pixels in `alpha = 1..25` and blending only `alpha >= 26`.
- **Why `ComplementaryReimagined-HDR` exposes speckled white/blue halos:** `shaders/program/gbuffers_entities.glsl` guards lighting/writes with `if (alphaCheck > 0.001)` (`alpha >= 1/255`), writing all `5,195` bright-white `alpha = 1..12` pixels and `1,619` dark/blue `alpha = 13..100` pixels into the G-buffer around the passport and train icons.
- **Fix for next step:** Threshold background noise cleanly in `sheet_icon()` (e.g. `alpha = np.clip((dist - 28.0) / 92.0, 0, 1)`, zeroing `alpha = 0` and `(0, 0, 0, 0)` wherever `alpha < 0.15` so transparent pixels are strictly `RGBA = (0, 0, 0, 0)` across all mip levels) or render crisp vector pictograms from `assets-src/symbols/source-svg`, then regenerate `resourcepacks/borderlink-mtr-signs`.

## 2. BTA `British Ticket Barrier (Entrance)` (`jta:british_ticket_barrier_entrance`)

### Model & texture findings in `BTA-forge-1.0.0-beta.3+1.20.1.jar` + `bta_completion.json`
`BritishTicketBarrier` (`extends org.mtr.mod.block.BlockTicketBarrier`, no `BlockEntityRenderer`) uses `assets/jta/models/block/british_ticket_barrier_base.json` (`"render_type": "cutout"`, 16 elements):

1. **Zero-thickness double-sided gate paddle planes (`elements[12..15]`):**
   - `from: [6, 1, 3], to: [11, 21, 3]` and `[0.5, 1, 3]..[5.5, 21, 3]` (`z = 3.0 .. 3.0`, thickness `0.0`) carry both `north` and `south` `#5` (`jta:block/barrier`) faces on the exact same plane, plus degenerate zero-area `east`/`west`/`up`/`down` faces (`uv` width/height `0`) that `bta_completion.json` patched from `#missing` to `#black` (`jta:block/gray_plastic`, a `1×1` texture). Under shadow-mapped shaders (`ComplementaryReimagined-HDR`), opposite-normal faces at `0.0` separation self-shadow in the shadow map (hatched/noisy black shadow acne across the gate panels).
2. **Coplanar side planes on top bevels (`elements[2, 4, 5]`):**
   - `el[2]` (`from: [11.5, 16, -14.1], to: [16.5, 18, 13.9]`), `el[4]` (`x = 11.5..16.5`, `+45°` X-rotation), and `el[5]` (`x = 11.5..16.5`, `-45°` X-rotation) all place `west` faces at `x = 11.500` and `east` faces at `x = 16.500` (which also overlaps `0.5` units into adjacent barriers), causing coplanar depth/shadow z-fighting along the top bevels and sides.
3. **Semi-transparent lane-control arrow textures (`minA = 204` on `cutout`):**
   - `lane_control_cross_green_arrow.png` and `lane_control_cross_red_arrow.png` (`800×800`) have `alpha = 204..255`, while `contactless.png` (`400×200`) limits atlas mip levels.

### Next implementation step
- Fix `Shader207Probe.java` UTF-8 no-BOM write on `jump.core`, capture paired `Shaders off` vs `ComplementaryReimagined-HDR` screenshots of `jta:british_ticket_barrier_entrance` and `sign.borderlink.have_passport_ready_uk`, separate the zero-thickness gate paddle planes (`z = 2.95..3.05`), drop degenerate zero-area `#missing` faces instead of mapping them to `#black`, inset coplanar bevel X-faces by `0.05` in `BtaRecipe` / `borderlink-bta-fixes`, and regenerate clean `alpha == 0` sign icons.
