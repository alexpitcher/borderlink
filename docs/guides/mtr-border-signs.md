# Optional MTR border signs (static wayfinding)

`resourcepacks/borderlink-mtr-signs/` is a plain resource pack that adds 13 bilingual French/English border signs
to Minecraft Transit Railway 4.x's sign block (MTR's own custom-sign format, `assets/mtr/mtr_custom_resources.json`).
BorderLink itself does not depend on MTR or on this pack; live lane status stays on the BorderLink overhead sign.

Signs: passport control (+ departure / arrival), UK / French / EU / French and EU / other / all passports,
border control, proceed to passport control, international departures / arrivals.
Each exists as `fr`-first (French territory) and `en`-first (UK territory) and as a `_flipped` variant for the mirrored side.

Install: copy the folder (or a zip of its contents) into `resourcepacks/`, enable it above MTR's pack, pick the signs in MTR's sign block.
Regenerate: `python3 scripts/mtr_signs/build_pack.py resourcepacks/borderlink-mtr-signs` (needs Pillow).

Provenance: every icon is drawn by the script (flags are simple geometric redrawings; no third-party art). Text is lang strings, so it renders in MTR's own font.

Verification status: JSON structure and field names were checked against MTR 4.0.5's own sign list; the pack has NOT been loaded in a running MTR client. Needs a human in-game check (icon sizing, text fit on long strings, flipped side).
