# TransitManager and MTR operator control: audit for RailwayLink (#130)

Audit only, as the issue's first step orders ("audit TransitManager, its exact licence, source revision, MTR APIs and port feasibility from Fabric 1.20.4 to Forge 1.20.1 / Java 17 / MTR 4.0.5"). Nothing is built, ported or added as a dependency. Sources: the TransitManager repository (cloned and read, 15 December 2026), the GitHub API, and the pinned MTR 4.0.5 Forge jar read with `javap` **[bytecode]**. **Nothing was run**: TransitManager is a Fabric mod and cannot load on this Forge pack, so every "exists in our jar" below is a symbol check, not a working port.

## 1. What TransitManager is
| | |
|---|---|
| Repository | `DistrictOfJoban/TransitManager`, "Small server-side MTR Addon", 4 stars, not archived, last pushed 14 December 2026 |
| Licence | **MIT** (`LICENSE`, `fabric.mod.json` and the GitHub API agree; copyright 2026 AmberFrost) |
| Revision read | branch `4.0.0` head `de2b0b785c9ff662c48c03e875831b0138dd688d` (13 December 2026, "Better station name matching"). The newest release tag `v2.0.0-beta.3` (30 November 2026) points at `06b949936783dc0557fda445805ce623e5945665`, which I did **not** diff against the branch head |
| Version | 2.0.0 beta; built for **Fabric, Minecraft 1.20.4, against MTR 4.0.5** (`gradle.properties`); declares `minecraft >=1.20.1 <=1.20.4`, `mtr >=4.0.4` |
| Releases | the only 1.20.4 binary is `2.0.0-beta.2`; `beta.3` has **no attached file**; the 1.x builds for 1.17 to 1.19 are for MTR 3. **There is no Forge build and none for 1.20.1.** The README says ports to older versions are "planned in the future" |
| Size | 28 Java files, about 1,700 lines |

