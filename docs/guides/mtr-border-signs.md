# Optional MTR border signs (static wayfinding)

`resourcepacks/borderlink-mtr-signs/` is a plain resource pack that adds **672 sign entries** (448 standard bilingual signs, 56 square pictogram-only cells, 56 compact pictogram-only cells, and 112 compact bilingual signs across 56 textures) plus **128 custom objects** (extra-wide 6m/8m/10m suspended gantries, 0.5×2 vertical hanging blades, 1×1.4 head-height pole signs, 2×1/4×2/6×3 flush wall panels, 3.6×2.85 three-row directories, and 1.2×2.2 / 3.6×2.2 modular passport-lane headers across 11 `.obj` meshes)
to Minecraft Transit Railway 4.x (`assets/mtr/mtr_custom_resources.json` `"signs"` and `"objects"`).
BorderLink itself does not depend on MTR or on this pack; live lane status stays on the BorderLink overhead sign.

Signs (32 base signs including welcome/decoration; German, Austrian, Belgian, Irish, Luxembourg passports added): passport control (+ departure / arrival), UK Border, border control, UK / French / EU / French and EU / other / all passports, international departures / arrivals, exit, platform access, scan passport.
border control, proceed to passport control, international departures / arrivals.
Each exists French-first (`_fr`), English-first with French second (`_uk`), German-first with English second (`_de`; the German is unreviewed) and Russian-first with English second (`_ru`; unreviewed by a native speaker), each with a `_flipped` variant that puts the text on the **left** of the icon for the right-hand end of a board. The icon is never mirrored, so arrows keep their direction and flags read correctly. A flipped sign needs empty slots to its left: in the first slot of a board it shows only its icon. Wayfinding signs (passport control, border control, departures, arrivals, exit, platform access) also come with `_straight`, `_left`, `_right` and `_down` arrows. Background navy #173A63; MTR draws the text itself (its own colour and font), so the off-white #F5F7FA applies to the icons only. Icons are cut from the AI-generated sheet in `assets-src/ai-icons` (supplied by the owner; distribution approved by Alex in #114, see its PROVENANCE.md); only the scan-passport icon is from the CC0 `assets-src/symbols`. Category signs refer to the fictional configured eligibility, not real law.

Install: enable `borderlink-mtr-signs` in Options → Resource Packs above MTR's pack (the BorderLink modpack ships it and enables it; otherwise copy the folder or `build/resourcepacks/borderlink-mtr-signs-<version>.zip` into `resourcepacks/`), then pick the signs in MTR's sign block.
Regenerate: `python3 scripts/mtr_signs/build_pack.py resourcepacks/borderlink-mtr-signs` (needs Pillow and CairoSVG with the cairo library).

