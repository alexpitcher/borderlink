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

## Still needs a launch (not done here)

1. Which of these references actually error when the pack loads (`ModelBakery` / resource warnings), fresh install and reload.
2. Whether MTR registers items for the cargo loader/unloader.
3. The Tianjin first-run `tjmetro.json` `NoSuchFileException` on a second launch.
4. Whether any finding affects an item players can obtain.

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