What it does (README and source): OP-level-2 commands, **no operator or ownership concept**: `/train` (info, `deploy`, `clear`, `dwell reset|skip|set`, `jump ...`), `/platform`, `/mtr generatePath|clearTrains`, `/tsc ping|freeze`, `/warpsta`, `/warpdepot`; a `shearPSDOpLevel` config; three read-only HTTP servlets on MTR's web server (`/mtrtm/api/depot/*`: depot listing, schedule); and a mixin that hides chosen players from MTR's `clients` map endpoint (`SystemMapServletMixin`, relevant to #197; which command feeds `playersHiddenFromTsm` was not traced).

## 2. How it drives MTR
It does not use a public API. It reaches into MTR/TSC internals with **12 Mixins, all `remap = false`**: accessors and invokers for `Vehicle` (`deviation`, `manualCooldown`, `getPosition`), `VehicleSchema` (`railProgress`, `nextStoppingIndexAto`, `speed`, `elapsedDwellTime`), `VehicleExtraData` (`removeRidingEntitiesIf`, `hasRidingEntityUpdate`, `setStoppingPoint`), `Siding` (`vehicles`, `departures`, three path lists), `Main` (`simulators`, `webserver`), `Init` (`main`), `NameColorDataBaseSchema` (`data`); plus injections into `Simulator.tickUntilCaughtUp`, `Vehicle` (a stopping-point reset), `Main.<init>` (before `Webserver.start`, to add its servlet), `BlockPSDTop.onUse2` and a **synthetic lambda**, `SystemMapServlet.lambda$getClients$6`. Fabric-specific code is small: `CommandRegistrationCallback`, `ServerPlayConnectionEvents.DISCONNECT`, `FabricLoader` for the config path, and **kaleido-config** (jar-in-jar) for the config file.

## 3. Port feasibility, checked against the pinned MTR 4.0.5 Forge jar **[bytecode]**
Every symbol TransitManager's mixins name exists in `MTR-forge-4.0.5+1.20.1.jar` (the simulation core is shared between loaders): `Vehicle.manualCooldown/deviation/startUp/simulateInDepot`, `VehicleSchema.railProgress/nextStoppingIndexAto/speed/elapsedDwellTime`, `VehicleExtraData.removeRidingEntitiesIf/hasRidingEntityUpdate/setStoppingPoint/getSidingId/immutablePath`, `Siding.vehicles/departures/pathSidingToMainRoute/pathMainRoute/pathMainRouteToSiding`, `Data.sidingIdMap`, `Simulator.tickUntilCaughtUp`, `Main.simulators/webserver`, `Init.main`, `BlockPSDTop.onUse2`, `SystemMapServlet.lambda$getClients$6` (and exactly one `Webserver.start()` call in `Main.<init>`).
- **What that proves and does not.** The names exist; **signatures, field types and behaviour were not compared** (for example, `Simulator.sidingIdMap` is inherited from `Data` and the code still compiles against it). A synthetic lambda name such as `lambda$getClients$6` is the most fragile of these: it exists in 4.0.5 and can change in any rebuild.
- **Port work (estimate from reading, not measured):** replace the three Fabric calls with Forge events (`RegisterCommandsEvent`, `PlayerLoggedOutEvent`, a config), replace kaleido-config, and rebuild against the Forge MTR with Forge's mixin set-up. Because the mixins are `remap = false` and target MTR classes only, the MTR-facing half should carry over. Minecraft 1.20.4 to 1.20.1 API differences in the command code were **not** examined.
- **Licence is not an obstacle:** MIT allows vendoring, modifying and redistributing with the notice kept; the repository's own MIT is compatible. Whether to fork, vendor or depend is the maintainers' call.
- **Distribution:** no Forge artefact exists, so BorderLink or a RailwayLink companion would have to build and ship its own port; there is no upstream jar to pin in the `.mrpack`.

## 4. What MTR 4.0.5 gives natively for operators and ownership
- **No ownership or operator concept.** The data classes (`Depot`, `Route`, `Siding`, `Station`, `Platform`) extend `NameColorDataBase`, which carries only an id, name, colour and transport mode. The only "agency" in the jar is the OneBusAway stub (`org.mtr.core.oba.Agency`), which answered with a single stock "My Agency" in the #197 run. So **operators, membership, roles and service/depot/train ownership are new data, ours to store** (keyed by MTR's stable long ids).
- **No server-side permission gate found on mutations.** MTR's data-changing packets (`PacketUpdateData`, `PacketDeleteData`, `PacketDepotGenerate`, `PacketDepotClear`, `PacketDepotInstantDeploy`, signal, sensor and PIDS config packets) contain **no permission, op or creative checks** in their own classes. The only `hasPermission` I found is `MinecraftClientData.hasPermission()`, which the dashboard screen uses to enable its buttons, i.e. **a client-side check**. Where the server decides who may open or use the dashboard (the dashboard item or the packet base in `org.mtr.mapping`) was **not traced**. So "enforce on the server including native MTR mutation paths" (the issue's wording) means intercepting those packets or the `UpdateDataRequest` path, and **no supported hook for that was found**.
- **Control surface exists, un-gated:** `Vehicle.startUp` (deploy), `Depot.generateDepotsByName`, dwell and stopping-point fields: what TransitManager reaches with mixins. MTR publishes no API for them.
- **Reads are plentiful** (see #197, #200): departures, arrivals, vehicles and positions via `SystemMapServlet`, `NearbyAreasRequest` and the simulator, which is what "scoped inventory first" would use.

## 5. Against the issue's acceptance
| Acceptance item | Verdict |
|---|---|
| Reuse rather than recreate the simulator | yes: MTR/TSC keeps trains, positions, timetable and predictions |
| Operator registry, membership, roles, ownership, multiple operators per country | **new**; nothing to reuse (TransitManager has none) |
| Read-only scoped inventory | feasible from MTR's data over its existing channels; a BorderLink-side store keyed by MTR ids |
| Dispatch, hold, deploy, dwell controls | **reuse TransitManager's approach** (the same internals), via a Forge port or a thin MTR-core call; no supported MTR API |
| Server-side authorization incl. native mutation paths | **specific blocker:** MTR has no permission layer to extend; stopping a non-owner's native edit needs packet/data-path interception that is **not verified** to be possible on this pin |
| Audit, restart persistence, safe migration of existing routes | ours (the world-data pattern used for tickets and the ledger); existing routes start unowned |
| Two operators, real services, an authorized change moves live predictions, an unauthorized one is rejected, on Core | **not demonstrated**; needs the #129 fixture |

## 6. Proposal
1. **Do not start with enforcement.** First slice that can be real: an operator registry and ownership store (pure core, persisted, tested) plus a read-only scoped inventory, with no MTR mutation at all.
2. **Controls second, as a thin adapter:** deploy/hold/dwell through the same MTR internals TransitManager uses, gated by BorderLink's own role check **at BorderLink's entry points** (a command or console action). This is honest authorisation of *BorderLink's* controls; it does not stop someone using MTR's own dashboard.
3. **Native edit-path enforcement only after a spike** proves a hook (a Forge event on MTR's packet handling or a mixin on the `UpdateDataRequest`/server packet handler) works on 4.0.5; until then report it as unavailable, as the issue directs ("report the specific blocker rather than claiming enforcement").
4. **Port TransitManager only if the owner wants its commands themselves.** It is MIT and the symbols match, but its code is a command layer, not the registry; porting buys the controls, not the operator model.

## 7. Decisions for the owner
1. Is a BorderLink-side operator registry acceptable with controls gated at BorderLink entry points only, leaving MTR's own dashboard open to anyone who can open it?
2. Fork/vendor TransitManager's MIT code into a RailwayLink companion, depend on an upstream Forge port if one appears, or reimplement the three controls we need?
3. Repository placement and naming of the companion (the issue leaves this to the owner).

## 8. Not verified
- No build, port or run of TransitManager; Fabric to Forge differences beyond the three calls named; signatures behind the matching symbol names.
- The server-side rule for who may open MTR's dashboard and send its packets; whether any hook can veto them.
- The difference between tag `v2.0.0-beta.3` and the branch head I read; kaleido-config's licence; who controls `playersHiddenFromTsm`; TransitManager's servlet authentication.
