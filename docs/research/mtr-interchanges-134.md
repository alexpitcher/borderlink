# Multimodal interchanges on MTR 4.0.5: what the network model already gives (#134)

Audit only, as the issue's first step asks ("audit available API first"). Nothing is built. Everything here is **[bytecode]**: read from the pinned MTR 4.0.5 jar with `javap` (`org.mtr.core.data.Station`, `StationExit`, `Route`, `RouteType`, `TransportMode`, `Data`; `org.mtr.core.directions.*`; `org.mtr.core.map.*`). **No interchange was built or planned in a game**, so every "reuse" below is a reading of the model, not a demonstrated journey; the issue's demonstration is left as the next slice.

## 1. How MTR models an interchange
- **A station is an area.** Stations are areas (`AreaBase`). `Data` links two stations as **`connectedStations`** whenever their areas **intersect** (`Station.intersecting(AreaBase)`), so a station complex is made by overlapping station areas. There is no separate "interchange" object.
- **Exits.** `StationExit` has a name and a list of destinations; this is what station signs list as exits.
- **Interchange routes.** `Station` computes, per connected station, the routes grouped by colour (`getOneInterchangeRouteFromEachColor`, `getInterchangeStationToColorToRoutesMap`). The railway-sign renderer and screen (`RenderRailwaySign`, `RailwaySignScreen`) use `connectedStations`, so native interchange wayfinding on signs already exists (#81).
- **Modes.** `TransportMode` has exactly four values: **`TRAIN`, `BOAT`, `CABLE_CAR`, `AIRPLANE`**. A route's `RouteType` is `NORMAL`, `LIGHT_RAIL` or `HIGH_SPEED`. So **trams and metros are routes inside the train mode (light rail), and there is no bus mode.**
- **Zones.** Each station has three fare zones (`getZone1..3`); that belongs to fares, not interchanges (see ADR 0015).

## 2. How MTR plans a journey with transfers
`org.mtr.core.directions` contains a real journey planner: `DirectionsFinder` feeds a **Connection Scan Algorithm** (`ConnectionScanAlgorithmProcessor`) over a `Graph` of platform connections, with a live `Arrivals` table. Its constants: **`MAX_WALKING_DISTANCE = 500`** and **`WALKING_SPEED = 0.004`**. Requests are `DirectionsRequest` (start and end position or station name, and a start time) and answers are `DirectionsResponse` lists of `DirectionsConnection`. It is exposed over HTTP as `/mtr/api/map/directions` (see the web-map audit in #197). Units were not stated in the bytecode: 500 reads as blocks and 0.004 as blocks per millisecond (4 blocks a second), but that is an inference.

## 3. Against the issue
| The issue asks for | What MTR gives | Verdict |
|---|---|---|
| Rail, metro, tram | one train mode, with light rail for trams | reuse |
| **Bus** | **no bus mode** | **gap** (the issue also says no new mandatory dependency) |
| Boat, cable car, air | `BOAT`, `CABLE_CAR`, `AIRPLANE` modes exist | reuse |
| Station complexes and interchange links | overlapping station areas become `connectedStations`; signs list interchange routes | reuse (a building convention, no code) |
| Practical walking paths and time | transfers are found by straight-line distance within 500 at a fixed walking speed; the planner does not walk a real path through the geometry | partial: a time estimate, not a path |
| Clear interchange wayfinding | signs (#81) and PIDS (#82) already show connections and exits | reuse |
| Step-free options "where real paths exist" | **no accessibility data found** in `Station`, `StationExit` or the planner | gap; per the issue it must not be invented |
| A journey across a multi-mode interchange with real service and transfer data | the planner plus live arrivals can answer this | **not demonstrated** (next slice) |

## 4. Proposal
1. **No code first.** Document the convention (overlap station areas to make a complex, name exits for destinations) in the builder guide, and use the reusable test railway (#129) as the place to demonstrate it.
2. **Demonstrate before building anything:** in a world with two stations of different routes (and one light-rail route) whose areas overlap, call the planner (`directions`) from one far platform to another and read the transfer leg. This shows whether MTR already produces the interchange journey the issue wants. It needs MTR running with stations, which the lab world used for #133 did not have.
3. **Accessibility** only as owner-authored data (a per-exit or per-link flag the builder sets), never inferred; deferred until the owner wants it.
4. **Bus** stays out unless the owner chooses a mod for it (a new dependency the issue rules out as mandatory).

## 5. Not verified
- That `directions` actually returns a walking leg between two overlapping stations, and how it prices the walk (the units above are inferred).
- Whether `MAX_WALKING_DISTANCE` also limits a transfer inside one complex.
- Anything about how a real overlap behaves in a game (platform assignment, signs, PIDS rows).
- Whether other pinned mods (JCM, the regional add-ons) add interchange behaviour of their own.
