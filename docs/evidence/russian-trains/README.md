# Russian trains in the modpack (14 December 2026, #108)

The pinned Russian Metro Addon (MTR-Russian-Metro-Addon 4.0.0-2.0.0) adds station blocks only, no vehicles, so the pack had no Russian trains.
A Modrinth search (russian, russia, sapsan, lastochka, moscow metro, 81-717, rzd, EP2D) found two MTR 4 train packs that load in MTR 4.0.5:

| Pack | Modrinth version | File, SHA-1 | Vehicles | Licence |
|---|---|---|---|---|
| [Low Effort 81-717/714](https://modrinth.com/resourcepack/lert-81-717-714) (ChaoDee) | `RfPFTJgq` | `81-717 BETA.zip`, `2259f6ef584b72e41acceeeb3d46045996cf9216` | 42: Moscow Metro 81-717/714 and refurbished variants (pack_format 15) | MIT for ChaoDee's textures; motor sounds from International MetroPack, all rights reserved ([CH special licence](https://raw.githubusercontent.com/ChaoDee/Special-license-for-certain-CH-resource-packs/refs/heads/main/README.md)); no republishing |
| [ЭП2Д addon for MTR](https://modrinth.com/resourcepack/ep2d) | `pjSEyBKb` (2.0) | `ep2d_main.zip`, `821fb0b4cf6ab68989de6e8049ebfba92774ca53` | 10: EP2D suburban EMU, RZD and CPPK liveries (pack_format 13, listed as incompatible so 1.20.1 keeps it) | All rights reserved |

Both are downloaded by the launcher from Modrinth with their hashes; nothing is copied into this repository. Sapsan and Lastochka: no MTR 4 pack was found.

## Load check (Core jump box)

Real Minecraft 1.20.1 / Forge 47.4.28 client with MTR 4.0.5 and exactly these two files enabled (the 81-717 pack native, EP2D in
`incompatibleResourcePacks` as the modpack's `options.txt` writes it). After the resource reload `CustomResourceLoader.iterateVehicles(TRAIN)`:

| Check | Result |
|---|---|
| Train vehicles registered (MTR's own plus the two packs) | 429 |
| 81-717/714 vehicle IDs from its `mtr_custom_resources.json` | 42 of 42 registered |
| EP2D vehicle IDs | 10 of 10 registered |
| `Invalid model` errors | none |
| Warnings | MTR: `Vehicle resource contains duplicated id back_81-717-5` (a defect in the upstream pack; one entry wins) |

Not checked: a train running on track (formation, doors, movement), EP2D on its intended 7-block catenary and low platforms, shaders.
