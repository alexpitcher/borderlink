# Minecraft Transit Railway (MTR) — reference findings

MTR is a **visual and technical reference only**. BorderLink does not depend on it (see ADR 0003).
Everything below is tagged **[verified]** (read from the primary source during this work) or **[reported]**
(from a research pass over the source, not independently re-read).

## Multi-version build, and why 1.20.1 is a first-class target

- **[verified]** `.github/workflows/build.yml` on `master` builds a matrix
  `minecraft: [1.16.5, 1.17.1, 1.18.2, 1.19.2, 1.19.4, 1.20.1, 1.20.4]` using
  `./gradlew fabric:setupFiles -PminecraftVersion=…`, `forge:setupFiles -PminecraftVersion=…`,
  `build -PminecraftVersion=…`. `minecraftVersion=1.20.4` in `gradle.properties` is only the default.
  There is no dedicated 1.20.1 branch because none is needed.
- **[verified]** The released Forge 1.20.1 binary exists: Modrinth version `R05lh1Ys` = `FORGE-4.0.5+1.20.1`,
  file `MTR-forge-4.0.5+1.20.1.jar`, 84,608,102 bytes, sha1 `5209416ccc9105d6175f4a0498d5eb6e0db714a8`,
  project licence MIT.
- **[reported]** One shared source tree (kept under `fabric/src`); `forge:setupFiles` copies it into the Forge
  module. There is **no `#if` preprocessing**. Version differences are handled by (a) choosing a
  `Minecraft-Mappings-<loader>-<mcVersion>` binary artifact, (b) feature flags in
  `buildSrc/.../BuildTools.java` (**[verified]** `javaLanguageVersion = majorVersion <= 16 ? 8 : == 17 ? 16 : 17`,
  Forge version from the `promotions_slim.json` `<mc>-latest` entry), (c) generated mixins / access wideners.
- **[verified]** `Minecraft-Mappings` source is public and MIT (Copyright 2023 Jonathan Ho). **[reported]**
  `Transport-Simulation-Core` and the mixin/access-widener generator are consumed as binaries; no source or licence
  was found, so they are not something BorderLinks can rely on.

## Patterns BorderLink follows

| MTR pattern | Evidence | BorderLink |
|---|---|---|
| Fare barrier is one block class, `FACING` + `OPEN` state, passage triggered by walking into it, auto-close via scheduled tick (40), post + 2px bar collision, 24px high | **[verified]** `BlockTicketBarrier.java` (`onEntityCollision2`, `scheduleBlockTick(…, 40)`, `getVoxelShapeByDirection(12,0,0,16,15,16,…)`) | gate door is one block class with `FACING` + phase; collision follows the phase; barrier proportions reused as conventions |
| Package layout `block, client, config, data, entity, item, packet, render, resource, screen, sound` + root `Init, InitClient, Blocks, Items, BlockEntityTypes, …` | **[reported]** | same names and roles |
| In-game editing through a dashboard item and screens; C2S edit packets; server broadcasts result | **[reported]** | same flow, but the server **checks permission** (MTR packets showed none) |
| World data under `<world>/mtr`, autosave | **[reported]** | `<world>/data/borderlink.dat`, atomic writes, backup fallback |
| Resource-pack content `assets/mtr/mtr_custom_resources.json` merged across packs | **[reported]** | `assets/borderlink/borderlink_custom_resources.json` |

## Deliberate deviations

1. Forge 1.20.1 only; no Minecraft-Mappings layer (single target, reproducible, no binary of unknown licence).
2. Forge version is pinned (`47.4.28`), not "latest".
3. Server-side permission checks on every edit packet.
4. Crash-safe persistence (vanilla `SavedData` and MTR write in place).
5. Smooth server-synchronised door phases instead of purely discrete models.

## Reproduction

```
curl -s https://raw.githubusercontent.com/Minecraft-Transit-Railway/Minecraft-Transit-Railway/master/.github/workflows/build.yml
curl -s https://api.modrinth.com/v2/version/R05lh1Ys
```
