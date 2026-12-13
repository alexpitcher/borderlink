# Modpack audit from the 13 Dec playtest log (issues #25, #26, #27, #28)

Evidence: the 1,565-line Prism log from the owner's Windows 11 run (Prism 11.1.1, Forge 47.4.28, Java 17, RTX 5080, `-Xmx8096m`), plus a static read of the pinned jars in `modpack/`. Nothing here was run on Windows or macOS. The static checks ran on Linux.
Line numbers refer to the trimmed log (not the original 35k-line paste named in the issues).

## #25 Duplicate MTR vehicle IDs

- The log has 117 distinct duplicated ids (log lines 882–998): 112 `tgv_*` and 5 `class_777_*` (`class_777_coach_1_ac`, `_1_dc`, `_2`, `_3`, `_4`).
- **The 112 `tgv_*` ids are defined inside the pinned `mtrfranceaddon-forge-2.0.1+1.20.1.jar`.** I searched every pinned jar for all 117 ids, and only that jar contains them (112 of 117). The log shows the instance also loads user resource packs `DEWON-TGV_Duplex_PBKA_2.0.zip`, `DEWON-TGV_M-1.2-MTR4.zip` and `MTR_srteuropean_continental_base_4.0_260327.zip`. The most likely cause is that those packs redefine ids the France addon already ships. I could not check this, because the zips are not in this container.
- **The 5 `class_777_*` ids are in no pinned jar.** They come from the user's `Class 777.zip` and `[MTR 4] Metro 777.zip` (both listed in the log), which most likely define the same ids. This is also unconfirmed, because I don't have the zips.
- None of the duplicated packs is part of our `.mrpack`. They were added by hand to the owner's instance, so the pack manifest can't fix them.
- **Status: cause attributed, not fixed.**
  - To fix the 112, remove one of the two TGV sources, either the DEWON packs or the France addon's built-in TGVs.
  - To fix the 5, remove one of the two 777 zips.
  - Which to keep is the owner's call, because the two sources may differ visually. I need the zips to say which is which, so I haven't touched anything.
  - Separately, the pinned `MTR-forge` jar itself defines the id `minecart` twice. That is upstream and harmless.
- `mtrsteamloco:rails/Tram Tracks.bbmodel` ("Invalid path in datapack … ignoring", log line 881) comes from `Modular Tram Tracks.zip`, the user's pack. A space in a model filename is rejected by the Minecraft resource-location rules. The effect is that this one model is ignored. Whether the tram tracks still work is untested.

## #26 TrafficCraft vs "CityCraft"

- **The manifest's label was wrong.** `prebeta_trafficraft-1.1.0` is a small MCreator mod. It adds one mob (a "Fat Train") and a biome modifier that spawns it in every biome at weight 1000 (`forge:add_spawns`, min 1, max 15). It has no blocks, items, recipes, roads or signs, and its licence is "Not specified". It is not CityCraft and it does not overlap TrafficCraft.
- `trafficcraft-forge-1.20.1-1.2.0-beta.3` is the road-block mod (GPLv3, requires DragonLib and Cloth Config). It has 1,342 blockstate files, 70 item models and 1,411 recipe and loot-table files, plus its own tags.
- **Finding: the Fat Train spawn rule is the only reason to question Prebeta.** A weight-1000 spawn in every biome is likely to be unwanted in a city-building world. I have not tested the in-game spawn rate. The owner's 13 Dec mod list asked for Prebeta Trafficraft, so it stays. Disabling or limiting it needs a decision, and I haven't made one.
- **Missing tag, fixed in this branch:** `trafficcraft:plants` references `#minecraft:replaceable_plants`, which vanilla 1.20.1 does not define (log line 1247). BorderLink now ships `data/minecraft/tags/blocks/replaceable_plants.json` (`replace: false`, so it only adds). It lists the vanilla 1.20.1 plants a road may be laid over: grass, fern, dead bush, tall grass, large fern, vine, glow lichen, sunflower, lilac, rose bush, peony, hanging roots. That list is my own choice of what "replaceable plants" means, not copied from TrafficCraft. Check the real-client result below.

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

- The `DEWON-TGV_*` and `*777*` zips (or just a list of the ids each defines), so each duplicate can be attributed with evidence.
- A decision on keeping Prebeta's Fat Train spawn.
- Whether to ship the one-file `replaceable_plants` tag fix as a small data pack.
