# BorderLink Great British Railways (GBR) Rolling Stock Pack (`borderlink-gbr`)

Delivers a cohesive, searchable **Great British Railways (GBR)** passenger fleet across three UK service tiers (#80):

| Family | Vehicles | MTR 4.0.5 Base (MIT) | Service Type |
|---|---:|---|---|
| `borderlink_gbr_800_*` | 8 (Normal + Mini: Cab Forwards, Cab Backwards, Standard Trailer, First Class Trailer) | `mtr:models/vehicle/class_802.bbmodel` | Intercity Express |
| `borderlink_gbr_387_*` | 5 (Cab Forwards, Cab Backwards, Double Cab, Standard Trailer, Accessible Trailer) | `mtr:models/vehicle/class_377.bbmodel` | Regional / Outer-Suburban |
| `borderlink_gbr_730_*` | 5 (Cab Forwards, Cab Backwards, Double Cab, Trailer A, Trailer B) | `mtr:models/vehicle/class_345.bbmodel` | High-Capacity Commuter |

## Provenance & Licensing

- **3D vehicle geometry, properties, bogies and traction/door audio:** Referenced in-place from **Minecraft Transit Railway (MTR) 4.0.5** (`MIT` licence); no third-party `.bbmodel` or `.ogg` binaries are duplicated here.
- **GBR livery textures (`assets/mtr/borderlink_gbr/*.png`):** Original procedural artwork generated deterministically by `scripts/gbr/build_pack.py` onto MTR 4.0.5's MIT UV templates using `assets-src/fonts/Barlow-SemiBold.ttf` and `PTSans-Bold.ttf` (SIL Open Font License 1.1). Released under BorderLink's `MIT` licence.
- **Pinned community GBR Class 387 (`mtr4_great_british_railways_387_pack_hotfix.zip`):** Preserved unchanged with its original `class_387_gbr_southern_*` IDs (`CC-BY-SA-4.0`, by ElectrostarJudge). `GbrFleetActivation` ensures both `borderlink-gbr` and the `pack_format: 6` third-party GBR/IET packs are offered once on upgraded instances (including `incompatibleResourcePacks` registration for non-15 pack formats).
