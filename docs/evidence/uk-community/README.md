# British community assets added to the modpack (#79, 14 December 2026)

British station equipment and rolling stock that community creators have published on Modrinth but the modpack did not include. Each one is pinned by exact Modrinth version and hash, and the launcher downloads it. Nothing is copied into this repository.

| Project | Vehicles | Licence |
|---|---|---|
| [British Transport Addon](https://modrinth.com/project/bta) | - | MIT |
| [UK Signs [MTR 3/4]](https://modrinth.com/project/uk-signs-mtr) | - | Apache-2.0 |
| [World PIDS-Pack [MTR 4/JCM]](https://modrinth.com/project/world-pids-pack) | - | LicenseRef-See-Terms-of-Use-in-Description |
| [MTR: Curved Platform](https://modrinth.com/project/mtr-curved-platform) | - | MIT |
| [[MTR4/JCM] British Rail Class 390 'Pendolino'](https://modrinth.com/project/br-class-390-pendolino) | 40 | CC-BY-NC-SA-4.0 |
| [[MTR4] British Rail Class 68](https://modrinth.com/project/mtr4-british-rail-class-68) | 6 | CC-BY-NC-SA-4.0 |
| [[MTR3/4] British Rail Class 158 Express Sprinter](https://modrinth.com/project/mtr3mtr4-british-rail-class-158-express-sprinter) | 10 | CC-BY-NC-SA-4.0 |
| [[MTR3/4] Avanti West Coast BR Class 221 Super Voyager](https://modrinth.com/project/avanti-west-coast-br-class-221-super-voyager) | 6 | CC-BY-NC-SA-4.0 |
| [[MTR3/4] InterCity 225 (Class 91 + Mark 4 Coaches + DVT)](https://modrinth.com/project/mtr3-br-intercity-225-set) | 75 | CC-BY-NC-SA-4.0 |
| [[MTR4] Mark5a 'Nova 3' Set](https://modrinth.com/project/mtr4-mark5a-nova-3-set) | 3 | CC-BY-NC-SA-4.0 |
| [c2c Class 357 Electrostar Pack [MTR4]](https://modrinth.com/project/c2c-class-357-pack) | 19 | CC-BY-SA-4.0 |
| [SouthEastern Class 375/376/377 Electrostar Pack [MTR4]](https://modrinth.com/project/southeastern-electrostar-pack) | 111 | CC-BY-SA-4.0 |
| [[MTR3/4] British Rail Class 165](https://modrinth.com/project/mtr-british-rail-class-165) | 9 | MIT |
| [The Turbostar Class 168/170/171/172 DMU Pack [MTR4]](https://modrinth.com/project/the-turbostar-class-168170171172-pack-mtr4) | 212 | CC-BY-SA-4.0 |
| [[MTR4] British Rail Class 395 Javelin](https://modrinth.com/project/mtr4-british-rail-class-395-javelin) | 13 | LicenseRef-MTR-Resource-Pack-Terms-of-Use |
| [[MTR4] British Rail Class 142 Pacer](https://modrinth.com/project/mtr4-british-rail-class-142-pacer) | 2 | LicenseRef-MTR-Resource-Pack-Terms-of-Use |
| [[MTR4]BR Class 360 EMR](https://modrinth.com/project/mtr4br-class-360-emr) | 10 | CC-BY-NC-SA-4.0 |
| [[MTR4] Class 777](https://modrinth.com/project/class-777) | 5 | LicenseRef-MTR-Resource-Pack-TOU |
| [[MTR4] London Underground Piccadilly Line 2024 Tube Stock](https://modrinth.com/project/london-underground-piccadilly-line-2024-tube-stock) | 8 | LicenseRef-All-Rights-Reserved |
| [[MTR4] London Underground 1995 Stock Refurbished](https://modrinth.com/project/lu-1995ts-refurbished) | 3 | CC-BY-ND-4.0 |
| [London Underground Piccadilly Line 1938 stock for MTR mod](https://modrinth.com/project/1938-stock-for-mtr-mod) | 1 | LicenseRef-All-Rights-Reserved |
| [British Rail Class 80x Livery Pack](https://modrinth.com/project/80xliverypack) | 9 | CC-BY-SA-4.0 |
| [[MTR3/4] British Rail Class 458](https://modrinth.com/project/british-rail-class-458) | 2 | MIT |
| [Minecraft Transit Railway - DLR B07 Stock](https://modrinth.com/project/minecraft-transit-railway-dlr-b07-stock) | 2 | CC-BY-SA-4.0 |
| [[MTR] British Rail Class 331](https://modrinth.com/project/mtr-british-rail-class-331) | 1 | MIT |
| [[MTR3/4] British Rail Class 378 Capitalstar](https://modrinth.com/project/mtr-british-rail-class-378-capitalstar) | 2 | MIT |
| [Retextured LU 1972 Stock](https://modrinth.com/project/retextured-lu-1972-stock) | 1 | MIT |
| [Southwestern Railway Class 455 Pack for MTR](https://modrinth.com/project/southwestern-railway-class-455-pack) | 2 | LicenseRef-All-Rights-Reserved |

## Load check on the Core jump box

Test environment: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, and the London Underground Addon 2.2.4, which supplies textures BTA borrows. All 27 resource packs and BTA were enabled.

- **Vehicles:** MTR registered 1,034 vehicles. Every vehicle ID declared by each pack was found, including the eight MTR 3-format packs, which MTR 4 converts to `mtr_custom_train_<id>_…`.
- **BTA:** its British ticket barriers (entrance, exit and fence) render with their readers.
- **Missing textures fixed:** BTA 1.0.0-beta.3 references five textures it does not ship. Four are its own: the «Way out» panels on platform roundels, the Underground platform-end gate and the hand-held stop disc. The fifth, `europeanrail:block/black_concrete`, is from a mod outside the pack. They rendered as magenta/black. The new `resourcepacks/borderlink-bta-fixes` supplies original replacements (`scripts/bta_fixes/build_pack.py`), and the modpack enables it by default. After the fix, the client log reports no missing textures for BTA models.

| BTA ticket barriers | Fixed stop disc, clock and platform-end gate |
|---|---|
| ![gates](bta_ticket_barriers.png) | ![fixed](bta_fixed_textures.png) |

![replacement textures](bta_fix_textures_preview.png)

## Europe and Russia batch

Community packs for the other border countries, pinned the same way and enabled by the shipped `options.txt`.

| Project | Vehicles | Licence |
|---|---|---|
| [Metropack MTR](https://modrinth.com/project/metropack-mtr) | 72 | LicenseRef-All-Rights-Reserved |
| [[MTR/NTE] International MetroPack](https://modrinth.com/project/international-metro-pack) | 6 | LicenseRef-All-Rights-Reserved |
| [[MTR/NTE] DB Train Pack](https://modrinth.com/project/mtrnte-db-train-pack) | 7 | LicenseRef-All-Rights-Reserved |
| [BVGPack [MTR]](https://modrinth.com/project/bvg_pack) | 15 | LicenseRef-All-Rights-Reserved |
| [[MTR] TGV PSE + TGV Postal](https://modrinth.com/project/mtr-tgv-pse) | 60 | CC-BY-NC-SA-4.0 |
| [MTR U-Bahn Wien Pack](https://modrinth.com/project/u-bahn-wien) | 34 | LicenseRef-All-Rights-Reserved |
| [[MTR] TGV Duplex](https://modrinth.com/project/mtr-tgv-duplex) | 89 | CC-BY-NC-SA-4.0 |
| [[MTR] TGV Atlantique + Thalys](https://modrinth.com/project/mtr-tgv-atlantique-thalys) | 80 | CC-BY-NC-SA-4.0 |
| [[MTR/JCM] S-Bahn Pack](https://modrinth.com/project/mtrjcm-de-s-bahn-pack) | 34 | LicenseRef-All-Rights-Reserved |
| [MTR Austrian Express Collection 1 Pack [BETA Phase]](https://modrinth.com/project/austrian-express-collection-1-pack) | 29 | LicenseRef-All-Rights-Reserved |
| [[MTR] Berlin GI1E](https://modrinth.com/project/mtr-berlin-gi1e) | 10 | CC-BY-NC-SA-4.0 |
| [[MTR4] NMBS/SNCB I6 and I10 EUROFIMA Coaches](https://modrinth.com/project/mtr4-nmbssncb-i6-and-i10-eurofima-coaches) | 2 | CC-BY-NC-SA-4.0 |
| [[MTR] Dutch and German Platforms](https://modrinth.com/project/mtr-dutch-and-german-platforms) | - | CC-BY-NC-SA-4.0 |
| [[MTR4] Frankfurt U-Bahn Bombardier U5 Pack](https://modrinth.com/project/frankfurt-bombardier-u5-pack) | 9 | CC-BY-NC-SA-4.0 |
| [[MTR4] DART SLRV](https://modrinth.com/project/dart-slrv) | 4 | GPL-3.0-or-later |
| [[MTR4] Siemens Vectron & FlixTrain Rolling Stock](https://modrinth.com/project/mtr4-flixtrain-siemens-vectron-locomtive-eurofima-coaches) | 5 | CC-BY-NC-SA-4.0 |
| [[MTR4] DB Signs Pack](https://modrinth.com/project/mtr4-db-signs-pack) | - | MIT |
| [[MTR4] DB Retextured Trains](https://modrinth.com/project/mtr4-db-retextured-trains) | 11 | MIT |
| [[MTR] TGV M (Avelia Horizon)](https://modrinth.com/project/mtr-tgv-m-avelia-horizon) | 23 | CC-BY-NC-SA-4.0 |
| [[MTR 4] MP 05 RATP-IDFM](https://modrinth.com/project/mtr-4-mp-05-ratp-idfm) | 6 | CC-BY-SA-4.0 |
| [[MTR] TGV IRIS 320](https://modrinth.com/project/mtr-tgv-iris-320) | 16 | CC-BY-NC-SA-4.0 |
| [[MTR4] Iarnród Éireann Class 22000](https://modrinth.com/project/ie-class-22k) | 3 | MIT |
| [[MTR3/4]Srt European Continental Trains](https://modrinth.com/project/mtr34srt_european_continental_trains) | - | CC-BY-NC-SA-4.0 |

**Core load check.** Environment: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, with all 24 downloaded packs enabled. MTR registered 962 vehicles, and every vehicle ID that each pinned pack declares was found.

Left out:
- **International TrainPack:** it needs the MTR 3+4 fork.
- **International TransportPack:** only 1 of its 15 vehicles registered without NTE.
- **NTE:** its mod ID `mtrsteamloco` clashes with MTR 4's own.
