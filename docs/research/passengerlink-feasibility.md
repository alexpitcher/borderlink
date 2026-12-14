# PassengerLink feasibility (issue #89) — source-level findings

Status: **source-level research only. No runtime experiment was run; nothing here is runtime-proven.**
No BorderLink core change, no deployment, no new repository.

## Revisions inspected (shallow clones, 2026-12-14)
| Repo | Revision | Licence |
|---|---|---|
| JinRuiMaoMao/MTRAIPassengers | `1a7b413` (2026-10-06), mod 0.5.0 | MIT (LICENSE present) |
| Minecraft-Transit-Railway/Transport-Simulation-Core | `576a5a0` (2026-12-12) | see repo LICENSE (not reviewed) |
| Merkel-Games/Amereco-MTRCollision | `35e5a73` (2026-07-26) | **no LICENSE file found** — treat as not reusable |
| Minecraft-Transit-Railway/Minecraft-Transit-Railway | branch `4.0.6` (`240524a`); **tag/branch `4.0.5` does not exist** under that name, so the pinned 4.0.5 source was NOT inspected | — |

## Findings
1. **MTRAIPassengers is a Fabric, client-side simulation.** It builds against `MTR-fabric-4.0.5+1.20.1.jar`, runs `PassengerSimulator` (1858 lines) on the *client* from `MinecraftClientData`, and renders RemotePlayer-style avatars (`PassengerRenderer`). Persistence is per-world files under `config/mtr_ai_passengers/saves/`. Consequence: **not server-authoritative and not shared between players** by design, which conflicts with the BorderLink requirement. Port to Forge = rewrite of the loader glue (9 files import Fabric APIs, plus Dashboard mixins) and, more importantly, moving the sim to the server.
2. **Its own doc (`docs/MTR4_PASSENGER_MAP.md`) states 4.0.5 has no native passenger stack** (`org.mtr.core.data.Passenger/Home/Landmark`, `RenderPassengers` absent). TSC master does contain `org.mtr.core.data.Client` and `Passenger` tests (`PassengerTests`, `ClientTests`) — upstream is moving toward native passengers, so a long-lived fork risks duplication. Reuse-first recommendation: depend on MTR's data model, keep PassengerLink's own layer thin.
3. **Vehicle/door facts the existing mod relies on (4.0.5, per its source — not re-verified against the jar here):**
   - `MinecraftClientData.getInstance().vehicles` → `VehicleExtension`; `isMoving()`; `vehicleExtraData.getDoorMultiplier() != 0` ≈ doors open/opening; `getThisPlatformId/RouteId/StationId`; `getSmoothedVehicleCarsAndPositions(long)` for car poses.
   - `CabinBounds` (281 lines) resolves per-car floor boxes (`floorsForCar`, `clamp`, `randomPoint`, `carPose`, `toWorld`) so a passenger can be placed in **carriage-relative coordinates without modifying rolling stock**. This is the key reusable idea.
   - Boarding rule: vehicle stopped + door multiplier ≠ 0 + vehicle's platform/route matches the journey leg; otherwise fall back to AWAITING_VEHICLE.
4. **Important caveat:** the door/vehicle state above is the *client* mirror. On a server the authoritative equivalents live in TSC (`Vehicle`, `VehicleExtraData`, `Siding`/`Depot` simulation). Whether the Forge MTR 4.0.5 server exposes them to a third-party mod, and how to read them each tick cheaply, is **unverified** (needs the 4.0.5 sources/jar — see blockers).
5. Routing: `JourneyPlanner` (312 lines) and `StationGraph` (806 lines) provide route legs `(routeId, startPlatform, endPlatform, startStation, endStation)` and station walk graphs incl. lifts (`LiftGeometry`) — candidate for reuse/porting after a licence and API check; they depend on MTR client data types.
6. Collision (Amereco-MTRCollision): Fabric + Immersive Vehicles; no licence found; not a basis for reuse.

## Proposed three-level design (not implemented)
- **Near (physical):** server-owned lightweight actors (non-ServerPlayer; custom entity or packet-only proxies), path along precomputed station graph, not vanilla pathfinding.
- **Medium:** reduced-frequency waypoint interpolation along the same graph.
- **Virtual:** event-driven journey legs advanced on MTR arrival/departure timestamps; no entities.
- Activation by player proximity to station areas (spatial index per station), never a global per-tick scan, never forced chunk loading.
- BorderLink: passengers must be separate from real crossings (no fake ServerPlayers, no passports, no doors forced, no stats contamination); integration only via an opt-in event/API.

## Not done / blockers (next agent starts here)
1. Locate the real MTR 4.0.5 Forge artifact/sources (tag name differs; try Modrinth/CurseForge version `4.0.5`, or `git ls-remote --tags` once the tag scheme is known) and verify the classes in finding 3/4 by `javap` on the jar.
2. Runtime experiment: one proxy following a real train at a real stop on a dedicated Forge 1.20.1 server — **not started**.
3. Check the Forge variant of MTR ticket gates (`BlockTicketBarrier*` equivalents) for synthetic-actor entry.
4. Licence check for TSC before any code reuse; confirm with maintainers before creating a repo.
5. Measure tick cost (none measured).

