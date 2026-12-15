# Modpack audit from the 13 Dec playtest log (issues #25, #26, #27, #28)

Evidence: the 1,565-line Prism log from the owner's Windows 11 run (Prism 11.1.1, Forge 47.4.28, Java 17, RTX 5080, `-Xmx8096m`), plus a static read of the pinned jars in `modpack/`. Nothing here was run on Windows or macOS. The static checks ran on Linux.
Line numbers refer to the trimmed log (not the original 35k-line paste named in the issues).

## #25 Duplicate MTR vehicle IDs

- The log has 117 distinct duplicated ids (log lines 882–998): 112 `tgv_*` and 5 `class_777_*` (`class_777_coach_1_ac`, `_1_dc`, `_2`, `_3`, `_4`).
- **Attribution (measured on the owner's Windows instance, 13 Dec).** Every `vehicles[].id` in every `assets/mtr/mtr_custom_resources.json` across the 37 resource packs and all mod jars (1,703 ids) was collected. 118 ids appear more than once:
  - 89 ids: `DEWON-TGV_Duplex_PBKA_2.0.zip` and `mtrfranceaddon-forge-2.0.1+1.20.1.jar`
  - 23 ids: `DEWON-TGV_M-1.2-MTR4.zip` and `mtrfranceaddon-forge-2.0.1+1.20.1.jar` (89 + 23 = the 112 `tgv_*` ids)
  - 5 ids: `Class 777.zip` and `[MTR 4] Metro 777.zip`
  - 1 id: `minecart`, defined twice inside `MTR-forge-4.0.5` itself (upstream, harmless; not in the log's 117)
- **The France addon bundles the same TGVs as the DEWON packs.** For all 112 shared ids the definitions have the same id, name, colour, dimensions and model files. They differ only in file layout (the addon puts them under `tgv_duplex/` and `tgv_m/`, the packs at the `mtr/` root) and in `bveSoundBaseResource` (`tgv` in the addon, `tgv_duplex` / `tgv_m` in the packs). One Duplex livery references a differently named texture. The addon is self-contained: all 1,312 model, texture, properties and position references of those 112 definitions resolve to files inside the addon jar. The two DEWON packs define no id the addon lacks.
- **The two 777 zips are different builds of the same train.** Same 5 ids, same 15 file paths, identical definitions, but 14 of the 15 files differ in content (models, textures, properties, `pack.mcmeta`). `Class 777.zip` declares `pack_format` 15, `[MTR 4] Metro 777.zip` declares 22. With both enabled, MTR can take a definition from one and its files from the other.
- **Correction to the first audit pass:** these packs *are* in our `.mrpack` and `pack.json` (they were not "added by hand"), so the manifest can and does fix them.
- **Status: fixed in the manifest and the `.mrpack` on branch `claude/pack-dedupe-25`.**
  - Removed `DEWON-TGV_Duplex_PBKA_2.0.zip` and `DEWON-TGV_M-1.2-MTR4.zip` (redundant with the France addon: 112 ids).
  - Removed `[MTR 4] Metro 777.zip`, kept `Class 777.zip` (5 ids). The reason is only that it declares the `pack_format` Minecraft 1.20.1 expects. **That is not a judgement of which looks better; it is a one-entry swap if you prefer the Metro build.**
  - **Before / after, same scan with the three zips excluded:** 118 duplicated ids → 1 (the upstream `minecart`). Distinct ids stay at 1,703 before and after, so no vehicle id is lost by the removal. The log's 117 warnings should go to 0; the `minecart` warning is not among them.
  - **Not verified in game:** no launch of the 34-pack set; whether the sound base difference is audible; whether the France addon's TGVs look identical to the DEWON ones.
- `mtrsteamloco:rails/Tram Tracks.bbmodel` ("Invalid path in datapack … ignoring", log line 881) is the file `assets/mtrsteamloco/rails/Tram Tracks.bbmodel` (518 KB) inside `Modular Tram Tracks.zip`. A space in a resource path is rejected by Minecraft. No `.json` or `.mcmeta` in that zip references it (only `pack.mcmeta`, by pack name), so it looks like an orphan and the warning is probably harmless. Not confirmed in game, and fixing it means editing a third-party pack, which this project does not do.

## #26 TrafficCraft vs "CityCraft"

- **The manifest's label was wrong.** `prebeta_trafficraft-1.1.0` is a small MCreator mod. It adds one mob (a "Fat Train") and a biome modifier that spawns it in every biome at weight 1000 (`forge:add_spawns`, min 1, max 15). It has no blocks, items, recipes, roads or signs, and its licence is "Not specified". It is not CityCraft and it does not overlap TrafficCraft.
- `trafficcraft-forge-1.20.1-1.2.0-beta.3` is the road-block mod (GPLv3, requires DragonLib and Cloth Config). It has 1,342 blockstate files, 70 item models and 1,411 recipe and loot-table files, plus its own tags.
- **Change made:** the entry is removed from the pack and listed under `not_included` with the reason (an inventory of mods is not a request to keep a weight-1000 mob spawn). Re-adding it is one entry. I have not tested the in-game spawn rate.
- **Missing tag, fixed in this branch:** `trafficcraft:plants` references `#minecraft:replaceable_plants`, which vanilla 1.20.1 does not define (log line 1247). BorderLink now ships `data/minecraft/tags/blocks/replaceable_plants.json` (`replace: false`, so it only adds). It lists the vanilla 1.20.1 plants a road may be laid over: grass, fern, dead bush, tall grass, large fern, vine, glow lichen, sunflower, lilac, rose bush, peony, hanging roots. That list is my own choice of what "replaceable plants" means, not copied from TrafficCraft. Check the real-client result below.

## #27 Missing models, tags, loot tables

From this log:
- Saro's Road Signs: `custom_sign` has 5 log lines. MTR France Addon `panneau_transilien` has 28. The log has 113 `ModelBakery` warnings in total, and I did not break the other 80 down by mod. The log marks them as warnings (WARN), not crashes. I did not check how the affected blocks render in game.
- Three tags fail to load (log lines 1247–1249). Each failing tag reference points at an entry the tag's own mod does not register:
  - `trafficcraft:plants` → `#minecraft:replaceable_plants`
  - `fabric:needs_tool_level_1` → `metro_deco:ceiling_light_small`
  - `forge:traffic_lights` → `saros_road_signs_mod:trafficlight_1`
- Static audit of item models in the pinned jars (earlier in this work, not re-run): Renfe 92/169, MTR France 69/281, Saro signs 15/111, TrafficCraft 5/70 items point at missing models. British Transit Addon was removed from the pack for 89% missing models. **Re-run on 14 December: see [`modpack-asset-audit-27.md`](modpack-asset-audit-27.md); the TrafficCraft and MTR France numbers reproduce, the Renfe and Saro ones do not.**
- The loot-table errors about `train_cargo_loader` and `train_cargo_unloader`, and the `tjmetro.json` first-run `NoSuchFileException`, are **not in this log**. They were in the original 35k-line paste. In the pinned `MTR-forge-4.0.5` jar the two cargo loot tables reference `mtr:train_cargo_loader` and `mtr:train_cargo_unloader` as items. I did not check whether those items are registered, so I can't confirm or rule out the error.
- No fixes were made. These are upstream defects. The correct step is reporting them upstream, not patching vendor jars.

## #28 Texture atlas and startup

- `Created: 16384x16384x4 minecraft:textures/atlas/blocks.png-atlas` (log line 880). 16384×16384×4 bytes is 1 GiB of RGBA texture data before mipmaps. That is a calculation from the logged size, not a measurement of VRAM.
- Timings from the log: "Game took 43.395 seconds to start" (ModernFix, line 1243). Xaero's minimap and world map each took about 1 s in deferred tasks.
- Per-mod attribution was first judged impossible from a single log; it is now done offline from the jars (area per source and a validated port of the stitcher), see the link above. What still needs a launch is confirming the predicted atlas size after removing a mod.
- **Measured since (see [`atlas-budget-28.md`](atlas-budget-28.md)):** atlas growth is not driven by the number of textures. TrafficCraft and Saro's are 0.5% and 0.1% of the atlas area; three mods (MTR France Addon, MTR London Underground Addon and Ultra Metro Decorations) are 68%, mostly through a few very large sprites. The `x4` in the `Created:` line is the mipmap level, not bytes per pixel. The 1 GiB figure above is still right by arithmetic (RGBA8).
- Mac and 8 GB machines: **untested.** No measurement here shows how close this pack is to any GPU texture limit.

## What is still needed from the owner

- #25: a launch of the 34-pack set to confirm the duplicate warnings are gone and the TGVs and the Class 777 still assemble, couple and render. Also whether the Class 777 build is the one you want (see #25 status).
- Your live Prism instance still has the three removed zips and the old `options.txt` pack list; they are not touched by this branch (re-import the new `.mrpack`, or remove the three zips by hand).
- Whether to ship the one-file `replaceable_plants` tag fix as a small data pack.
