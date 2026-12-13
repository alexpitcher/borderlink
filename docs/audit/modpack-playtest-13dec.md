# Modpack audit from the 13 Dec playtest log (issues #25, #26, #27, #28)

Evidence: the 1,565-line Prism log from the owner's Windows 11 run (Prism 11.1.1, Forge 47.4.28, Java 17, RTX 5080, `-Xmx8096m`), plus a static read of the pinned jars in `modpack/`. Nothing here was run on Windows or macOS. The static checks ran on Linux.
Line numbers refer to the trimmed log (not the original 35k-line paste named in the issues).

## #25 Duplicate MTR vehicle IDs: attributed and fixed in the manifest

An earlier version of this section said the duplicated packs were added by hand and were not in our `.mrpack`. **That was wrong**: all of them are pinned in `modpack/third-party.json` (from the `all-the-trains-mtr` index). Now resolved against the exact pinned files: the six zips were downloaded from their pinned Modrinth URLs, their SHA-1 matched the manifest, and every vehicle id in them was extracted and compared with the 117 ids in the log.

- All 117 ids are accounted for, in three groups:
  - 89 ids: `DEWON-TGV_Duplex_PBKA_2.0.zip` and the pinned `mtrfranceaddon-forge-2.0.1+1.20.1.jar`.
  - 23 ids: `DEWON-TGV_M-1.2-MTR4.zip` and the same France Addon jar.
  - 5 ids (`class_777_coach_1_ac`, `_1_dc`, `_2`, `_3`, `_4`): `Class 777.zip` and `[MTR 4] Metro 777.zip`.
  - The continental base pack and Modular Tram Tracks are not involved.
- The definitions are **not identical copies**. The two DEWON packs differ from the France Addon in model data (`models`, `bogie1Models`, `bogie2Models`, `bveSoundBaseResource`) for every shared id. The two 777 zips share the same ids and the same index file, but their definition, properties and model files differ.
- Neither DEWON pack defines any vehicle the France Addon lacks (89 of 89 and 23 of 23 ids are already in the addon, which has 613 vehicles including 268 `tgv*`). Both are therefore redundant as far as available trains go. What differs is how those TGVs look.
- **Change made:** removed `DEWON-TGV_Duplex_PBKA_2.0.zip`, `DEWON-TGV_M-1.2-MTR4.zip` and `Class 777.zip` from `pack.json` and `third-party.json`, and rebuilt the `.mrpack` (64 pinned files instead of 68). `[MTR 4] Metro 777.zip` is kept because it is the newer build. Which 777 or TGV looks better is a judgement I have not verified in a client.
- Expected effect: the 117 warnings go away because each id now has one source. Not verified: I have not run the rebuilt pack in a client, and have not looked at the TGVs or the 777 in game. If you prefer the DEWON models, re-add that pack and drop the France Addon's TGVs instead, which is not possible without removing the addon.
- `mtrsteamloco:rails/Tram Tracks.bbmodel` ("Invalid path in datapack", log line 881) comes from `Modular Tram Tracks.zip`, which is pinned in the manifest. A space in the path is rejected by Minecraft's resource-location rules, so that one model is ignored. Not changed. Whether the tram tracks still work in game is untested.
- The pinned `MTR-forge` jar defines the id `minecart` twice. That is upstream.

## #26 TrafficCraft and the "CityCraft" entry

- **The manifest label was wrong.** The entry named CityCraft (`city_craft`) actually pinned `prebeta_trafficraft-1.1.0`. That jar is a small MCreator mod with one mob, the "Fat Train", and a biome modifier that spawns it in every biome at weight 1000 (`forge:add_spawns`, min 1, max 15). It has no blocks, items, recipes, roads or signs, and its licence is "Not specified". It is not CityCraft and does not overlap TrafficCraft.
- **Change made:** the entry is removed from the pack (and listed under `not_included` with the reason). Your mod inventory contained it, but an inventory is not a request to keep a high-weight mob spawn in a city-building pack. Re-adding it is one entry.
- `trafficcraft-forge-1.20.1-1.2.0-beta.3` is the road-block mod (GPLv3, requires DragonLib and Cloth Config; 1,342 blockstate files, 70 item models, 1,411 recipe and loot-table files, plus its own tags). It is unchanged.
- **Missing tag, fixed:** `trafficcraft:plants` references `#minecraft:replaceable_plants`, which vanilla 1.20.1 does not define (log line 1247). BorderLink now ships `data/minecraft/tags/blocks/replaceable_plants.json` (`replace: false`, so it only adds). It lists vanilla 1.20.1 plants a road may be laid over: grass, fern, dead bush, tall grass, large fern, vine, glow lichen, sunflower, lilac, rose bush, peony, hanging roots. That list is my own choice of what "replaceable plants" means, not copied from TrafficCraft. In the real client (Linux), with the TrafficCraft jar and a world opened, the `TagLoader` error for this tag no longer appears in the log.

## #27 Missing models, tags, loot tables

From this log:
- Saro's Road Signs: `custom_sign` has 5 log lines. MTR France Addon `panneau_transilien` has 28. The log has 113 `ModelBakery` warnings in total, and I did not break the other 80 down by mod. The log marks them as warnings (WARN), not crashes. I did not check how the affected blocks render in game.
- Three tags fail to load (log lines 1247–1249). Each failing tag reference points at an entry the tag's own mod does not register:
  - `trafficcraft:plants` → `#minecraft:replaceable_plants`
  - `fabric:needs_tool_level_1` → `metro_deco:ceiling_light_small`
  - `forge:traffic_lights` → `saros_road_signs_mod:trafficlight_1`
- Static audit of item models in the pinned jars (earlier in this work, not re-run): Renfe 92/169, MTR France 69/281, Saro signs 15/111, TrafficCraft 5/70 items point at missing models. British Transit Addon was removed from the pack for 89% missing models.
- The loot-table errors about `train_cargo_loader` and `train_cargo_unloader`, and the `tjmetro.json` first-run `NoSuchFileException`, are **not in this log**. They were in the original 35k-line paste. In the pinned `MTR-forge-4.0.5` jar the two cargo loot tables reference `mtr:train_cargo_loader` and `mtr:train_cargo_unloader` as items. I did not check whether those items are registered, so I can't confirm or rule out the error.
- No fixes were made. These are upstream defects. The correct step is reporting them upstream, not patching vendor jars.

## #28 Texture atlas and startup

- `Created: 16384x16384x4 minecraft:textures/atlas/blocks.png-atlas` (log line 880). 16384×16384×4 bytes is 1 GiB of RGBA texture data before mipmaps. That is a calculation from the logged size, not a measurement of VRAM.
- Timings from the log: "Game took 43.395 seconds to start" (ModernFix, line 1243). Xaero's minimap and world map each took about 1 s in deferred tasks.
- **Not done:** attributing atlas size to individual mods needs reproducible batch runs with mods added one at a time. I can't do that on Windows or a Mac, and a Linux run with a software renderer would not be representative. The log is a single run with the full pack, so it can't say which mod contributes how much.
- Atlas growth is driven by the number of block and item textures that get stitched in. The biggest known contributors are the large content mods: TrafficCraft (1,342 blockstate files), MTR France Addon and Saro's. Treat that as a hypothesis until measured.
- Mac and 8 GB machines: **untested.** No measurement here shows how close this pack is to any GPU texture limit.

## What is still needed from the owner

- A visual check of the TGVs and the Class 777 in game, to confirm the kept sources look right.
