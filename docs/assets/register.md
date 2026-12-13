# Asset register and provenance

All assets are **original and authored in this repository**; nothing is copied from CROWDSAFE, MTR, VeriBorder or any other
mod, model pack or texture pack. Reference mods were studied for conventions only (see `docs/research/`, `reference-audit.md`).
No external fonts, sounds or images are bundled; on-screen text uses Minecraft's built-in font.

| Asset | Path | Source of truth | Reproduce / verify | Licence |
|---|---|---|---|---|
| Gate housings, glass leaves, lit indicators (models + 256² sheet) | `assets/borderlink/models/block/gate_*.json`, `textures/block/gate.png` | `assets-src/blockbench/gate.bbmodel` | `python3 scripts/export_assets.py --check` | Not chosen (maintainer decision) |
| Passport reader pedestal (model + 128² sheet) | `models/block/gate_reader.json`, `textures/block/reader.png` | `assets-src/blockbench/reader.bbmodel` | same | same |
| Passport kiosk (model + 128² sheet) | `models/block/passport_kiosk.json`, `textures/block/kiosk.png` | `assets-src/blockbench/kiosk.bbmodel` | same | same |
| Country Administration table: console with a lit territory-map deck (model + 128² sheet; replaces the earlier placeholder cube textures) | `models/block/country_admin.json`, `textures/block/admin_table.png` | `assets-src/blockbench/admin_table.bbmodel` (authored by `scripts/author/admin_table.py`) | same | same |
| Border Management System workstation: terminal cabinet with desk, keyboard and a monitor showing a language-neutral dashboard (model + 128² sheet) | `models/block/bms.json`, `textures/block/bms.png` | `assets-src/blockbench/bms.bbmodel` (authored by `scripts/author/bms.py`) | same | same |
| Reader display icons (12 glyphs, 32 px cells) and 1-px white quad | `textures/screen/icons.png`, `pixel.png` | `scripts/author/icons.py` (drawn with Pillow, supersampled) | `python3 scripts/author_assets.py` (overwrites, bootstrap only) | same |
| Passport booklet: cloth cover, spine, page block with visible page edges, foil frame, ribbon (model + 128² sheet; one model for every country, tinted per item from its cosmetic data). The emblem and lettering on the cover are drawn at render time by `PassportItemRenderer` from the same data | `models/block/passport.json` (+ `models/item/passport.json` display transforms), `textures/block/passport.png` | `assets-src/blockbench/passport.bbmodel` (authored by `scripts/author/passport.py`) | same | same |
| Passport stamps and the booklet/terminal screens | drawn at runtime (`client/pass/StampArt`, `PassportScreen`, `KioskScreen`) | code only: no stamp or screen texture exists | `docs/evidence/passenger/` screenshots | same |
| Blockstates, item models | `blockstates/*.json`, `models/item/*.json` | hand-written JSON | `AssetValidationTest` | same |
| Language files en/fr/de (incl. concise `borderlink.display.*` strings) | `assets/borderlink/lang` | written by the author; **French and German need native-speaker review** | `LangCompletenessTest` | same |
| GameTest structure | `src/gametest/resources/.../empty.nbt` | `scripts/gen_test_structures.py` | CI regenerates and diffs | test-only, not shipped |
| Sounds | none; vanilla note-block sounds are used as cues | n/a | n/a | n/a |

Textures are painted procedurally (seeded noise for brushed steel / graphite / rubber, hand-placed pixels for panels, screws,
vents, lens, scanner pad, indicator glyphs, glass reflection and frosted band) by `scripts/author/*.py` and embedded in the
`.bbmodel` files; the exporter writes them out byte-for-byte, so CI cannot silently regenerate different art.

**CI no longer regenerates textures.** It checks that the runtime files equal the export of the committed sources
(`python3 scripts/export_assets.py --check`), that structures are reproducible, and runs `AssetValidationTest`.
