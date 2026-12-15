# GBR Rolling Stock Verification Evidence (#80)

Verified on `jump.core` (Windows Server 2025, JDK 17, Forge 1.20.1 `47.4.28`, MTR `4.0.5`, Mesa `llvmpipe`):

- `gradlew.bat build runGameTestServer --no-daemon`: **860 unit tests passed (0 failed)** including `FleetPackActivationTest` and `GbrPackValidationTest`; **259 in-world GameTests passed**.
- `gradlew.bat runClient -Pgbr --no-daemon`: **4/4 scripted checks passed (`fails=0`)**:
  1. Pre-seeded upgraded `options.txt` (`maxFps:90`, custom `file/user-custom-pack.zip`, neither `borderlink-gbr` nor `mtr4_great_british_railways_387_pack_hotfix.zip` enabled) activated both packs on startup, added `mtr4_great_british_railways_387_pack_hotfix.zip` (`pack_format: 6`) to `incompatibleResourcePacks`, kept `borderlink-gbr-0.1.0.zip` (`pack_format: 15`) out of `incompatibleResourcePacks`, and preserved `user-custom-pack.zip` and `maxFps:90`.
  2. MTR `CustomResourceLoader` registered all **18** `borderlink_gbr_*` vehicles and all **4** `class_387_gbr_southern_*` vehicles (`445` total vehicles loaded, `0` missing model/texture errors).
  3. Opening MTR's `VehicleSelectorScreen` and searching `United Kingdom — GBR` matched all **18** BorderLink GBR vehicles with full description card rendered (`gbr_ingame_01_selector_uk_gbr.png`).
  4. Searching `GBR` matched all **22** GBR vehicles (`18` BorderLink + `4` Southern GBR 387, `gbr_ingame_02_selector_all_gbr.png`), and live 3-car trainsets rendered on MTR tracks (`gbr_ingame_03_fleet_lineup.png` – `gbr_ingame_06_class730.png`).

## Files

- `design_preview.png` — Owner-approved pre-build 3D lineup preview (`scripts/gbr/build_pack.py --preview`).
- `gbr_ingame_01_selector_uk_gbr.png` — Real MTR `VehicleSelectorScreen` filtered by `United Kingdom — GBR`.
- `gbr_ingame_02_selector_all_gbr.png` — Real MTR `VehicleSelectorScreen` filtered by `GBR` (22 matches).
- `gbr_ingame_03_fleet_lineup.png` – `gbr_ingame_06_class730.png` — Live MTR client screenshots on track.
