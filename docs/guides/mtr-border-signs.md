# Optional MTR border signs (static wayfinding)

`resourcepacks/borderlink-mtr-signs/` is a plain resource pack that adds 16 bilingual border signs
to Minecraft Transit Railway 4.x's sign block (MTR 4.0.5 custom-sign format, `assets/mtr/mtr_custom_resources.json`).
BorderLink itself does not depend on MTR or on this pack; live lane status stays on the BorderLink overhead sign.

Signs (21 + welcome/decoration; German, Austrian, Belgian, Irish, Luxembourg passports added): passport control (+ departure / arrival), UK Border, border control, UK / French / EU / French and EU / other / all passports, international departures / arrivals, exit, platform access, scan passport.
border control, proceed to passport control, international departures / arrivals.
Each exists French-first (`_fr`), English-first with French second (`_uk`) and German-first with English second (`_de`; the German is unreviewed), each with a `_flipped` mirrored variant. Wayfinding signs (passport control, border control, departures, arrivals, exit, platform access) also come with `_straight`, `_left`, `_right` and `_down` arrows. Background navy #173A63; MTR draws the text itself (its own colour and font), so the off-white #F5F7FA applies to the icons only. Icons are cut from the AI-generated sheet in `assets-src/ai-icons` (supplied by the owner; rights not established, see its PROVENANCE.md); only the scan-passport icon is from the CC0 `assets-src/symbols`. Category signs refer to the fictional configured eligibility, not real law.

Install: copy the folder, or the ZIP from `python3 scripts/packs/build_zips.py --include-held`, into `resourcepacks/`, enable it above MTR's pack, and pick the signs in MTR's sign block. It is **not** in the modpack or the published build artifacts while its icon rights are on hold (`docs/assets/public-release-audit.md`).
Regenerate: `python3 scripts/mtr_signs/build_pack.py resourcepacks/borderlink-mtr-signs` (needs Pillow).

Provenance: every icon is drawn by the script (cut from the owner-supplied AI-generated sheet in assets-src/ai-icons; provenance and the open rights question are in its PROVENANCE.md). Text is lang strings, so it renders in MTR's own font.

Verification status: JSON structure and field names were checked against MTR 4.0.5's own sign list. **Loaded in a real MTR 4.0.5 client (14 December 2026, dedicated test box, `docs/evidence/pack-load-check/`):** all 318 `borderlink_*` signs appear in MTR's own sign list (the list the sign brush offers, 460 entries in total with MTR's), none is missing, and every sign's texture resolves from the resource stack. NOT done: looking at the signs on a placed sign block (icon sizing, text fit on long strings, flipped side) and using the brush screen itself; those still need a human in-game look.
