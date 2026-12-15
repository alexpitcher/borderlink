# Static asset audit of the pinned third-party mods (#27)

Reproduce: `python3 modpack/tools/audit_assets.py [--only <jar substring> ...] [--details N] [--json out.json]`. It downloads the
jars listed in `modpack/third-party.json` once (SHA-1 verified, cached under `build/audit-cache`, about 790 MB for everything),
reads resource references and never launches Minecraft or touches a jar. Run on 14 December 2026 against the manifest at that date.

**What this is and is not.** It is a static, heuristic check of *references inside the jars*. A finding means "the jar points at
something that is in none of the audited jars". It does not prove the game errors (an unused legacy model can point nowhere and
never load), and a clean row does not prove the content works (registration, runtime-generated textures and code paths are
invisible to it). Nothing here replaces a launch; see "Still needs a launch".

## Results (only jars with any finding)

| Jar | model refs to missing textures/parents/models | lang item without item model | lang block without item model* | tag entries not defined |
|---|---:|---:|---:|---:|
| MTR France Addon 2.0.1 | 69 | 4 | 1 | 0 |
| Saro's Road Signs 4.17 | 64 | 2 | 2 | 0 |
| JCM 2.3.0 | 28 | 0 | 0 | 0 |
| Create 6.0.8 | 48 | 2 | 53 | 0 |
| TrafficCraft 1.2.0-beta.3 | 5 | 0 | 0 | 0 |
| MTR 4.0.5 | 1 | 0 | 4 | 0 |
| Tianjin Metro 1.1.2 | 0 | 0 | 15 | 0 |
| MSD 4.0.5 | 0 | 0 | 3 | 0 |
| MTR London Underground Addon 2.2.4 | 0 | 0 | 2 | 0 |
| Building Wands 3.3.4 | 0 | 3 | 0 | 0 |
| British Transport Addon 1.0.0-beta.3 (pinned by #157, after this table's date) | 6295 | 0 | 12 | 0 |
| Metro Deco 1.2.2 | 0 | 0 | 0 | 1 |

\* An upper bound: some blocks legitimately have no item.
Everything else (MTR Renfe, MTR Russian Metro, UMD, create_pattern_schematics, dragonlib, and the UI/performance mods) has no
finding. No loot table drops an undefined item. The London Underground Trains jar (357 MB) has no models, tags or loot tables.

## Agreement with the 13 December log and the earlier static audit

| Item | Result |
|---|---|
| TrafficCraft: 5 item models point at missing models | **Reproduced**: 5 (`diamond`, `misc`, `rectangle`, `square` and `triangle_traffic_sign` point at `block/sign/<kind>/0`, which does not exist) |
| MTR France: 69 | **Reproduced as a number**: 69, but all are missing item *textures* under `mtrfranceaddon:item/`. The 28 `panneau_transilien` blockstate-variant warnings in the log are **not** among them and are not explained by this audit |
| Saro's `custom_sign` item model missing (log 34725–34728, 34837) | **Reproduced**: `custom_sign` and `new_traffic_light` have no item model. Also a literal `<modid>:` placeholder in `trafficlight_block.json`'s model ids (upstream bug), 61 missing textures (52 of them under a `blocks/` folder the jar does not have) and one missing parent |
| Metro Deco `ceiling_light_small` in `fabric:needs_tool_level_1` (log 35235) | **Reproduced**: the tag lists a block that jar does not define |
| Saro `forge:traffic_lights` → `trafficlight_1` (log) | **Not reproduced** by this audit (the name exists in the jar's lang/blockstates, so it is judged defined); cause not established |
| Renfe 92/169 | **Not reproduced**: 0 findings for the pinned Renfe jar (one model file has a stray trailing `A` after valid JSON, which Minecraft's lenient reader tolerates). The earlier number may have used a different method or another Renfe build; it cannot be reconciled from what is on record |
| Saro 15/111 | **Not reproduced as stated**: 2 items without models and 64 broken texture references; different units |
| `train_cargo_loader/unloader` loot tables (35240–35241) | **Not reproduced as a resource defect**: the blocks, blockstates, item models and lang entries all exist. If the error is real it is an item-registration matter in MTR itself, which resources cannot show |

## What this changes for #27

- Two of the earlier static numbers (TrafficCraft 5, MTR France 69) and two log defects (Saro `custom_sign`, Metro Deco tag) are now
  reproducible from a committed command instead of "earlier in this work, not re-run".
- Two earlier claims (Renfe 92/169, cargo loot tables) could not be reproduced and should not be repeated as fact. The README's
  Renfe line needs a launch-based check before it is trusted. The log's 28 MTR France `panneau_transilien` variant warnings are
  not explained by this audit either.
- All remaining findings are in other authors' jars. The right step is upstream reports (Saro: item models, `<modid>` placeholder,
  `blocks/` textures; MTR France: 69 missing item textures; Metro Deco: tag entry; TrafficCraft: five sign models), not patching
  vendor jars. This PR files none of them.
- Create (48/53) and JCM (28) findings are most likely unused legacy models or runtime-generated assets; they are listed for
  completeness and have not been checked in a launch.

## Launch results, 15 December (real Forge client, the shipped pack)

How: the committed `.mrpack` was installed as a launcher would (125 files: 37 mods, 92 resource packs, then its overrides) and
started on real Forge 1.20.1-47.4.28 with `modpack/tools/launch/` on the Windows Core box (software GL). Left out because they
need a GPU or each other: Embeddium, Oculus and its shader pack, Xaero's minimap and world map, MapSyncer. Procedure:
[`docs/guides/modpack-launch-check.md`](../guides/modpack-launch-check.md). Raw summaries:
`docs/evidence/modpack-launch-27/`. Launches: title screen twice, then into a flat 1.20.1 world (saved by a dev run) so that
tags and loot tables load.

**Volume.** About 2,300 WARN/ERROR lines per title-screen launch (about 110 errors): 2,370 on the first launch of one instance
and 2,261 on its second, 2,364 on a freshly rebuilt instance. The roughly 100 lines that go away on a second launch are
first-run config rewrites and the Tianjin message below.

| Owner (second launch) | Lines | What |
|---|---:|---|
| British Transport Addon | 1,183 (36 errors) | Missing models and sounds, 52% of all lines. Matches the model gap in the addendum below; the 36 errors are model files that fail to parse (`british_rail_platform_22_5.json` etc.) |
| MTR sound files a pack lists but does not ship | 435 | Third-party train packs (for example `mf67`, `mi84`) |
| MTR ids duplicated across resource packs | 410 | Overlapping third-party packs: 252 `tgv_*` ids, 145 `mtr_custom_sign_*`, plus a few others. Not attributable to a single pack from the log |
| MTR France Addon | 108 | Blockstate variants with no model, see below |
| JCM presets | 71 (all errors) | `Custom preset "bhmmulti" already added!`: so at least two resource packs define the same PIDS preset |
| Stray files in packs | 20 | `.DS_Store`, `copy.csv` inside third-party packs |
| MTR London Underground Addon | 5 | Five sound files not shipped |
| Saro's Road Signs | 5 | `custom_sign`, see below |
| MTR Renfe Addon | 2 | Texture mip-level notes only |
| **BorderLink and its eight packs** | **0** | No line names a `borderlink:` namespace or a BorderLink pack |
| TrafficCraft | 0 resource lines | Only first-run config rewrites |

**Fixed since: tag and loot-table errors (data pack).** The four data-reload errors above came from third-party data, so a resource pack
cannot touch them. `compat/AddonDataFixes` registers a hidden built-in *data* pack on top of the stack (it runs on a dedicated server
too) with `addon_fixes/`: `fabric:needs_tool_level_1` (Metro Deco names a block that does not exist, which voided the tag) is replaced
with an empty tag, `forge:traffic_lights` (Saro's Road Signs names blocks that are not all registered, which voided the tag, so no
traffic light was tagged) is replaced with the same five entries made optional, and MTR's `train_cargo_loader` and
`train_cargo_unloader` loot tables (they name items MTR never registers) are replaced with empty tables. Real-client check on the
Core box (same flat world, committed pack plus this jar): the log has `Found new data pack borderlink_addon_data_fixes` and the
"Data-reload errors" section is empty, against four entries before
([`docs/evidence/addon-data-fixes/`](../evidence/addon-data-fixes/world-join-summary-with-fix.txt)). Not checked: that a traffic
light is actually matched by the tag in play (the tag loads without error; nothing here reads it), and that no other mod's data
sorts above this pack.

**The #27 checklist.**

| Item | Launch result |
|---|---|
| MTR France: 69 missing item textures | **No load line.** What the game does log is 108 `missing model for variant` lines from five blockstates: `panneau_transilien` (28), `panneau_sncf_double` (24), `panneau_sncf_mur` (24), `panneau_ratp_mur_metro_grand` (16), `panneau_ratp_mur_metro_petit` (16). The earlier log's 28 `panneau_transilien` lines are reproduced, and the static audit did not explain any of these five |
| Saro `custom_sign` (log 34725–34728, 34837) | **Reproduced**: four blockstate variants plus the inventory model `saros_road_signs_mod:models/item/custom_sign.json`. The 61 missing textures and the `<modid>` placeholder do not appear in the load log |
| TrafficCraft: 5 sign item models | **No load line.** They do not error when the pack loads |
| Renfe 92 of 169, Saro 15 of 111 | **Not supported by a real launch either**: Renfe prints two texture-size notes and no model errors. Do not repeat these numbers |
| Metro Deco `fabric:needs_tool_level_1` → `metro_deco:ceiling_light_small` | **Reproduced** (appears when a world loads) |
| Saro `forge:traffic_lights` → `saros_road_signs_mod:trafficlight_1` | **Reproduced** (world load). The static audit judged this name defined from lang and blockstates; the mod does not register it, so the tag cannot resolve |
| MTR `train_cargo_unloader` / `train_cargo_loader` loot tables (log 35240–35241, 35292–35293) | **Reproduced and owned by MTR 4.0.5 itself, not an addon**: `Expected name to be an item, was unknown string 'mtr:train_cargo_unloader'` (and `_loader`). The loot tables name items MTR does not register, so the tables are discarded. Whether the blocks then drop nothing in survival was not tested |
| Tianjin first-run `tjmetro.json` `NoSuchFileException` | **Harmless first-run message**: present on the first launch (the mod reads its config before creating it), absent on the second |

**What this changes.**

- Everything in the table that is a real load error is in another author's jar and is ready for an upstream report (Saro,
  MTR France, Metro Deco, MTR for the loot tables). No local fix is warranted: a tag or loot table that names something
  missing is ignored by the game, and a model fix would mean guessing what the author intended.
- BorderLink's own mod and packs load without a single warning, with all eight packs enabled by the shipped `options.txt`.
- Of the earlier numbers, only the ones reproduced here should be quoted; the README line has been corrected.
- New and outside #27's list: five resource packs appear **twice** in `third-party.json` (same file and hash), so the shipped
  `options.txt` and `.mrpack` index list them twice: `BR_Class390_MTR4`, `MTR_srteuropean_continental_base_4.0_260327`,
  `Class 777`, `MTR4_BR_Class360_srt_260823` and the Piccadilly Line 2024 stock pack. This run did not show any consequence;
  it is a manifest tidy-up.

**Limits.** Title screen plus one flat world; nothing was placed, ridden or crafted. The world was saved in a dev run with only
MTR and BorderLink, so Forge printed about 1,300 `Object did not get ID it asked for` registry-reconciliation lines on the
world join; those come from the test world, not the pack, and are ignored above (only the tag and loot-table errors were taken
from the world-join log). Whether any finding affects an item a player can obtain was not checked.

## Addendum, 15 December: British Transport Addon (BTA)

#157 pinned BTA 1.0.0-beta.3 after this report was written and supplied five missing *textures* with `borderlink-bta-fixes`. Its
*model* gap, the reason it was removed on 13 December, is not repaired. Re-run on the pinned jar: 1585 blockstates, **232 fully
resolve** (including `british_ticket_barrier_entrance/exit/fence`, the National Rail and Metrolink clocks, the ticket machines and
the roundels) and **1353 reference a `jta:` model that is not in the jar** (6295 unresolved references in all, e.g.
`adt_alarm`, `asda_fuel_sign_bottom`, the roadwork barriers, the NSE roof clocks in blue and steel). Those blocks, and their
inventory items, render as missing-model cubes. Not checked here: the client log volume this causes, or whether any of the 1353 are
reachable by players. The choice (keep BTA for its 232 working blocks, hide the broken items from JEI, or drop it again until
upstream ships the models) is a product decision for the maintainers.

**Follow-up:** The raw upstream JAR findings above remain historical audit evidence. BorderLink's BTA completion (#169) registers missing blocks and resolves their models and textures at runtime from official BTA files and original fallback art. See [the client audit](../evidence/bta-completion/README.md) for the repaired runtime results.
