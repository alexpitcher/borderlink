# BorderLink modpack (Prism Launcher, local single-player)

`BorderLink-0.1.0-alpha1.mrpack`: Forge 1.20.1 (47.4.28), BorderLink, Minecraft Transit Railway 4.0.5, Embeddium 0.3.31,
ModernFix 5.28.9, FerriteCore 6.0.1. No server files; for playing locally.

## Install
Prism Launcher → **Add Instance → Import** → choose the `.mrpack`. Prism downloads Minecraft, Forge and the third-party mods
(each verified against the SHA hashes in `third-party.json`) and unpacks the BorderLink jar. Needs a Java 17 install; on Apple
Silicon use an arm64 Java 17.

## Recommended settings on a Mac (set in Instance → Settings → Java; an `.mrpack` cannot carry them)
- Memory: 4096 MB max / 1024 MB min (16 GB+ Macs can go higher).
- JVM arguments: `-XX:+UseG1GC -XX:MaxGCPauseMillis=50 -XX:+DisableExplicitGC -XX:+ParallelRefProcEnabled -XX:G1HeapRegionSize=8M`
- The pack ships `options.txt` with render distance 10 and a 120 fps cap (only applied if the instance has none yet).

## What is in the BorderLink jar
Built from main at `84c6d75` (includes the immigration system and distant MTR tiles). It does **not** include the passenger
booklet/terminal work (issue #8).

## Status (honest)
Built and tested on Linux only. The pack has **not** been launched on a Mac, and the combination with Embeddium, ModernFix and
FerriteCore has not been launched by the author; only BorderLink with MTR was exercised. If rendering looks wrong, remove the
Embeddium jar from the instance's `mods` folder first.

## Licences
BorderLink: All Rights Reserved (no licence chosen yet). MTR: MIT. Embeddium and ModernFix: LGPL-3.0. FerriteCore: MIT. The
third-party jars are downloaded from Modrinth, not redistributed from this repository.

## Rebuild
```
./gradlew build
python3 modpack/build_mrpack.py          # deterministic: same inputs give a byte-identical .mrpack
```
`third-party.json` pins the exact third-party files. Bump `PACK_VERSION` in the script for a new pack release.
