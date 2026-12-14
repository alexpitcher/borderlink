# Optional MTR border signs (static wayfinding)

`resourcepacks/borderlink-mtr-signs/` is a plain resource pack that adds **318 sign entries** (29 base signs; six of them - passport control, border control, international departures, international arrivals, exit, platform access - also with straight/left/right/down arrows = 53 textures; each texture in three language orders and a mirrored variant: 53 x 3 x 2 = 318)
to Minecraft Transit Railway 4.x's sign block (MTR 4.0.5 custom-sign format, `assets/mtr/mtr_custom_resources.json`).
BorderLink itself does not depend on MTR or on this pack; live lane status stays on the BorderLink overhead sign.

Signs (29 base signs including welcome/decoration; German, Austrian, Belgian, Irish, Luxembourg passports added): passport control (+ departure / arrival), UK Border, border control, UK / French / EU / French and EU / other / all passports, international departures / arrivals, exit, platform access, scan passport.
border control, proceed to passport control, international departures / arrivals.
Each exists French-first (`_fr`), English-first with French second (`_uk`) and German-first with English second (`_de`; the German is unreviewed), each with a `_flipped` mirrored variant. Wayfinding signs (passport control, border control, departures, arrivals, exit, platform access) also come with `_straight`, `_left`, `_right` and `_down` arrows. Background navy #173A63; MTR draws the text itself (its own colour and font), so the off-white #F5F7FA applies to the icons only. Icons are cut from the AI-generated sheet in `assets-src/ai-icons` (supplied by the owner; rights not established, see its PROVENANCE.md); only the scan-passport icon is from the CC0 `assets-src/symbols`. Category signs refer to the fictional configured eligibility, not real law.

Install: enable `borderlink-mtr-signs` in Options → Resource Packs above MTR's pack (the BorderLink modpack ships it, off by default; otherwise copy the folder or `build/resourcepacks/borderlink-mtr-signs-<version>.zip` into `resourcepacks/`), then pick the signs in MTR's sign block.
Regenerate: `python3 scripts/mtr_signs/build_pack.py resourcepacks/borderlink-mtr-signs` (needs Pillow).

Provenance: every icon is drawn by the script (cut from the owner-supplied AI-generated sheet in assets-src/ai-icons; provenance and the open rights question are in its PROVENANCE.md). Text is lang strings, so it renders in MTR's own font.

Verification status: JSON structure and field names were checked against MTR 4.0.5's own sign list. **Loaded in a real MTR 4.0.5 client (14 December 2026, dedicated test box, `docs/evidence/pack-load-check/`):** all 318 `borderlink_*` signs appear in MTR's own sign list (the list the sign brush offers, 460 entries in total with MTR's), none is missing, and every sign's texture resolves from the resource stack. NOT done: looking at the signs on a placed sign block (icon sizing, text fit on long strings, flipped side) and using the brush screen itself; those still need a human in-game look.

## Counts (kept in step with the generator)
`python3 scripts/mtr_signs/build_pack.py` regenerates the pack; the entry count is `len(signs)` in `assets/mtr/mtr_custom_resources.json` (318 at the time of writing) and the textures are the 53 files in `assets/borderlink_signs/textures/sign/`. `scripts/mtr_signs/check_counts.py` fails if this guide's headline number, the JSON and the texture count disagree.

## German text review (15 December 2026)
Reviewed by the implementation agent (not a native speaker; a native-speaker sign-off is still wanted): all 29 German strings read as correct, idiomatic German signage. Notes: *Ausreise/Einreise* correctly distinguish leaving and entering the country; *Zugang zu den Gleisen*, *Reisepass scannen*, *Halten Sie Ihren Reisepass bereit*, *Gute Reise* are standard wording; *Andere Pässe* is acceptable (*Sonstige Pässe* is the more formal alternative) and was left unchanged to preserve the existing designs. Long strings (e.g. *Passkontrolle bei der Ausreise*, 30 characters) are only judged for text fit in game, which has not been done. Verdict: wording OK, fit untested.

## Icon rights (open, owner decision)
The icons come from `assets-src/ai-icons/sheet.png` (AI-generated, rights not established; see its PROVENANCE.md). This cannot be resolved by an agent; it needs a maintainer decision. Options: (1) the owner confirms in `PROVENANCE.md` that they own/may license the sheet output under the repository's terms and the hold (#116) is lifted; (2) replace sheet icons with original vector pictograms drawn by `build_pack.py` or CC0 sources in `assets-src/symbols` (passports/flags would need redrawing; designs and layout stay), keeping the sheet only as a private reference; (3) keep the pack local-only (current state). Until one is chosen the pack stays held from published artifacts.
