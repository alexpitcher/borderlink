# Great British Railways (GBR) Rolling Stock (`borderlink-gbr`)

BorderLink ships a cohesive, searchable **Great British Railways (GBR)** passenger fleet in `resourcepacks/borderlink-gbr` (`pack_format: 15`, enabled by default in fresh and upgraded instances, #80).

## Fleet Catalogue (18 Vehicles)

All entries include `United Kingdom` and `GBR` in their visible MTR selector title (which MTR's literal name search indexes) and `Great British Railways` plus provenance in their side-panel description:

| Service Tier | Vehicle IDs | Display Titles | MTR 4.0.5 Base (`MIT`) |
|---|---|---|---|
| **Intercity Express** (25 m) | `borderlink_gbr_800_cab_1`, `_cab_2`, `_trailer`, `_first_trailer` | `United Kingdom — GBR Class 800 Intercity (...)` | `mtr:models/vehicle/class_802.bbmodel` |
| **Intercity Mini** (compact platforms) | `borderlink_gbr_800_mini_cab_1`, `_cab_2`, `_trailer`, `_first_trailer` | `United Kingdom — GBR Class 800 Mini (...)` | `mtr:models/vehicle/class_802.bbmodel` |
| **Regional / Outer-Suburban** (17 m) | `borderlink_gbr_387_cab_1`, `_cab_2`, `_cab_3`, `_trailer`, `_accessible_trailer` | `United Kingdom — GBR Class 387 Regional (...)` | `mtr:models/vehicle/class_377.bbmodel` |
| **High-Capacity Commuter** (24 m, 3 doors/side) | `borderlink_gbr_730_cab_1`, `_cab_2`, `_cab_3`, `_trailer_1`, `_trailer_2` | `United Kingdom — GBR Class 730 Commuter (...)` | `mtr:models/vehicle/class_345.bbmodel` |

## Why the Pinned GBR Class 387 Was Missing on Existing Instances (and Fix)

Auditing `mtr4_great_british_railways_387_pack_hotfix.zip` (`CC-BY-SA-4.0`, by ElectrostarJudge) identified two causes:

1. **Upgrade activation + `pack_format: 6` incompatibility drop:** Prism Launcher only applies `overrides/options.txt` when creating a new instance, so upgraded instances never added newly pinned train ZIPs. Furthermore, `mtr4_great_british_railways_387_pack_hotfix.zip` declares `pack_format: 6`; Minecraft 1.20.1 (`pack_format: 15`) silently drops any selected pack whose `pack_format != 15` unless it is *also* listed in `options.incompatibleResourcePacks`.
2. **Literal selector search:** MTR 4.0.5's `DashboardList` search matches only the literal `name` field (`Class 387 GBR Southern (...)`), so searching `Great British Railways` or `United Kingdom` returned zero results.

`GbrFleetActivation` (`FleetPackActivation`) resolves the activation path during `AddPackFindersEvent`:
- Offers `borderlink-gbr-<version>.zip` and pinned GBR/UK rolling-stock ZIPs (`mtr4_great_british_railways_387_pack_hotfix.zip`, `IET Pack v1.0.zip`, `British Rail Class 80x Livery Pack [1.0].zip`, `mtr4_great_western_railway_class_387.zip`, `class75 5.zip`, `lert-flirts.zip`) **at most once** per client instance (`config/borderlink-gbr-packs.json`).
- Reads each ZIP's `pack.mcmeta` `pack_format` and synchronises `options.incompatibleResourcePacks` whenever `pack_format != 15` (also repairing half-configured entries).
- Upgrades `file/borderlink-gbr-<version>.zip` in place across mod versions while respecting player opt-outs and leaving unrelated `options.txt` preferences untouched.
- Existing third-party vehicle IDs (`class_387_gbr_southern_*`) remain untouched for save compatibility.

## Regenerating & Previewing

```bash
python3 scripts/gbr/build_pack.py --preview   # write pack + 3D previews in build/preview/gbr/
python3 scripts/gbr/build_pack.py --check     # verify committed pack matches generator
python3 scripts/packs/build_zips.py --check   # verify reproducible ZIP build
```
