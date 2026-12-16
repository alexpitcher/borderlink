# BorderLink modpack (Prism Launcher, local single-player)

`BorderLink-0.1.0-alpha1.mrpack`: a client pack for **local single-player** on Forge 1.20.1 (47.4.28), following the Minecraft
Train 3.0 plan in `coldaisle-infra` (`plans/minecraft-train-3.md`, merged in PR 643) plus BorderLink. No server files.

## Install
Prism Launcher → **Add Instance → Import** → choose the `.mrpack`. Prism downloads Minecraft, Forge and every third-party file
(each verified against the SHA hashes in `third-party.json`) and unpacks the BorderLink jar. Needs Java 17; on Apple Silicon use an
arm64 Java 17. Then run `modpack/install-extras.sh` once (see Contents) to add the 6 CurseForge-only mods, and create a **Creative** world
(the plan's mode; Schematicannon works there). Skipping the script still gives a working pack; it only omits those 6 mods.

## Contents
BorderLink jar: built from this branch (main plus the control-block and gate model fixes and the gate-setup shortcut). It does **not** include the passenger
booklet/terminal work (issue #8). Total third-party download is about **2.1 GB** (the `.mrpack` itself is ~1 MB), so the first
import takes a while and the instance needs ~2.5 GB of disk.

### Mods (installed by the `.mrpack`)
| Purpose / note | File | Plan status | Size |
|---|---|---|---|
| BorderLink (`claude/model-fixes-and-gates` (main plus the model fixes and gate setup from the reader)) | `borderlink-0.1.0.jar` | this repo | 0.4 MB |
| Minecraft Transit Railway | `MTR-forge-4.0.5+1.20.1.jar` | baseline | 84.6 MB |
| Create (Schematicannon) | `create-1.20.1-6.0.8.jar` | baseline | 19.2 MB |
| Modrinth marks this file beta | `MSD-forge-1.20.1-4.0.5-1.4.5.jar` | planned | 8.0 MB |
| Joban Client Mod | `JCM-forge-2.3.0+1.20.1.jar` | planned | 25.5 MB |
| Create: Pattern Schematics | `create_pattern_schematics-1.3.3.jar` | planned | 0.2 MB |
| WorldEdit 7.2.15 is the newest 1.20.1 Forge file on Modrinth | `worldedit-mod-7.2.15.jar` | planned | 5.8 MB |
| profiling | `spark-1.10.53-forge.jar` | planned | 3.1 MB |
| memory/startup | `modernfix-forge-5.28.9+mc1.20.1.jar` | candidate | 1.0 MB |
| memory | `ferritecore-6.0.1-forge.jar` | candidate | 0.1 MB |
| rendering; plan says test with MTR/Create | `embeddium-0.3.31+mc1.20.1.jar` | candidate | 1.3 MB |
| client map | `xaeroworldmap-forge-1.20.1-1.47.0.jar` | candidate | 1.4 MB |
| MapSyncer for Xaero's World Map: syncs the server's explored map to clients (#71) | `mapsyncer-1.0.5-forge-1.20.jar` | candidate | 0.6 MB |
| London Underground infrastructure; plan: MTR API check | `MTR-London-Underground-Addon-forge-2.2.4+1.20.1.jar` | candidate | 63.8 MB |
| Tube stock (beta); gives the metro class | `MTR-London-Underground-Trains-forge-1.0.5-beta.3+1.20.1.jar` | candidate | 357.2 MB |
| MezzConfig, required by JEI per Modrinth (file tagged beta) | `mezz_config-1.20.1-forge-0.7.3.jar` | dependency | 0.4 MB |
| Just Enough Items | `jei-1.20.1-forge-15.75.0.244.jar` | candidate | 6.6 MB |
| pre-generate chunks | `Chunky-1.3.146.jar` | candidate | 0.3 MB |
| MTR France Addon (~140 MB) | `mtrfranceaddon-forge-2.0.1+1.20.1.jar` | candidate | 139.8 MB |
| Ultra Metro Decorations (beta, ~29 MB) | `UMD0.8.0-BETA-1.20.1-FORGE.jar` | candidate | 28.6 MB |
| Filters API, required by Tianjin Metro per Modrinth | `filters-forge-1.1.0+1.20.1.jar` | dependency | 0.0 MB |
| Tianjin Metro (Modrinth marks alpha) | `Tianjin-Metro-1.1.2.261117+1.20.1.jar` | candidate | 13.7 MB |
| MTR Renfe Addon | `MTR-Renfe-Addon-forge-4.0.2-hotfix.1V+1.20.1.jar` | candidate | 5.9 MB |
| Russian Metro Addon | `MTR-Russian-Metro-Addon-forge-4.0.0-2.0.0+1.20.1.jar` | candidate | 1.2 MB |
| Metro Deco | `metro_deco-1.2.2.jar` | candidate | 0.2 MB |
| Saro's Road Signs (road/urban pack candidate) | `Saros-Road-Signs-Forge-1.20.1-4.17.jar` | candidate | 2.8 MB |
| DragonLib, required by TrafficCraft | `dragonlib-3.0.29+mc1.20.1-forge.jar` | dependency | 2.6 MB |
| Cloth Config, required by Building Wands | `cloth-config-11.1.165-forge.jar` | dependency | 1.2 MB |
| Oculus shaders (needs Embeddium) | `oculus-mc1.20.1-1.8.0.jar` | optional | 2.9 MB |
| TrafficCraft (beta) | `trafficcraft-forge-1.20.1-1.2.0-beta.3.jar` | candidate | 4.8 MB |
| Building Wands | `BuildingWands_3.3.4_release_forge_1.20.1.jar` | candidate | 1.8 MB |
| Xaero's Minimap (MTR European Project) | `xaerominimap-forge-1.20.1-26.6.0.jar` | candidate | 2.2 MB |
| Jade: block/entity overlay (#64) | `Jade-1.20.1-Forge-11.13.3.jar` | client-qol | 0.6 MB |
| Controlling: keybind search and conflicts (#64) | `Controlling-forge-1.20.1-12.0.2.jar` | client-qol | 0.1 MB |
| Searchables, required by Controlling | `Searchables-forge-1.20.1-1.0.3.jar` | dependency | 0.1 MB |
| Mouse Tweaks: inventory dragging/scrolling (#64) | `MouseTweaks-forge-mc1.20.1-2.25.1.jar` | client-qol | 0.1 MB |
| BetterF3: debug overlay (#64) | `BetterF3-7.0.2-Forge-1.20.1.jar` | client-qol | 0.5 MB |
| Just Zoom: adjustable zoom (#64) | `justzoom_forge_3.1.0_MC_1.20.1.jar` | client-qol | 0.4 MB |
| Konkrete, required by Just Zoom | `konkrete_forge_1.8.0_MC_1.20-1.20.1.jar` | dependency | 0.6 MB |
| Screenshot to Clipboard (#64) | `screenshot-to-clipboard-1.0.9-forge.jar` | client-qol | 0.0 MB |
| Better Ping Display: numeric latency (#64) | `BetterPingDisplay-1.20.1-1.1.jar` | client-qol | 0.0 MB |
| British Transport Addon 1.0.0-alpha.7-h3, the official file unmodified, **not loaded as a mod** (client only, in `borderlink/bta-legacy/`): BorderLink reads from it the models and textures BTA beta.3 dropped, so the ~1,370 BTA blocks beta.3 no longer registers all draw (#152, see below) | `BTA-forge-1.0.0-alpha.7-h3+1.20.1.jar` | candidate | 84.9 MB |
| British Transport Addon (#79): British ticket barriers, roundels, clocks, ticket machines, signs; code MIT, textures all rights reserved, Modrinth modpack use permitted | `BTA-forge-1.0.0-beta.3+1.20.1.jar` | candidate | 57.2 MB |
| Syrup Library 0.7.3, required by Syrup Essentials (#148) | `syrup_library-0.7.3+1.20.1-forge.jar` | dependency | 0.8 MB |
| Syrup Essentials 0.7.2, beta (#148): homes, warps, TPA and `/back` for builders (see "Warps, homes and teleporting") | `syrup_essentials-0.7.2.jar` | candidate | 0.2 MB |
| Fusion 1.3.17 (#208): connected textures for resource packs; client only; all rights reserved, pinned from Modrinth like the other mods | `fusion-1.3.17-forge-mc1.20.1.jar` | client-qol | 1.2 MB |
| Paladin's Furniture 1.5.0 (#209): modern furniture; its bathroom pieces (toilet, sink, bathtub, shower head and handle, mirrors, towels, toilet paper) are the station-washroom fixtures; no needs or hygiene mechanic; LGPL-3.0 code, Polyform Shield assets; both sides required (it adds blocks) | `paladin-furniture-mod-1.5.0-forge-mc1.20.1.jar` | candidate | 6.3 MB |

### Mods only on CurseForge (installed by `install-extras.sh`)
The `.mrpack` format only allows downloads from a few hosts, and some of these are all-rights-reserved, so they are fetched from CurseForge's CDN to your own machine
and checked against a pinned SHA-256. After the Prism import, run (instance folder: right-click the instance, Folder, Minecraft Folder):
```
sh modpack/install-extras.sh "/path/to/instance/minecraft"
```
| Mod | File | Role | Size |
|---|---|---|---|
| Create Schematic Preflight | `create-schematic-preflight-1.20.1-1.0.0.jar` | planned/candidate: schematic preview | 0.0 MB |
| Realistic Elevators and Escalators | `Modern-Elevators-Escalators-1.20.1-1.0.1.jar` | optional: vertical circulation | 18.6 MB |
| Saro's Road Blocks | `Saros-Road-Blocks-Forge-1.20.1-5.16.jar` | candidate: roads and markings | 1.9 MB |
| JINZAI Street Props | `JINZAI_Street_props-Forge-1.20.1-1.1.5.jar` | candidate: street fixtures | 3.1 MB |
| Mishang Urban Construction (Forge port) | `Mishang-Urban-Construction-1.20.1-1.6.5-Forge.jar` | candidate: markings, railings | 6.7 MB |
| Signs & Signals | `signssignals-1.20.1-0.2.0.jar` | candidate: signs and traffic infrastructure | 1.9 MB |

Each entry in `extras.json` carries a `server` side (`required` / `optional` / `unsupported`, same meaning as the `.mrpack` `env`); `unsupported` needs a `server_why`, and
`build_mrpack.py --check` enforces both. **Mishang Urban Construction is `unsupported`**: 1.6.5 loads `net.minecraft.client.renderer.RenderType` during mod construction and a dedicated
server refuses to start (#47). It stays pinned for client/single-player, but its blocks do not exist on a shared server. For a dedicated server run
`sh modpack/install-extras.sh --server "/path/to/server"`, which skips client-only files. The other five are `optional`: a server reached `Done` with them loaded (#47 report), but
none was tested individually. **Not tested by this change:** a dedicated-server boot with `--server` (needs the test box).

### Client QoL suite (#64)
Nine client-only files; design in [`docs/design/client-qol-suite.md`](../docs/design/client-qol-suite.md). The QoL additions do not change the server file set (25 files with MapSyncer; previously 24), so nothing is
added to a server and the server needs no policy change. Exact pins come from Modrinth (`build_mrpack.py --resolve`, SHA-1/512 recorded in `third-party.json`).
Jade: Modrinth says server optional (it shows extra detail when installed on the server); it is forced to `unsupported` here because the pack must not require a server install, so block and mod identification are the client-side baseline.
Konkrete (needed by Just Zoom) is `unsupported` for the same reason (Modrinth: unknown/optional). BetterF3 reuses the pack's existing Cloth Config (`>=11.0.0`; pinned 11.1.165), whose `server: required` is unchanged.
Licences: all MIT/BSD/Apache/LGPL-style except Jade (CC-BY-NC-SA-4.0) and Just Zoom (DSMSLv3.1); they are fetched from Modrinth, not redistributed from this repo's source tree.
Left out: ShulkerBoxTooltip, AppleSkin and Better Advancements (low value for a creative building project; each would add a dependency or UI change), Zoomify (no 1.20.1 Forge build), OK Zoomer (all rights reserved).
**Verified offline:** every new jar's SHA-1 matches the pin; every mandatory `mods.toml` dependency (Forge >=47, Minecraft 1.20.1, Searchables, Konkrete, Cloth Config) is present in the pack at a satisfying version.
**Not tested (needs a person with a client):** launching the client with these mods, Jade on BorderLink/MTR/Create blocks, keybind conflicts (Just Zoom default key vs the pack), F3, zoom, screenshot-to-clipboard,
Embeddium/Oculus with shaders on and off (#59), joining the existing server without the mods installed server-side, macOS and Windows. Remove them by deleting those nine jars from `mods/`; nothing in a world depends on them.

### Resource packs (81; all enabled by the shipped `options.txt`)
| Note | File | Plan status |
|---|---|---|
| Fusion Connected Glass 1.0.1 (#208): clear, stained and tinted glass and panes join across neighbours; needs Fusion; all rights reserved | `Fusion Connected Glass v1.0.1 for Minecraft 1.20-1.21.8.zip` | client-qol |
| Fusion Connected Blocks 1.1.0 (#208): connected textures for many vanilla building materials; needs Fusion; all rights reserved | `Fusion Connected Blocks v1.1.0 for Minecraft 1.20-26.2.zip` | client-qol |
| intercity | `IET Pack v1.0.zip` | candidate |
| international high-speed | `BR_Class_373_TGV_TMST_MTR4.zip` | candidate |
| regional/intercity | `Class 180 MTR4.zip` | candidate |
| commuter EMU (hotfix file) | `mtr4_great_british_railways_387_pack_hotfix.zip` | candidate |
| tram | `Manchester_MetroLink_M5000.zip` | candidate |
| tram appearance | `Modular Tram Tracks.zip` | candidate |
| Eurostar 345 | `Eurostar_345.zip` | candidate |
| Class 755 (Greater Anglia bi-mode FLIRT; MIT) | `class75 5.zip` | candidate |
| British FLIRTs: Class 745/755 Greater Anglia and Class 231 (MIT) | `lert-flirts.zip` | candidate |
| UK LED PIDS for JCM (CC BY 4.0, needs Joban Client Mod) | `UK_LED_PIDS_Pack_v1.zip` | candidate |
| Class 67 (~44 MB) | `MTR4_BR_Class_67.zip` | candidate |
| Mark 2 coaches for the HST/Class 67 set | `MTR_BRMark_srt_4.0_251214.zip` | candidate |
| UK train announcements (Custom World Project extension) | `CWP Extension - Announcements.zip` | candidate |
| GWR 387 (file tagged 1.18-1.21, not exactly 1.20.1) | `mtr4_great_western_railway_class_387.zip` | candidate |
| Class 323 (file tagged up to 1.19.4) | `BR Class 323.zip` | candidate |
| Metrolink T-68 (older tram) | `MetroLink_t68.zip` | candidate |
| World Tram Pack 2.0.0 alpha-5 (465 MB, alpha) | `WTP 2.0.0 alpha-5.zip` | candidate |
| JR East E131 (MTR European Project) | `JR_East_E131_Series_v1.5.zip` | candidate |
| e5_shinkansen_exterior_test: Shinkansen E5 (test release) | `e5_shinkansen_exterior_test.zip` | candidate |
| DEWON-N700_&_Kamome-4.0-MTR4: Shinkansen N700 | `DEWON-N700_&_Kamome-4.0-MTR4.zip` | candidate |
| SCR Class 730 MTR4 3.0: Class 730 | `SCR Class 730 MTR4 3.0.zip` | candidate |
| Class 720 Greater Anglia - Skywalker_6517: Class 720 Greater Anglia | `Class 720 Greater Anglia - Skywalker_6517.zip` | candidate |
| Class 720 C2C - Skywalker_6517: Class 720 c2c | `Class 720 C2C - Skywalker_6517.zip` | candidate |
| BR_Class_350: Class 350 | `BR_Class_350.zip` | candidate |
| class_345_official_release (May24): Class 345 | `class_345_official_release (May24).zip` | candidate |
| London_Underground_345: Class 345 (London Underground) | `London_Underground_345.zip` | candidate |
| DLR_B90_Stock_trains_04: DLR B90 (automated metro) | `DLR_B90_Stock_trains_04.zip` | candidate |
| smb112x's CAF Urbos 3 Pack: CAF Urbos 3 tram | `smb112x's CAF Urbos 3 Pack.zip` | candidate |
| Thadanorka Cargo Pack: freight | `Thadanorka Cargo Pack.zip` | candidate |
| American Heavy Freight Pack: heavy freight | `American Heavy Freight Pack.zip` | candidate |
| Russian metro: Moscow Metro 81-717/714 and refurbished variants, 42 vehicles (#108; textures MIT, motor sounds all rights reserved) | `81-717 BETA.zip` | candidate |
| Russian suburban EMU: EP2D, 10 vehicles in 2 liveries (#108; all rights reserved; 3 blocks wide, built for 7-block catenary and low platforms) | `ep2d_main.zip` | candidate |
| UK Signs [MTR 3/4] (#79); licence Apache-2.0 | `UKSigns V4.0 beta-1.1.zip` | candidate |
| World PIDS-Pack [MTR 4/JCM] (#79); licence LicenseRef-See-Terms-of-Use-in-Description | `World_PIDS-Pack-221.zip` | candidate |
| MTR: Curved Platform (#79); licence MIT | `Curved_Platform_Pack-2.0.0.zip` | candidate |
| [MTR4/JCM] British Rail Class 390 'Pendolino' (#79); 40 vehicles; licence CC-BY-NC-SA-4.0 | `BR_Class390_MTR4.zip` | candidate |
| [MTR4] British Rail Class 68 (#79); 6 vehicles; licence CC-BY-NC-SA-4.0 | `Class68_MTR4.zip` | candidate |
| [MTR3/4] British Rail Class 158 Express Sprinter (#79); 10 vehicles; licence CC-BY-NC-SA-4.0 | `British_Rail_Class_158_MTR4.zip` | candidate |
| [MTR3/4] Avanti West Coast BR Class 221 Super Voyager (#79); 6 vehicles; licence CC-BY-NC-SA-4.0 | `Avanti West Coast Super Voyager.zip` | candidate |
| [MTR3/4] InterCity 225 (Class 91 + Mark 4 Coaches + DVT) (#79); 75 vehicles; licence CC-BY-NC-SA-4.0 | `intercity_225_class_91.zip` | candidate |
| [MTR4] Mark5a 'Nova 3' Set (#79); 3 vehicles; licence CC-BY-NC-SA-4.0 | `Mark5a 'Nova 3' Set MTR4.zip` | candidate |
| c2c Class 357 Electrostar Pack [MTR4] (#79); 19 vehicles; licence CC-BY-SA-4.0 | `c2c_class_357s_v1_2.zip` | candidate |
| SouthEastern Class 375/376/377 Electrostar Pack [MTR4] (#79); 111 vehicles; licence CC-BY-SA-4.0 | `mtr4_southeastern_electrostar_pack.zip` | candidate |
| [MTR3/4] British Rail Class 165 (#79); 9 vehicles; licence MIT | `165pack.zip` | candidate |
| The Turbostar Class 168/170/171/172 DMU Pack [MTR4] (#79); 212 vehicles; licence CC-BY-SA-4.0 | `mtr4_turbostar_168_170_171_172_pack.zip` | candidate |
| [MTR4] British Rail Class 395 Javelin (#79); 13 vehicles; licence LicenseRef-MTR-Resource-Pack-Terms-of-Use | `MTR4_BR_Class_395_Javelin.zip` | candidate |
| [MTR4] British Rail Class 142 Pacer (#79); 2 vehicles; licence LicenseRef-MTR-Resource-Pack-Terms-of-Use | `MTR4_Pacer_Class142.zip` | candidate |
| [MTR4]BR Class 360 EMR (#79); 10 vehicles; licence CC-BY-NC-SA-4.0 | `MTR4_BR_Class360_srt_260823.zip` | candidate |
| [MTR4] Class 777 (#79); 5 vehicles; licence LicenseRef-MTR-Resource-Pack-TOU | `Class 777.zip` | candidate |
| [MTR4] London Underground Piccadilly Line 2024 Tube Stock (#79); 8 vehicles; licence LicenseRef-All-Rights-Reserved | `London Underground Piccadilly Line 2024 Tube Stock (New Tube For London)-Skywalker_6517 - Version 2.zip` | candidate |
| [MTR4] London Underground 1995 Stock Refurbished (#79); 3 vehicles; licence CC-BY-ND-4.0 | `Updated 1995TS Refurbished V3.zip` | candidate |
| London Underground Piccadilly Line 1938 stock for MTR mod (#79); 1 vehicle (MTR 3 format, converted by MTR 4); licence LicenseRef-All-Rights-Reserved | `ltm_1938_stock_by_skywalker.zip` | candidate |
| British Rail Class 80x Livery Pack (#79); 9 vehicles (MTR 3 format, converted by MTR 4); licence CC-BY-SA-4.0 | `British Rail Class 80x Livery Pack [1.0].zip` | candidate |
| [MTR3/4] British Rail Class 458 (#79); 2 vehicles (MTR 3 format, converted by MTR 4); licence MIT | `swt_458.zip` | candidate |
| Minecraft Transit Railway - DLR B07 Stock (#79); 2 vehicles (MTR 3 format, converted by MTR 4); licence CC-BY-SA-4.0 | `DLR B07 Stock v1.0.zip` | candidate |
| [MTR] British Rail Class 331 (#79); 1 vehicle (MTR 3 format, converted by MTR 4); licence MIT | `class_331_pack.zip` | candidate |
| [MTR3/4] British Rail Class 378 Capitalstar (#79); 2 vehicles (MTR 3 format, converted by MTR 4); licence MIT | `class_378.zip` | candidate |
| Retextured LU 1972 Stock (#79); 1 vehicle (MTR 3 format, converted by MTR 4); licence MIT | `lu1972stockv2.zip` | candidate |
| Southwestern Railway Class 455 Pack for MTR (#79); 2 vehicles (MTR 3 format, converted by MTR 4); licence LicenseRef-All-Rights-Reserved | `swr_class_455_pack.zip` | candidate |
| Metropack MTR (#79 Europe/Russia); 72 vehicles; licence LicenseRef-All-Rights-Reserved | `MP_MTR4_1.0.0.zip` | candidate |
| [MTR/NTE] International MetroPack (#79 Europe/Russia); 6 vehicles; licence LicenseRef-All-Rights-Reserved | `[MTR4.0.4] MP Moscow Monorail 1.0.zip` | candidate |
| [MTR/NTE] DB Train Pack (#79 Europe/Russia); 7 vehicles; licence LicenseRef-All-Rights-Reserved | `DB train pack v1.0 beta.zip` | candidate |
| BVGPack [MTR] (#79 Europe/Russia); 15 vehicles; licence LicenseRef-All-Rights-Reserved | `BVGPack v1.0 (MTR4).zip` | candidate |
| MTR U-Bahn Wien Pack (#79 Europe/Russia); 34 vehicles; licence LicenseRef-All-Rights-Reserved | `JSC U-Bahn Wien Pack BETA 3.zip` | candidate |
| [MTR/JCM] S-Bahn Pack (#79 Europe/Russia); 34 vehicles; licence LicenseRef-All-Rights-Reserved | `Sbahn Zug Pack v2.1 Hotfix.zip` | candidate |
| MTR Austrian Express Collection 1 Pack [BETA Phase] (#79 Europe/Russia); 29 vehicles; licence LicenseRef-All-Rights-Reserved | `Austrian Express Collection 1 Pack [BETA 2.2].zip` | candidate |
| [MTR] Berlin GI1E (#79 Europe/Russia); 10 vehicles; licence CC-BY-NC-SA-4.0 | `BVG_GI1E_V1.0.zip` | candidate |
| [MTR4] NMBS/SNCB I6 and I10 EUROFIMA Coaches (#79 Europe/Russia); 2 vehicles; licence CC-BY-NC-SA-4.0 | `SNCB_I6_I10_Coaches.zip` | candidate |
| [MTR] Dutch and German Platforms (#79 Europe/Russia); licence CC-BY-NC-SA-4.0 | `dutchandgermanplatformpack.zip` | candidate |
| [MTR4] Frankfurt U-Bahn Bombardier U5 Pack (#79 Europe/Russia); 9 vehicles; licence CC-BY-NC-SA-4.0 | `Bombardier U5 FGV Pack Release 1.zip` | candidate |
| [MTR4] DART SLRV (#79 Europe/Russia); 4 vehicles; licence GPL-3.0-or-later | `DART SLRV v1.10.zip` | candidate |
| [MTR4] Siemens Vectron & FlixTrain Rolling Stock (#79 Europe/Russia); 5 vehicles; licence CC-BY-NC-SA-4.0 | `MTR4_Siemens_Vectron_&_FlixTrain_Rolling_Stock.zip` | candidate |
| [MTR4] DB Signs Pack (#79 Europe/Russia); licence MIT | `DB_signs_pack_V1.0-fix.zip` | candidate |
| [MTR4] DB Retextured Trains (#79 Europe/Russia); 11 vehicles; licence MIT | `MTR4_DB_retextured_trains_V1.0.zip` | candidate |
| [MTR4] China High-speed Railway Trains (Pack 1) (#79 China high speed, Fuxing family: CR400AF/BF, CR450AF/BF, CR300AF/BF, CR200J); 80 vehicles; licence MIT (recoloured from Soodari's and dewon2301's Modrinth models, per its description) | `pack.zip` | candidate |
| [MTR4] China High-speed Railway Trains (Pack 2) (#79 China high speed, Hexie family: CRH1A/B/E, CRH2A/C/E/G, CRH3A/C, CRH5A/E, CRH380A/B/C/D); 44 vehicles; licence MIT (recoloured from Soodari's and dewon2301's Modrinth models, per its description) | `PackA.zip` | candidate |
| [MTR] TGV IRIS 320 (#79 Europe/Russia); 16 vehicles; licence CC-BY-NC-SA-4.0 | `DEWON-TGV_IRIS320-1.0-MTR4.zip` | candidate |
| [MTR4] Iarnród Éireann Class 22000 (#79 Europe/Russia); 3 vehicles; licence MIT | `IE22K V2.zip` | candidate |
| [MTR3/4]Srt European Continental Trains (#79 Europe/Russia); licence CC-BY-NC-SA-4.0 | `MTR_srteuropean_continental_base_4.0_260327.zip` | candidate |

### British Transport Addon: every block (#152)
BTA 1.0.0-beta.3 ships a blockstate for about 1,590 blocks but registers about 200; the other ~1,370 (UK road and rail signs on posts in
four pole finishes and four angles, car-stop and speed boards, bollards, bus shelters, brick walls, shop and forecourt signs) exist in no
creative tab and in no world. When BTA is installed, BorderLink registers each of them under BTA's own `jta` ids (a block BTA registers
itself is left alone) and they appear in the creative tab **British Transport Addon: more signs and street furniture**. Their art comes
from the player's own official BTA files, assembled at run time by a built-in client pack (`BorderLink: British Transport Addon completion`):
the installed beta.3 jar, and the unmodified alpha.7-h3 jar above (the last release that still had most of the models). The recipe
(`src/main/resources/data/borderlink/bta_completion.json`, generated by `scripts/bta_completion/build_recipe.py`) records, for each
missing file, where it comes from: a file only alpha.7 has; a texture BTA's model names under the wrong folder, case or `-`/`_`; a sibling
pole colour's model; the base model turned to 22.5, 45 or 67.5 degrees, as BTA's own angled models are; or an item model pointing at its
block model. The 30 or so files that exist in no BTA release at all (two wall parents, four bus-shelter bays, a double bollard, two sign
faces, five textures) are BorderLink's own art (`scripts/bta_completion/own_art.py`). Without the alpha.7 file (for example a hand-built
instance), a warning is logged and the blocks whose art only alpha.7 has draw as missing models.

The same recipe also repairs BTA's own blocks: 1,776 element rotations with only an angle (Minecraft refuses those models), faces left on
`#missing`, unset texture variables, textures outside the block atlas, angled models that never turned (the roadwork barriers), and
blockstates that leave states without a model or name a property the block lacks. In a client audit every one of the 1,579 `jta` blocks
and 1,583 items draws with real models and textures ([evidence](../docs/evidence/bta-completion/README.md)).

### Deliberately not included
- **Terralith 2.5.4**: optional terrain generation; the #31 client A/B test reproduced broken Superflat with it enabled. Keep it disabled for flat worlds; do not remove from existing Terralith worlds without backup and migration assessment.
- **DEWON-TGV_Duplex_PBKA_2.0.zip and DEWON-TGV_M-1.2-MTR4.zip** (removed in #25, re-added by #79, removed again below): every vehicle in them (89 + 23 ids) is also defined by the pinned MTR France Addon 2.0.1, which ships the same TGVs repackaged into `tgv_duplex/` and `tgv_m/` folders. Same ids, names and models; only file paths and the BVE sound base differ. Both together produced 112 `MTR Vehicle resource contains duplicated id` warnings. All 1,312 model/texture/properties references of those 112 definitions resolve inside the France Addon jar, so removing the packs loses no id and no file it needs. Not compared in game: the sound base differs (`tgv` in the addon vs `tgv_duplex` / `tgv_m` in the packs), and one Duplex livery uses a differently named texture file.
- **The same Duplex and TGV M packs again, plus `DEWON-TGV_PSE_&_postal-3.1.zip`, `DEWON-TGV_Atlantique_thalys-3.0-MTR4.zip` and `Speed_Rabbit_MP05_v2.0.1.zip`** (#79 had re-added all five after #25; removed again): all 258 vehicle ids in them (60, 89, 80, 23 and 6) are also defined by the pinned MTR France Addon 2.0.1, which carries the same trains repackaged into `tgv_pse/`, `tgv_duplex/`, `tgv_atlantique/`, `tgv_m/` and `mp05/` folders (read from each pack's `mtr_custom_resources.json` against the jar). A real-client launch printed about 410 `MTR Vehicle resource contains duplicated id` lines for them, and MTR does not say which copy it keeps. With the packs gone the France Addon's copy is the only one. What differs is packaging: file paths and the BVE sound base (`tgv_pse` vs `tgv`, `mp05` vs `a_train`), and the Addon's MP 05 is a modified build (15.45 m long against 15 m, bogies at ±5.5 against ±5, "(F)" in its names). Not compared in game. `DEWON-TGV_IRIS320-1.0-MTR4.zip` stays: its 16 ids are not in the France Addon.
- **`World_PIDS-Pack-200.zip` and `UKSigns v4.0 beta-1.0.zip`**: superseded by `World_PIDS-Pack-221.zip` (contains every preset of 200) and `UKSigns V4.0 beta-1.1.zip` (beta-1.0 also ships a `.git` folder), which stay in the pack. Each pair defines the same JCM PIDS presets, and a real-client launch logged 71 `Custom preset already added` errors for them (65 and 6).
- **Five resource packs listed twice** (`BR_Class390_MTR4`, `MTR_srteuropean_continental_base_4.0_260327`, `Class 777`, `MTR4_BR_Class360_srt_260823`, the Piccadilly Line 2024 stock): the earlier of each pair, from the All The Trains list, is removed; the later entry, the same file and hash with its licence note (#79), stays.
- **`[MTR 4] Metro 777.zip`** (removed in #25): defines the same 5 `class_777_*` ids as `Class 777.zip` at the same file paths, but 14 of its 15 files differ (different models, textures and properties), so it is a different build of the same train, not a copy. With both enabled MTR may take a definition from one and the files from the other. `Class 777.zip` is kept because it declares `pack_format` 15 (what 1.20.1 expects; the Metro build declares 22 and had to be force-listed in `incompatibleResourcePacks`). That choice is not based on how the two look; to prefer the Metro build instead, swap which entry is in `pack.json`.
- **CityMod**: tested: on its own it overflows the block texture atlas (32768x16384, over the 16384 limit) in this pack and crashes the client at startup; the plan also asks for one coherent road palette
- **Nemo's Transit Expansion**: its own page says it is not compatible with MTR 4 (it references MTR 3 classes and crashes MTR 4.0.5 at startup, reproduced); World Tram Pack 2.0.0 for MTR 4 lists it as incompatible, so the two are consistent without it
- **World Tram Pack 1.2.5f and older**: the MTR 3 / Nemo's Transit Expansion line; superseded here by 2.0.0 alpha-5
- **ICE 3neo/Velaro, CR400, Eurostar e320, HS2-style stock, Class 196/197, Citadis/Avenio**: searched again on 14 December 2026 (Modrinth by class and common names, GitHub; CurseForge search is closed to scripts): no MTR 4 pack for any of them. The installed Eurostar 345 is a reskin of the Elizabeth line 345 in the e320 livery, not a Velaro. These stay genuine gaps for original model work (#80).
- **Found, loads, not pinned (rights need an owner decision)**: Class 195 (CC-BY-NC-SA-4.0; an MTR 3-era pack that MTR 4.0.5 loads as 24 vehicles when forced as incompatible), CRH3C ICE 3 (all rights reserved, a secondary creation, 4 vehicles), SNCF PIDS 0.2 (CC-BY-NC-4.0, beta; one of its 7 presets fails on a missing include, the other 6 load). **Already covered:** the installed N700 pack (DEWON N700 & Kamome 4.0) includes the N700S; Class 745/755 FLIRT, Class 195 and the UK LED PIDS are now found (above).
- **Simple Voice Chat, Sound Physics Remastered**: multiplayer/audio extras; no value in local single-player (Simple Voice Chat is all-rights-reserved)
- **Create Pattern Schematics' and the rest of the 426 packs in All The Trains MTR 5.1.0**: that modpack is 9.3 GB of resource packs; only items the plan names or lists as research targets were taken
- **Fabric-only content (All The Trains' Fabric mods, Iris, Lithium, etc.)**: not applicable to Forge 1.20.1

## Server use: which files a server gets (`env` in the `.mrpack`)
Every file in `modrinth.index.json` carries `env` (`client` and `server`, each `required` / `optional` / `unsupported`). A server installer that honours it skips every file whose
`server` is `unsupported`. It used to be `unsupported` on every file (#39), so a server built from the pack received no mods. The client side is always `required` (this is the client
distribution). The server side now comes from `build_mrpack.py --resolve`, in this order: an explicit `"env"` on the `pack.json` entry (with an `"env_why"`), then `unsupported` for
resource packs (a dedicated server never loads them), then the Modrinth project's `server_side`. Modrinth `unknown` fails the resolve until an entry says what it is. The BorderLink jar
is in `overrides/mods/` (not the index), so it goes to a server as an override.

| Server side | Count | Mods |
|---|---|---|
| `required` | 23 | MTR, Create, Station Decoration, JCM, Create: Pattern Schematics, WorldEdit, MTR London Underground Addon, MTR France Addon, Ultra Metro Decorations, Tianjin Metro, MTR Renfe Addon, Russian Metro Addon, Metro Deco, Saro's Road Signs, Paladin's Furniture, DragonLib, Cloth Config, TrafficCraft, Building Wands, MapSyncer for Xaero's World Map, British Transport Addon, Syrup Library, Syrup Essentials |
| `optional` | 6 | spark, ModernFix, FerriteCore, Chunky, JEI, MezzConfig |
| `unsupported` | 16 | Embeddium, Oculus, Fusion, Xaero's World Map, Xaero's Minimap, Filters API, MTR London Underground Trains, and the nine client QoL files (Jade, Controlling, Searchables, Mouse Tweaks, BetterF3, Just Zoom, Konkrete, Screenshot to Clipboard, Better Ping Display) |
| resource packs | 81 | all `unsupported` |

Several values are **not** Modrinth's, each set in `pack.json` with its reason: WorldEdit (Modrinth: unknown both sides; set required), Cloth Config (Modrinth: server optional; Building Wands' `mods.toml`
declares it mandatory on both sides, so required), and the two Xaero mods (Modrinth: server optional; client-only here, so unsupported). Filters API stays `unsupported` on purpose: Tianjin Metro's `mods.toml`
declares it with `side=CLIENT`. DragonLib carries its own Architectury through jar-in-jar, so none is needed alongside it.

**MapSyncer for Xaero's World Map (#71)** has an explicit environment override (Modrinth: both sides optional; set `required` on both). Its server half sends the explored map to clients, which
need Xaero's World Map 1.40.11+ (the pack has 1.47.0; the server needs no Xaero). Its jar declares only Forge and Minecraft as dependencies and registers its network channel with `acceptMissingOr(...)`
(read from the class files), so a client or server without it should still handshake, but **that was not tested**: the live server once refused a client over missing mods, so install it on the live server only after coordinating the updated client pack with all players. Verified: SHA-1 matches the pin; a dedicated Forge 1.20.1-47.4.28 server with the pack's 25 server files plus the BorderLink jar reached `Done (...)` and logged
"MapSyncer server handlers registered". Not tested: a client syncing a map, large-world cost, and a client lacking the mod joining. Modrinth lists the licence as LGPL-3.0-only but the jar's `mods.toml` says GPL-3.0. It is days old; its page asks for bug reports on beta behaviour.

`python3 modpack/build_mrpack.py --check [file.mrpack]` (offline; run in CI) fails if any env is invalid, a resource pack is server-supported, a slug in `pack.json`'s `server_required` is not
server-required, or, given a built `.mrpack`, its index differs from `third-party.json`.
**Not tested:** no server was booted from this pack. The values come from Modrinth's metadata and from reading the jars' `mods.toml`; in particular MTR London Underground Trains is client-only only
because Modrinth says so. An installer may treat `optional` as "include" or "skip"; that choice is the server builder's.

### BorderLink's own packs (included, on by default)
The pack carries BorderLink's ten own resource packs in `resourcepacks/`, all **enabled** above the MTR packs: the first-run `options.txt` enables them on a new instance, and on an existing one the mod adds each pack to the selected list once, at the next launch (`config/borderlink-packs.json` records which were offered). A pack you switch off in
**Options → Resource Packs** stays off; nothing breaks if they are off. A newer version of a pack replaces the older file in your selection.

| File | What it adds | Notes |
|---|---|---|
| `borderlink-gbr-<version>.zip` | GBR Class 800, 387 and 730 rolling stock ([guide](../docs/guides/gbr-fleet.md)) | Native MTR pack |
| `borderlink-mtr-signs-<version>.zip` | Bilingual border and station signs in MTR's sign block ([guide](../docs/guides/mtr-border-signs.md)) | Icons from the owner-supplied AI sheet; rights not established (`assets-src/ai-icons/PROVENANCE.md`) |
| `borderlink-totems-<version>.zip` | 14 national welcome and border totems for MTR's Decoration Object ([guide](../docs/guides/national-totems.md)) | |
| `borderlink-railway-<version>.zip` | Overhead line masts, contact wire spans and platform sector markers for MTR's Decoration Object ([guide](../docs/guides/railway-equipment.md)) | |
| `borderlink-fleet-<version>.zip` | Original MTR 4 trains: Eurostar e320 (Class 374), West Midlands Railway Class 196, Transport for Wales Class 197, Nottingham Citadis 302 tram, HS2 Class 895 ([guide](../docs/guides/fleet.md)) | Drawings: GB Trains, gbtrains.uk, CC BY 4.0; HS2 nose texture: Render: Hitachi Rail, CC BY 3.0 |
| `borderlink-sign-objects-<version>.zip` | 592 static wayfinding signs for MTR's Decoration Object: suspended 6/8/10, wall panels, vertical blades, modular rows and tiles, 8 national palettes ([guide](../docs/guides/sign-objects.md)) | |
| `borderlink-station-ads-<version>.zip` | Six original station adverts for Tianjin Metro's PIDS ([guide](../docs/guides/station-advertising.md)) | Needs the Tianjin Metro addon |
| `borderlink-pids-<version>.zip` | Live departure-board presets for JCM PIDS ([guide](../docs/guides/station-boards.md)) | Needs **scripting** on in JCM's config |
| `borderlink-announcements-<version>.zip` | Seven national chimes, 21 spoken EN/FR/DE PA announcements & 6 JCM live PA presets ([guide](../docs/guides/station-announcements.md)) | Enabled alongside `CWP Extension - Announcements.zip`; JCM presets need **scripting** on |

They are built from `resourcepacks/` by `scripts/packs/build_zips.py`, which validates each pack (pack_format 15, JSON, every referenced
texture, model, script and sound present, no stray files) and writes reproducible ZIPs. Main builds also publish the resource-pack ZIPs and a
`SHA256SUMS` beside the jar and `.mrpack`. To uninstall, disable them or delete them from the instance's `resourcepacks/`.

## Warps, homes and teleporting (#148)
**Syrup Essentials 0.7.2** (with Syrup Library 0.7.3) adds warps, homes, TPA and `/back`. It is server-side, English, and comes from Modrinth, so it installs with the normal import; nothing else is needed.

| Command | Who | What |
|---|---|---|
| `/setwarp <name>`, `/delwarp <name>` | operators | save or remove a shared warp at your position |
| `/warp <name>`, `/listwarps` | everyone | go to a warp, list warps |
| `/sethome [name]`, `/home [name]`, `/delhome`, `/listhomes` | everyone | your own homes |
| `/tpa <player>`, `/tpahere <player>`, `/tpaccept`, `/tpdeny` | everyone | teleport requests |
| `/back`, `/spawn`, `/rtp` | everyone | previous position, world spawn, random spot (overworld only) |
| `/homefor`, `/jump`, `/tpx <dimension>` and others | operators | builder tools |

Warps record the dimension and the exact position, so a warp in the Nether takes you to the Nether. They are stored in the world folder (`syrup_essential_data/`), and the settings are in `config/syrup_essentials.json5` (hot-reload with `/syrupessentials:reload`).

**Teleporting is not a border crossing.** Everyone can `/warp`, `/home`, `/tpa` and `/back` by default, and BorderLink records crossings only at gates, so these commands go around a border. That suits a private creative server where everyone is a builder. On a server with ordinary passengers, switch the ones you do not want off in the config (`teleportation.warp.enabled`, `home.enabled`, `tpa.enabled`, `back.enabled`, `rtp.enabled`, all `false`), or install LuckPerms and take away the `syrup_essentials.command.<command>` permissions. BorderLink adds nothing of its own here, as the issue asked.

**Checked:** the SHA-1 of both jars matches the pin; Syrup Essentials' `mods.toml` requires Syrup Library 0.7.3 or newer, which is the pinned one; and in a dev client with both jars, the commands answered in English, a warp made in the Nether was saved with `dim: "minecraft:the_nether"` and its coordinates, and `/setwarp`, `/delwarp`, `/jump`, `/tpx`, `/fly` and `/homefor` were not available to a non-operator. **Not tested:** a dedicated server boot, a restart (the saved warp file was read, not reloaded), `/listwarps` output (nothing was captured), LuckPerms, and the config switches.

**Risks.** Syrup Essentials is marked beta and is small: the GitHub repo dates from October 2025, the Modrinth project from January 2026, with 3.5k downloads, two committers and one star; the 0.6 to 0.7 releases are all from December 2026. Its licence is the source-available Responsive Source License (the pack only links to it, it is not redistributed). **Code review (15 December 2026, static, of the pinned jars):** both jars were disassembled and scanned. Syrup Essentials' only network use is one HTTPS GET to Mojang's own session server (`sessionserver.mojang.com/session/minecraft/profile/<uuid>`, UUID only, no headers or body) to resolve an offline player's name; the published source at the same commit (`fcfcdff`, 11 December 2026) has exactly that one network use and nothing else. Neither jar starts processes, loads classes dynamically, opens sockets, reads environment variables or is obfuscated. Syrup Library has no network code at all; its one reflection call finds a vanilla attribute-modifier method by signature, its six mixins (chat, command execution, display and tab names, game mode, `/tp`) match the documented features, it writes no files, and it reads only config files. File writes in Essentials are limited to its own `syrup_essential_data/` folder in the world. The embedded JSON5 parser is byte-identical to the official Maven Central `json5-java-3.0.0` and the rest of the Library's API jar is a relocated copy of the Adventure text library. **Limits:** this is a read of the bytecode, not a security audit; the Library's source was not diffed against its jar; and a later update could change any of this, so do not bump the pin without repeating the check. **Why not the others:** FTB Essentials is CurseForge-only and all-rights-reserved, so it cannot be in a plain import (and a separate install script is not acceptable); Simple Warp TPA Home Back (CC0) was tried and rejected because its chat messages are hard-coded Chinese.

## Recommended settings on a Mac (Instance → Settings → Java; an `.mrpack` cannot carry them)
- Memory: 1024 MB min, **6144 MB max on a 16 GB Mac** (4096 on 8 GB). Create plus MTR plus many mods needs more than vanilla.
- JVM arguments: `-XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:+DisableExplicitGC -XX:+ParallelRefProcEnabled -XX:G1HeapRegionSize=8M`
- The pack ships `options.txt` (render distance 10, 120 fps cap, the train resource packs enabled). Prism only applies it if the
  instance has no `options.txt` yet.

## Status (honest)
Tested by launching the real Forge 1.20.1-47.4.28 client with exactly this file set and the shipped `options.txt` (portablemc, Java 17,
Linux container, software OpenGL, offline user, 6 GB heap). **This is not Prism and not a Mac.**
- Passed: the full set (41 mods, 37 resource packs, plus the 6 CurseForge-only jars) boots to the main menu in ~45 s on software GL with no crash;
  a Creative world creates, saves, quits and reloads; BorderLink's Passport item renders; the MTR dashboard opens; Create blocks and the
  Schematicannon place and render; 8 blocks from the added road/station mods placed and rendered; Xaero's Minimap and World Map load; JEI,
  Embeddium and ModernFix coexist with MTR and Create; all 37 packs stay enabled after startup. (That run predates the removal of three duplicate packs above: the 34-pack set was checked statically, see `docs/audit/modpack-playtest-13dec.md`, but not relaunched.)
- Found and fixed by testing: (1) Minecraft 1.20.1 silently strips resource packs whose `pack_format` is not 15 from `options.txt`; the pack
  lists exactly the mismatched ones under `incompatibleResourcePacks` (measured per pack, recorded in `pack.json`; listing a compatible
  pack there would drop it). (2) Nemo's Transit Expansion crashes MTR 4.0.5 at startup (it targets MTR 3) and was removed; World Tram Pack 2.0.0 is
  its MTR 4 line. (3) CityMod alone overflows the block texture atlas (32768x16384 > 16384) and crashes the client, so it is excluded.
- Known upstream defects seen in the log: the BTA beta.3 upstream model gap recorded in #27 is repaired at runtime by BorderLink's BTA completion (see above); inventory audit of the rest: MTR Renfe Addon 92 of 169 items and MTR France Addon 69 of 281 items have broken item models or textures, Saro's Road Signs 15 of 111, TrafficCraft 5 of 70 (static audit, partly spot-checked in game; re-run on 14 December with `modpack/tools/audit_assets.py`, see `docs/audit/modpack-asset-audit-27.md`: TrafficCraft 5 and MTR France 69 reproduce, Renfe 92 and Saro 15 do not, so treat those two as unverified; a real-client launch of the full pack on 15 December, same document, confirms the Saro `custom_sign`, Metro Deco tag and MTR cargo loot-table errors, finds five MTR France blockstates with missing models, and prints no model error for Renfe or TrafficCraft, so do not quote the Renfe 92 or TrafficCraft 5 figures as in-game failures); MTR 4.0.5 has two
  loot tables for items that do not exist; one mod ships a Mixin config without `minVersion`; Saro's Road Signs, Metro Deco and TrafficCraft
  reference missing tag entries; Oculus modifies Embeddium internals, so Embeddium labels the instance "tainted" (a support banner, no observed
  fault here). Saro's Road Blocks registers an item under an unexpected id (a harmless warning).
- Create's Flywheel fell back to its vanilla renderer in the container because software Mesa lacks the GLSL it needs; macOS may do the same. Unverified on a Mac.
- Not tested: Prism import, `install-extras.sh` on macOS (it ran and verified hashes on Linux only), any Mac or Apple Silicon run, trains running on a built
  line, each fleet pack's trains and doors, performance and TPS (the full set is heavy: memory use on 8 GB Macs is a real risk), shaders (Oculus loads but
  no shader pack was tried), optional terrain generation in a *new* world, audio.
- World Tram Pack 2.0.0 is an alpha and 465 MB; JR East E131, Class 323, GWR 387 packs are tagged for other Minecraft versions on Modrinth but are MTR resource packs that
  loaded here without error.

## Experimental HDR client profile (optional, not in the `.mrpack`)
HDR output on Windows needs three more client-only jars (HDR Mod 2.5.2, Cubes Without Borders 5.0.0, Architectury API 9.2.14), `earlyWindowControl = false` in `config/fml.toml`, and an HDR-patched shaderpack. The jars
are pinned by Modrinth version and SHA-512 in [`profiles/hdr-experimental.json`](profiles/hdr-experimental.json); `python3 -I modpack/profiles/hdr_profile.py --check "<instance>/minecraft"` verifies an instance offline.
The shaderpack (Complementary Reimagined HDR fork) is **not** bundled: its licence forbids redistribution, so its source commit and archive hash are in the profile for a manual install. Measured findings, the Flywheel
fallback, and the checks that still need a person looking at the screen are in [`docs/audit/hdr-shader-matrix-29.md`](../docs/audit/hdr-shader-matrix-29.md). Not part of the default pack; nothing here runs on a server.

## Block atlas and client memory
The blocks texture atlas is 16384x16384 (about 1.33 GiB of GPU memory by arithmetic). **Three mods are 68% of it**: MTR France Addon, MTR London Underground Addon and Ultra Metro Decorations, through a few very large
sprites; the 34 train resource packs add nothing to it. A simulation, checked against ten atlas sizes the game logged, predicted that removing the London Underground Addon alone would halve it to 16384x8192, and a test launch of a copy without it logged exactly that (no clear start-up gain). Nothing
was removed from the default pack. Measure any instance with `python3 -I modpack/tools/atlas_budget.py --instance "<instance>/minecraft" --sweep`; numbers, limits and the confirm-it procedure are in
[`docs/audit/atlas-budget-28.md`](../docs/audit/atlas-budget-28.md). Mac and 8 GB machines are untested.

## Shaders
The pack downloads stock Complementary Reimagined r5.9.3 from Modrinth and enables it by default (**K** toggles). Shaders by EminGT
([Complementary](https://www.complementary.dev/)); problems from using them in this pack are this pack's responsibility, not theirs.
This is the SDR shader. HDR is not in the pack yet: see issue #73.

## MTR signs with shaders
The pack ships `config/mtr.json` with `disableShadowsForShaders: true`. Without it, MTR's signs and arrival boards are blank with Oculus shaders on
([audit](../docs/audit/shader-sign-visibility.md)). An instance imported before this change needs the line edited by hand, with the game closed.

## Licences
BorderLink: MIT (see repository LICENSE; third-party materials retain their own licences). Create: Create Mod License. MTR, Station Decoration, JCM, Pattern Schematics,
FerriteCore, The Tube: MIT. WorldEdit and spark: GPL-3.0. ModernFix, Embeddium: LGPL-3.0. Xaero's World Map: all rights
reserved. London Underground Trains: CC-BY-4.0. Oculus LGPL-3.0; Building Wands Apache-2.0; TrafficCraft GPL-3.0; World Tram Pack, Xaero's Minimap, Saro's Road Blocks and several others are all-rights-reserved or custom: check each project page before reuse. Several train packs: CC-BY-NC-SA or CC-BY-SA, IET Pack GPL-3.0. Added in this revision: JEI, MezzConfig (licence: see its Modrinth page), France/British Transport/Ultra Metro/Tianjin/Metro Deco add-ons MIT; Chunky GPL-3.0;
Russian Metro LGPL-3.0; Low Effort 81-717/714 MIT for its own textures with all-rights-reserved motor sounds from International MetroPack (CH special licence); EP2D all rights reserved; MTR Renfe Addon custom licence; Saro's Road Signs and the UK announcements extension all rights reserved; Eurostar 345 CC-BY-ND-4.0; Class 755 and the British FLIRTs MIT; UK LED PIDS CC-BY-4.0 (credit: sleepysapphire); Class 67 and Mark 2 CC-BY-NC-SA. Check each project page before reuse. Nothing third-party is
redistributed from this repository: the launcher downloads each file from Modrinth.

## Rebuild
```
python3 modpack/build_mrpack.py --resolve        # (network) pin pack.json into third-party.json; fails on any missing version
./gradlew build
python3 modpack/build_mrpack.py                  # deterministic .mrpack from third-party.json, the built jar and the optional packs
python3 scripts/packs/build_zips.py --check       # the optional packs alone (also run in CI on every pull request)
python3 modpack/build_mrpack.py --check modpack/BorderLink-*.mrpack   # env sanity, and that the .mrpack matches third-party.json
```
Bump `PACK_VERSION` in the script for a new pack release. After changing a pack under `resourcepacks/`, refresh the committed
`.mrpack` around the jar it already carries with `python3 modpack/build_mrpack.py --refresh`.
