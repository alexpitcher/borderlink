# Persistent city life and passenger demand from MineColonies: feasibility (#140)

Design proposal only, as the issue asks: no code, no dependency, no pack change. Facts come from the sources named in each line; **nothing here was compiled against MineColonies or run in a game**, so every "adapter" below is a reading of an API, not a proven integration. #89 owns the base passenger simulation; this note only asks what a colony mod could feed it.

## 1. Sources and what they say (15 December 2026)
| Fact | Source |
|---|---|
| MineColonies' 1.20.1 line is the `release/1.20` branch of `ldtteam/minecolonies`; the repository is **GPL-3.0** and was last pushed 8 December 2026 | GitHub API (`license`, `pushed_at`, branch list) |
| Current 1.20.1 build `minecolonies-1.20.1-1.1.1231.jar` (24 May 2026, Forge, "Client & Server"); requires Structurize, MultiPiston, BlockUI and Domum Ornamentum | CurseForge file page |
| CurseForge lists the licence as "Custom License", GitHub as GPL-3.0; the two should be reconciled before relying on either | both pages |
| **Modrinth's MineColonies project carries only 1.18.2**; 1.20.1 is CurseForge-only (Modrinth hits like "MineColonies+" are separate projects, not examined) | Modrinth search API |
| MCA Reborn is on Modrinth; a bridge "MCA x Minecolonies Integration" (1.20.1, GPLv3) exists on CurseForge | Modrinth search, CurseForge |

## 2. The part of MineColonies' API that matters
Read from `release/1.20` (`src/api/java/com/minecolonies/api/...`). MineColonies publishes a real API package, which is what makes an optional adapter plausible.

- `IColonyManager.getInstance()` with `getColonies(Level)`, `getAllColonies()`, `getColonyByPosFromWorld(Level, BlockPos)`, `getIColonyByOwner(...)`: where colonies are.
- `ICitizenData` (extends `ICivilianData`): `getHomeBuilding()`, `getWorkBuilding()`, `getJob()`, `getLastPosition()`, `isAsleep()`, `getBedPos()`, `getPartner()`, `getChildren()`, and **`getEntity()` returning `Optional`**: the citizen record exists independently of any loaded entity, which is the "persistent citizen identity independent of visible entity" the issue wants.
- `IVisitorData` for tavern visitors; colony events `ColonyCreatedEvent`, `ColonyDeletedEvent`, `ColonyInformationChangedEvent` (and a client-side `ColonyViewUpdatedEvent`).
- Ids: `IColony` ids are integers per dimension; citizen ids are integers per colony. A stable key for BorderLink would be (dimension, colony id, citizen id); whether a citizen also has a persistent UUID was **not checked**.

## 3. Reuse / adapter / gap matrix
| Need (from the issue) | Verdict | Notes |
|---|---|---|
| Persistent citizen identity | **reuse** | read the record, never copy or duplicate it |
| Home, job and leisure locations in existing cities | **adapter, read-only** | home and work buildings and positions are public API; "leisure" is not a field, so it would be derived (for example from building type) or left out |
| Where the city is and which colony a station serves | **adapter** | colony and building positions against MTR station areas (MTR's nearby-station lookup, see the web-map audit in PR #197) |
| Time of day behaviour | **reuse + gap** | citizens already have asleep, working and idle states; nothing in the API turns that into trips |
| Commute generation and rush-hour shape | **gap** | MineColonies citizens walk inside their colony; none of them uses MTR. A demand layer has to generate trips |
| Boarding, riding, alighting a real MTR train | **gap, #89** | not a MineColonies matter |
| Bounded simulation and no forced chunks | **gap (ours)** | MineColonies already loads colony chunks itself (its `IChunkmanagerCapability`); an adapter must not add to that |
| Stable behaviour across restarts and unload | **reuse** | the record persists with the colony |

## 4. Virtual demand versus physical colonists
Recommendation, in line with the issue's "lightweight virtual demand vs physically simulated colonists":
1. **A pure demand model first** (a `core`-style function, no game types): for each citizen, a home station, a work station and a departure window, giving counts per station per hour. This is what rush hour needs, costs almost nothing, and works with or without a colony mod (a synthetic city can feed it too).
2. **Physical agents only near players, bounded**, as #89 decides: a virtual trip becomes a walking and boarding agent only when a player is close enough to see it, from a fixed cap, never by loading chunks.
3. **Never mirror a citizen as a second entity.** A virtual trip carries the colony key, not a new identity; if the colony or citizen disappears the trip just stops.
Rush hour: map MineColonies' day phases (work by day, sleep by night) onto two departure windows (home to work, work to home) with jitter, so a station shows a morning and evening peak without scripting each person.

## 5. Licence, distribution and risk
- **Licence.** MineColonies is GPL-3.0 (per GitHub); BorderLink is MIT. A BorderLink class that imports MineColonies API types is a GPL-linking question that this note cannot settle. The safe shape is what #89 already proposes: a **separate optional companion module or repository** that depends on MineColonies and carries a compatible licence, talking to BorderLink only through BorderLink's own small interface. This is a maintainers' decision; no licence changes are proposed here.
- **Distribution.** The 1.20.1 build is CurseForge-only while the pack is Modrinth-only (#33, #90). MineColonies cannot be pinned in the `.mrpack` as things stand; it would be a user-installed optional extra.
- **Weight.** MineColonies is a 74 MB mod with four dependencies and a heavy per-tick footprint; it is not a casual add to a pack that already hits atlas and load limits (#28, #27).
- **Churn.** The 1.20.1 line is built from a rolling branch (build 1.1.1231); an adapter would break on API moves and would be pinned to one build.

## 6. Decisions for the owner
1. Is a colony-fed demand layer wanted at all, or is a synthetic city (no colony mod) enough for rush hour? Option 4.1 works for both and is the part to build first.
2. If MineColonies: is a separate, compatibly licensed companion acceptable, and is a CurseForge-only optional extra acceptable?
3. Should citizens in a colony be allowed to travel on a player's railway without that colony's owner opting in (colony permissions are theirs)?

## 7. Not verified
- No code was compiled against the MineColonies API; its Maven coordinates and whether a stable citizen UUID exists were not checked.
- No run of MineColonies in a world, no performance data, and no look at how its citizens react to a rail station nearby.
- MCA Reborn and the bridge mod were noted from their listings only.
- The licence reading is not legal advice; the CurseForge "Custom License" text was not examined.