Provenance: every icon is drawn by the script (cut from the owner-supplied AI-generated sheet in assets-src/ai-icons; provenance is in its PROVENANCE.md; maintainer distribution approval is recorded in #114). Text is lang strings, so it renders in MTR's own font.

Verification status: JSON structure and field names were checked against MTR 4.0.5's own sign list. **Loaded in a real MTR 4.0.5 client (14 December 2026, dedicated test box, `docs/evidence/pack-load-check/`):** all 318 `borderlink_*` signs appear in MTR's own sign list (the list the sign brush offers, 460 entries in total with MTR's), none is missing, and every sign's texture resolves from the resource stack. **Placed on real MTR sign blocks (14 December 2026, Core jump box, MTR 4.0.5, `docs/evidence/signs/`):** 20 representative signs on `railway_sign_6_even` boards, including the longest bilingual texts, every territory order, flags, the scan icon, all four arrow directions and flipped signs at the right-hand end. Icons are sharp and centred, and every text fits on two lines; a board shared by two long signs shrinks both texts (use a longer board). This check found that `_flipped` signs mirrored the whole icon, so `_right` arrows pointed left and flags read backwards; flipped signs now only move the text (`flipTexture: false`, tested in `MtrSignPackTest`). Signs are single-sided, as MTR's own: the back of the board is plain metal.

| Before the fix | After |
|---|---|
| ![flipped arrows mirrored](../evidence/signs/flipped_before.png) | ![flipped arrows correct](../evidence/signs/flipped_after.png) |

![closeup](../evidence/signs/closeup.png) ![longest texts](../evidence/signs/long_texts.png)

**Through MTR's own sign screen (14 December 2026, Core jump box, MTR 4.0.5, `docs/evidence/signs/brush/`):** a player holding MTR's brush right-clicks a real `railway_sign_6_even` board; the screen opens and lists the BorderLink signs with their icons and text (paged, 17 pages in total with MTR's own); six slots were picked by clicking the screen's own buttons (a territory-order passport sign, an arrow, border control, EU passports, exit and an arrival sign), the screen closed through MTR's own update packet, and the server-side board held exactly those six ids (`SignBrushShowcase`, dev-only, `./gradlew runClient -Psignbrush`; 8 of 8 checks pass). The placed board renders them correctly. MTR only opens the screen for a player holding the brush, and the click must hit the board's front or back. A scripted run: nobody pressed keys or used a mouse; the clicks go to the screen's own widgets.

NOT done: shaders, a second client watching the board, other orientations of the board, and native-speaker review of the German and French.

## Counts (kept in step with the generator)
`python3 scripts/mtr_signs/build_pack.py` regenerates the pack; the entry count is `len(signs)` in `assets/mtr/mtr_custom_resources.json` (448 at the time of writing) and the textures are the 56 files in `assets/borderlink_signs/textures/sign/`. `scripts/mtr_signs/check_counts.py` fails if this guide's headline number, the JSON and the texture count disagree.

## German text review (14 December 2026)
Reviewed by the implementation agent (not a native speaker; a native-speaker sign-off is still wanted): all 29 German strings read as correct, idiomatic German signage. Notes: *Ausreise/Einreise* correctly distinguish leaving and entering the country; *Zugang zu den Gleisen*, *Reisepass scannen*, *Halten Sie Ihren Reisepass bereit*, *Gute Reise* are standard wording; *Andere Pässe* is acceptable (*Sonstige Pässe* is the more formal alternative) and was left unchanged to preserve the existing designs. Long strings (e.g. *Passkontrolle bei der Ausreise*, 30 characters) are only judged for text fit in game, which was checked for representative signs in #117. Verdict: **provisionally approved**; **native-speaker verification is outstanding** (stays open until a German speaker signs off); representative text fit was checked in #117.

## Icon provenance
Maintainer Alex approved distribution of the owner-supplied icon sheet with the optional development packs in #114; #116 is superseded. This does not establish blanket third-party licensing or full public-release clearance. See `assets-src/ai-icons/PROVENANCE.md`.

## Russian signs (#106)

Every sign also has a Russian-first order (`_ru`, Russian then English), and three Russia signs exist in every order: `russian_passports` (the
sheet's passport with a drawn Russian flag tab), `welcome_russia` and `russian_border` (a drawn tricolour; no sheet artwork). `assets/mtr/lang/ru_ru.json`
carries the same texts as the other language files. The 318 earlier signs and their texts are unchanged.

Placed on MTR 4.0.5 sign blocks on the Core jump box: Cyrillic renders in MTR's sign font, and flipped Russian signs at the right-hand end keep their
arrows and flags the right way round.

| | |
|---|---|
| ![top](../evidence/russia/mtr_signs_top.png) | ![bottom](../evidence/russia/mtr_signs_bottom.png) |

## Seven sign size families (#182)

All seven families live inside `assets/mtr/mtr_custom_resources.json` using MTR 4.0.5's two native mechanisms (`"signs"` for brush-configured `mtr:railway_sign_*` slots and `"objects"` for 3D `mtrsteamloco:eye_candy` / MTR Decoration Objects):

| # | Family | IDs | Mechanism & dimensions |
|---|---|---|---|
| 1 | **Compact** | `borderlink_compact_<icon>` (56) + `borderlink_compact_<sign>_<fr\|uk\|de\|ru>[_flipped]` (112) | MTR `"signs"`, `small: true` (`0.375` block icon in a `0.5` cell, icon-only or bilingual text) |
| 2 | **Square pictogram** | `borderlink_icon_<icon>` (56) | MTR `"signs"`, `small: false`, `customText: ""` (`0.5 × 0.5` block icon-only cells composable in 2–7 slot groups) |
| 3 | **Standard overhead** | `borderlink_<sign>_<fr\|uk\|de\|ru>[_flipped]` (448) | MTR `"signs"`, `small: false`, bilingual `first\|second` text across 56 pictograms |
| 4 | **Extra-wide suspended gantry** | `borderlink_gantry_<6\|8\|10>_<passport\|departures\|arrivals>_<fr\|gb\|de\|ru>` (28) | MTR `"objects"` (`6×1`, `8×1`, `10×1` blocks, double-sided with brushed-steel ceiling rods) |
| 5 | **Vertical blade & pole** | `borderlink_blade_<topic>_<fr\|gb\|de\|ru>` (20) + `borderlink_pole_sign_<fr\|gb\|de\|at\|be\|ie\|lu\|ru>` (8) | MTR `"objects"` (`0.5×2` hanging perpendicular blade & `1×1.4` head-height sign on a `2.55`m post) |
| 6 | **Flush wall panels** | `borderlink_wall_2x1_<topic>_<code>` (20), `borderlink_wall_4x2_welcome_<fr..ru>` (8), `borderlink_wall_6x3_terminal_<code>` (4) | MTR `"objects"` (`2×1` directional plaques, `4×2` national welcome boards with proper national flags including Germany's tricolour, `6×3` concourse headers) |
| 7 | **Modular multi-panel** | `borderlink_directory_<concourse\|border>_<code>` (8), `borderlink_lane_<cat>_<code>` (28), `borderlink_lane_triple_<code>` (4) | MTR `"objects"` (`3.6×2.85` 3-slat stacked directory, `1.2×2.2` individual modular passport-lane headers, and `3.6×2.2` 3-lane headers) |

Regenerate or check in CI (requires only `Pillow==11.3.0`):
```sh
python3 scripts/mtr_signs/build_pack.py --check
python3 scripts/mtr_signs/check_counts.py
```
