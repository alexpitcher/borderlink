# ADR 0003 — Following MTR's patterns without depending on MTR

**Status:** accepted · **Source of the request:** project owner ("recreate the way Minecraft Transit Railway does most things", follow MTR "wherever practical") · Evidence: `docs/research/mtr-reference.md`

## Adopted from MTR
- Package roles (`block, client, config, data, item, packet, render, screen, sound`) and root registry classes (`Init, InitClient, Blocks, Items, BlockEntityTypes, CreativeModeTabs`).
- Tap-through feel: one block class per equipment piece with `FACING` and a state property, scheduled-tick completion of transitions, 24 px (1.5 block) leaf, 2 px bar centred in the cell, hinge post when open.
- World data kept in the save and edited in game; content extensible by resource packs (planned `borderlink_custom_resources.json`).

## Not adopted (deliberate)
| MTR | BorderLink | Reason |
|---|---|---|
| `Minecraft-Mappings` multi-version layer + binary `Transport-Simulation-Core` | Forge 1.20.1 only | One target; reproducible; the core's licence/source was not found. |
| Forge "latest" | pinned 47.4.28 | Reproducibility. |
| In-place data writes | atomic write + backup | A crash must not corrupt passports. |
| Edit packets without server checks (as far as read) | server-side permission checks | Server authority is a hard requirement. |

## Status of the MTR-style work
Done: package layout, block conventions, world-stored data, and (issue #4) the in-game dashboard, custom packets, datapack presets and a map that shows MTR's network — see [ADR 0005](0005-territory-and-jurisdiction.md) and [ADR 0006](0006-mtr-map-integration.md). The `/borderlink` commands remain for scripted setup and recovery.
