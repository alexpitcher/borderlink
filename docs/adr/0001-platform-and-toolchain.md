# ADR 0001 — Platform and toolchain

**Status:** accepted (issue #1) · **Verified:** builds and passes tests/GameTests in this repo's CI-equivalent run.

## Decision
- Minecraft **1.20.1**, Forge **1.20.1-47.4.28** (the *recommended* build in `promotions_slim.json`; 47.4.29 exists as latest), Java **17** (Temurin 17.0.21 used for verification).
- ForgeGradle `[6.0.24,6.2)`, Gradle **8.8** via a checked-in wrapper whose distribution SHA-256 is pinned (`distributionSha256Sum`) and validated in CI (`gradle/actions/wrapper-validation`).
- Official (Mojang) mappings. JUnit 5 for pure logic; Forge GameTest for in-world behaviour.
- Single Gradle project with a `gametest` source set kept out of the shipped jar.

## Why
- 1.20.1 is the mandated target and MTR 4.0.5 ships a Forge 1.20.1 build, so the optional integration later targets the same version (see `docs/research/mtr-reference.md`).
- A pinned Forge version makes builds reproducible. MTR resolves Forge as "latest" at build time; BorderLink does not.

## Alternatives rejected
- **Multi-project Gradle (core/forge split):** stronger isolation but doubles build plumbing; the same guarantee is enforced by `CoreIsolationTest`, which fails the build if `core.*` imports Minecraft/Forge/Mojang types.
- **Architectury/multiloader, Fabric:** not requested; adds a mapping layer for no current benefit.
- **GeckoLib or other animation library:** not needed. Door state is a synchronised block-state property rendered with ordinary baked models; reconsider in #3 only if a model needs skeletal animation.

## Known limits
- The unit-test classpath is not remapped, so anything touching Minecraft classes is tested in GameTests, not JUnit.