## Addendum: inspected the pinned MTR 4.0.5 Forge jar (`javap`, public API)
Artifact: `build/mtr-lib/mtr-4.0.5.jar` (repo build input; `mods.toml` modId `mtr`, version `4.0.5`, javafml). This **supersedes the "4.0.5 not inspected" blocker**; the table above about the `4.0.6` branch is only upstream source context. All items below are **bytecode/API-level, not runtime-proven.**

- **Confirmed absent in 4.0.5:** no class matching `*Passenger*` anywhere in the jar (0 entries). `org.mtr.core.data.Client` exists but only exposes `getPosition()` / `setPositionAndUpdateRadius(Position,long)` (a player-tracking record).
- **Vehicle model (shared core, `org.mtr.core.data`):** `Vehicle` (`isMoving()`, `simulate(long, …)`, `getHeadPosition()`, `DOOR_MOVE_TIME`), `VehicleExtraData` (`getThisPlatformId/RouteId/StationId()`, `getPreviousPlatformId()`, `getNextPlatformId()`, `getDoorMultiplier()`, `immutableVehicleCars`, `immutablePath`, `iterateRidingEntities(Consumer<VehicleRidingEntity>)`), `VehicleCar` (`getLength/getWidth/getBogie1Position/getBogie2Position/getTotalLength`), `Platform.getDwellTime()`, `VehiclePosition`. `VehicleExtension` (`org.mtr.mod.data`) extends `Vehicle` and is the client/mod-side subclass.
- **Where the authoritative state lives:** `org.mtr.core.simulation.Simulator` runs the railway simulation (core, own thread); the mod-side mirror for rendering is `org.mtr.mod.client.MinecraftClientData`. There is no `MinecraftServerData` class in the jar. So a server-side PassengerLink must obtain vehicles from `Simulator` (or its data holders) — exact accessor/threading path is the **first thing to verify** next (read `Simulator` fields; check thread-safety before touching them from the server tick).
- **Doors:** `getDoorMultiplier()` is the only public door-state signal (non-zero ≈ open/opening); no per-door positions. Door positions must be derived carriage-relative from `VehicleCar` length/width + the vehicle model's floor boxes (what MTRAIPassengers' `CabinBounds` does by reading vehicle resources — client-only resources, so a server needs its own simplified car box).
- **Riding entities:** `VehicleRidingEntity` / `iterateRidingEntities` are keyed on real player UUIDs and are applied through `VehicleRidingMovement` (client). Synthetic passengers must **not** be added there; render/position them separately (packet-only proxy or custom entity moved by PassengerLink along `VehiclePosition`/car pose).
- **Ticket gates:** `BlockTicketBarrier` (`OPEN` property = `TicketSystem$EnumTicketBarrierOpen`, `onEntityCollision2`, `scheduledTick2`) and `TicketSystem.passThrough(World, BlockPos, PlayerEntity, …)` / `getBalance(World, PlayerEntity)` take a **PlayerEntity**. A non-player actor cannot go through `passThrough`; PassengerLink would have to set the barrier's `OPEN` state itself (via a server-side block-state update and scheduled close) or path through the open barrier, without touching player balances. Whether setting `OPEN` from outside has side effects is **unverified**.
- **Forge relevance:** MTR 4.0.5 uses its own mapping layer (`org.mtr.mapping.*`) with the Forge build; PassengerLink should depend on `org.mtr.core.*` data classes (loader-independent) and keep `org.mtr.mod.*` use minimal.

### Revised next steps
1. Read `Simulator` / data holders with `javap -p -c` to find a server-side read path to live `Vehicle`s and how MTR threads access it (blocking issue for the experiment).
2. Minimal experiment (dev-only, separate source set or scratch project, not BorderLink core): on a dedicated server with a depot/route, each server tick (or 5 ticks) for one chosen platform read `getThisPlatformId()`/`getDoorMultiplier()`/`isMoving()` and log; then attach a packet-only proxy to car 0 using the car pose. Requires a built test world with an MTR route — none exists in this repo yet.
3. Everything else in the blocker list above still applies (TSC licence, tick cost, BorderLink event API).

### Addendum 2: server-side read path (javap, 4.0.5; not runtime-proven)
- `Simulator extends Data`; `Data` exposes `sidings`, `depots`, `stationIdMap`, `platformIdMap`. Each dimension has its own `Simulator` (`dimension` field). It ticks via `tick()` and has `run(Runnable)` backed by a private `queuedRuns` queue, which is the apparent thread-safe way to execute code against its data. `Simulator` also keeps `ridingVehicleIds` (UUID→vehicleId, i.e. players only).
- `org.mtr.mod.Init` has **no public accessor for the Simulator list** (only `getRailActionModule(ServerWorld, Consumer)`, `getServerPort()`, `getWorldId(World)`). Candidate routes to reach live vehicles: the `ArrivalsCacheServer` class, the `servlet` package (`MinecraftOperationProcessor`, `ClientServlet`, `RequestHelper`: MTR's own HTTP/queue request path), or reflection on `Init`'s private state. Which is best and stable is **unverified**; using only `Data` snapshots via a servlet-style request is the least invasive and keeps PassengerLink out of MTR's threads.
- Implication for performance: do not read `Simulator` from the server tick thread directly; use `run(Runnable)` or the request path, and cache per-platform "train at platform / doors open / car poses" snapshots at ~5-tick cadence only for stations with a nearby player.
