# Reference audit (issue #1 supplement)

Findings are from public pages read on 12 Dec 2026; "not established" means exactly that, not "forbidden".

| Reference | What it is | Licence / permission | Decision |
|---|---|---|---|
| CROWDSAFE (CurseForge, `Minecraft-Standards-Organization/CROWDSAFE`) | NeoForge 1.21.1 / Java 21 mod with two-door chip e-gates, passport reader, kiosks | CurseForge page shows a custom "Modder's License 1.0" (text not retrieved); the GitHub repo contained only docs + README, no licence file, no reuse statement; editable models not established | **Benchmark only. No code/model/texture reuse, no dependency.** Ask the owners in writing before any reuse. |
| VeriBorder (`Luminiflux/VeriBorder`) | Forge 1.20.1 border e-gate mod | MIT (Copyright 2026 Luminiflux); asset provenance of its Blender models not verified | Not used. |
| Minecraft Transit Railway | Railway mod; fare barriers set the interaction/scale reference | MIT for the mod (Copyright 2022 Jonathan Ho); its binary-only `Transport-Simulation-Core` has no licence found | Patterns followed (ADR 0003); no code or assets copied; no dependency; optional read-only integration later. |
| MTR 4.0.5 Forge 1.20.1 binary | Modrinth `R05lh1Ys`, `MTR-forge-4.0.5+1.20.1.jar`, sha1 `5209416c…bd6e0db714a8` | MIT | **Not yet downloaded or tested with.** Coexistence testing is issue #5. |

Dimension reference used: MTR fare barrier leaf is 24 px high with a 2 px bar at z 7–9 (verified in `BlockTicketBarrier` shape code); BorderLink uses the same proportions as a convention, not copied geometry.
