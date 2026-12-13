# Asset register and provenance

Models, textures and sounds are **original and authored in this repository**; nothing is copied from CROWDSAFE, MTR, VeriBorder or any other
mod, model pack or texture pack. The only external artwork is two CC0 pictogram sources (below), committed unmodified with their licences. Reference mods were studied for conventions only (see `docs/research/`, `reference-audit.md`).
No external fonts, sounds or images are bundled; on-screen text uses Minecraft's built-in font.

| Asset | Path | Source of truth | Reproduce / verify | Licence |
|---|---|---|---|---|
| Gate housings, glass leaves, lit indicators (models + 256² sheet) | `assets/borderlink/models/block/gate_*.json`, `textures/block/gate.png` | `assets-src/blockbench/gate.bbmodel` | `python3 scripts/export_assets.py --check` | Not chosen (maintainer decision) |
| Passport reader pedestal (model + 128² sheet) | `models/block/gate_reader.json`, `textures/block/reader.png` | `assets-src/blockbench/reader.bbmodel` | same | same |
| Passport kiosk (model + 128² sheet) | `models/block/passport_kiosk.json`, `textures/block/kiosk.png` | `assets-src/blockbench/kiosk.bbmodel` | same | same |
| Country Administration table: console with a lit territory-map deck (model + 128² sheet; replaces the earlier placeholder cube textures) | `models/block/country_admin.json`, `textures/block/admin_table.png` | `assets-src/blockbench/admin_table.bbmodel` (authored by `scripts/author/admin_table.py`) | same | same |
| Border Management System workstation: terminal cabinet with desk, keyboard and a monitor showing a language-neutral dashboard (model + 128² sheet) | `models/block/bms.json`, `textures/block/bms.png` | `assets-src/blockbench/bms.bbmodel` (authored by `scripts/author/bms.py`) | same | same |
| Screen icons (15 glyphs, 128 px cells, linear-sampled via `icons.png.mcmeta`) and 1-px white quad | `textures/screen/icons.png`, `pixel.png` | `scripts/author/icons.py` rendering the **CC0 pictograms** in `assets-src/symbols/` (railway symbol pack v1.0 from the International Railway Expansion workstream; Pinhead glyphs for the scan prompt and wheelchair) | `python3 scripts/author_assets.py` (needs Pillow + cairosvg; overwrites, bootstrap only) | CC0-1.0 (third-party, see `assets-src/symbols/*/LICENSE.txt`) |
| Pinhead icons (6 SVGs, unmodified) | `assets-src/symbols/pinhead/` | https://github.com/dschep/pinhead @ `34d102f08aa11dbfe7cda288c94b2d77e16d427a` (the OpenTrailMap icons in that repo are MIT and are not used) | files are byte-identical to the repo | CC0-1.0 |
| Gate variants: compact, premium, wide accessible pair (+ bi-fold leaves, indicator lenses) | `models/block/gate_compact*.json`, `gate_premium*.json`, `gate_wide*.json`, `textures/block/gate_variants.png` | `assets-src/blockbench/gate_variants.bbmodel` (`scripts/author/gate_variants.py`) | export check | Not chosen |
| Queue post and glass partition (centre + arm models, 128² sheet) | `models/block/queue_*.json`, `partition_*.json`, `textures/block/queue.png` | `assets-src/blockbench/queue.bbmodel` | export check | Not chosen |
| Floor markings (9 decals, 512² sheet; accessible bay uses the Pinhead wheelchair glyph) | `models/block/floor_*.json`, `textures/block/floor.png` | `assets-src/blockbench/floor.bbmodel` | export check | Not chosen |
| Overhead checkpoint display housing (screen drawn live) | `models/block/checkpoint_display.json`, `textures/block/overhead.png` | `assets-src/blockbench/overhead.bbmodel` | export check | Not chosen |
| Flagstaff and wall bracket (cloth drawn live from `Flag`; a flagstaff grows to 8 blocks on right-click using `flag_pole_base/mid/top`) | `models/block/flag_pole.json`, `flag_pole_base.json`, `flag_pole_mid.json`, `flag_pole_top.json`, `flag_wall.json`, `textures/block/flag.png` | `assets-src/blockbench/flag.bbmodel` | export check | Not chosen |
| Signage typeface for the overhead display: Barlow SemiBold, unmodified | `assets/borderlink/font/barlow_semibold.ttf`, `font/signage.json` | `assets-src/fonts/Barlow-SemiBold.ttf` (+ `OFL-Barlow.txt`, `README.md` with source URL and SHA-256) from the Google Fonts repository, © The Barlow Project Authors | file is byte-identical to the source copy | SIL OFL 1.1 (third-party) |
| Passport booklet: cloth cover, spine, page block with visible page edges, foil frame, ribbon (model + 128² sheet; one model for every country, tinted per item from its cosmetic data). The emblem and lettering on the cover are drawn at render time by `PassportItemRenderer` from the same data | `models/block/passport.json` (+ `models/item/passport.json` display transforms), `textures/block/passport.png` | `assets-src/blockbench/passport.bbmodel` (authored by `scripts/author/passport.py`) | same | same |
| Passport stamps and the booklet/terminal screens | drawn at runtime (`client/pass/StampArt`, `PassportScreen`, `KioskScreen`) | code only: no stamp or screen texture exists | `docs/evidence/passenger/` screenshots | same |
| Checkpoint builder inventory icon (16², a blueprint card showing a lane plan) | `textures/item/checkpoint_builder.png`, `models/item/checkpoint_builder.json` | `scripts/author/builder_icon.py` (hand-placed pixels) | `python3 scripts/author/builder_icon.py` rewrites the PNG byte-identically | Not chosen |
| Checkpoint inspector inventory icon (16², a lens over a lane plan) | `textures/item/checkpoint_inspector.png`, `models/item/checkpoint_inspector.json` | `scripts/author/inspector_icon.py` (hand-placed pixels) | `python3 scripts/author/inspector_icon.py` rewrites the PNG byte-identically | Not chosen |
| Blockstates, item models | `blockstates/*.json`, `models/item/*.json` | hand-written JSON | `AssetValidationTest` | same |
| Language files en/fr/de (incl. concise `borderlink.display.*` strings) | `assets/borderlink/lang` | written by the author; **French and German need native-speaker review** | `LangCompletenessTest` | same |
| GameTest structure | `src/gametest/resources/.../empty.nbt` | `scripts/gen_test_structures.py` | CI regenerates and diffs | test-only, not shipped |
| Sounds: scan_ack (110 ms), approved (380 ms), refused (410 ms), door_motor (550 ms), welcome (1.3 s) | `assets/borderlink/sounds/*.ogg`, `sounds.json` | `scripts/author/sounds.py`: synthesised from sine/bell/filtered-noise maths with a fixed seed; no samples, nothing recorded or copied | `python3 scripts/author/sounds.py` then compare (needs numpy, ffmpeg/libvorbis) | Not chosen |

Textures are painted procedurally (seeded noise for brushed steel / graphite / rubber, hand-placed pixels for panels, screws,
vents, lens, scanner pad, indicator glyphs, glass reflection and frosted band) by `scripts/author/*.py` and embedded in the
`.bbmodel` files; the exporter writes them out byte-for-byte, so CI cannot silently regenerate different art.

**CI no longer regenerates textures.** It checks that the runtime files equal the export of the committed sources
(`python3 scripts/export_assets.py --check`), that structures are reproducible, and runs `AssetValidationTest`.
