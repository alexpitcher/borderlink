# ADR 0006 — Showing Minecraft Transit Railway's network on the territory map

**Status:** accepted · **Supersedes** the "not done yet" paragraph of ADR 0003 · **Requested by:** project owner (issue #4 direction: "actual MTR map integration … standalone grid only as the fallback")

## Decision
The dashboard map is a stack of independently switchable layers. Terrain, the coordinate grid, country territory and
equipment markers need nothing but Minecraft. When Minecraft Transit Railway **4.x** is installed three more layers appear:
**MTR stations** (the station areas, in MTR's own colours), **MTR routes** (each route as a line in its colour, following the
real track between its platforms) and **MTR rails** (all track, platforms highlighted). A button lists the layers with their
state; the choice is remembered for the session.

## What was verified (MTR 4.0.5, Forge 1.20.1)
- Release `MTR-forge-4.0.5+1.20.1.jar`, Modrinth version `R05lh1Ys`, SHA-1 `5209416ccc9105d6175f4a0498d5eb6e0db714a8`, MIT
  licence. The jar is an SRG-obfuscated production build with a Mixin refmap.
- It is fetched into `build/mtr-lib/` by `build.gradle` (SHA-1 verified, build fails on mismatch), deobfuscated with
  `fg.deobf`, and put on the **compile-only** and **dev-runtime** class paths. BorderLink's own jar never contains MTR.
- Running MTR inside ForgeGradle's dev environment needs two JVM properties so Mixin can read the SRG refmap
  (`mixin.env.remapRefMap`, `mixin.env.refMapRemappingFile`); `build.gradle` sets them for every run configuration.
- MTR's client data (`org.mtr.mod.client.MinecraftClientData`) is what MTR's own in-world signs and dashboard read. MTR streams
  it to each client for the area around the player; BorderLink reads that same object and adds nothing to the network.

## How it is built
- `core.dashboard.TransitMap` (pure, unit-tested): stations, routes and rails as plain geometry, plus polyline simplification
  and MTR's `|`-separated multilingual names.
- `compat.TransitSource` / `TransitSources`: the only thing the map knows. `TransitSources` checks that the `mtr` mod is loaded
  and is a 4.x release before it touches an MTR class; otherwise the layers are simply absent and the layer list says why
  (not installed / unsupported version / data unreadable). A changed MTR that breaks linking is caught (`Throwable`) and logged
  once; the dashboard keeps working.
- `compat.mtr.MtrReader`: the only class that names MTR types. It samples each rail along MTR's own `RailMath` so curves are
  exact. Each route segment (consecutive platforms) carries an **accuracy**, and the map draws the three differently:
  - `EXACT` (solid): the segment follows a path MTR itself generated for a depot running the route (`Depot.getPath()`),
    and every rail in it joins up end to end.
  - `INFERRED` (dashed): the platforms are joined by a shortest path over the rails the client has (rail length as cost,
    **sidings excluded**). At a junction a real service may take a different branch, so this is a best guess, not MTR's
    route.
  - `APPROXIMATE` (dotted): no connection is known, or a platform is not loaded; the line is straight and the route is not
    reported as complete.
  Finding to be aware of: from MTR 4.0.5's bytecode, depot paths are written by `Depot.serializeFullData` but are not read back
  by `Depot.updateData` (the network deserialiser), so the client very probably never holds them. That is **not
  runtime-verified**; the reader uses a depot path when present and otherwise falls back to `INFERRED`. Junction behaviour is
  covered by `MtrReaderAccuracyTest` (a short direct track against a longer branch the depot path takes).
- **Cache invalidation.** The reader rebuilds when a 128-bit order-sensitive digest (`core.dashboard.Fingerprint`) of the
  stations, platform positions, every rail's geometry, route stop sequences and depot paths changes — not when object counts
  change. Platform-pair path caching uses a `PlatformPair(from, to)` record key, not arithmetic on ids.
- `client.dashboard.layer.*`: the layer implementations. Lines are batched quads; the terrain layer builds one texture per loaded
  chunk (the same idea as MTR's dashboard map — one dynamic texture per chunk — with BorderLink's own colouring and code).

## What was reused and what was not
MTR is MIT licensed, so reuse with attribution is allowed. BorderLink **reads MTR's data through its public classes** (the
integration surface) and follows its dashboard conventions (stations as 50 % tinted areas in their colour, route colours,
pan/zoom/scroll feel, left list + map + right details). It does **not** copy MTR source, textures or widgets: its map widget
is built on MTR's own mapping layer and screen classes, which would tie BorderLink to MTR's multi-version abstraction and make
MTR a hard dependency. MTR's name and data formats are acknowledged here and in the README.

## Limits (honest)
- MTR only sends the client the network near the player (render distance). Routes are listed for the whole dimension, but a
  line is drawn only between platforms that are loaded; the rest show as approximate. The map does not ask MTR for more.
  **Beyond-vicinity viewing — implemented as server-provided tiles.** MTR's own client sends `PacketRequestData` about
  twice a second and prunes everything the answer does not list, so asking MTR for a far region through its packet would evict
  data near the player, i.e. mutate MTR's client data, which BorderLink must not do. Instead the client asks the BorderLink
  server for a **tile** (`TileRequestMessage`, 1024-block grid cell). The server — only when MTR 4.x is present — calls MTR's
  own server operation `get_data` for a radius of 725 blocks around the cell centre (covers the cell corners), copies the answer
  into a BorderLink-owned private `ClientData`, converts it with the pure `MtrNetwork.build` into a compact `TransitMap` and
  sends it (`TileMessage`, `TileCodec`). The client caches tiles (LRU 24) and `TransitMerge` combines them with the vicinity
  data (the vicinity wins for stations/routes by id; a route with more path segments wins; rails are de-duplicated by endpoint).
  It never loads chunks and never touches MTR's server or client data.
  Limits: only players who can open the dashboard may ask; one request in flight and at least 1 s between requests per player;
  the server answers only for the player's own dimension and a valid grid cell; wire caps (400 stations, 300 routes, 2500 rails,
  96 segments per route, 400 points per line, 60000 points total, names 160 chars) applied symmetrically: the writer simplifies any
  line (route segments and rails alike) over 400 points to 400, keeping the first and last point, which is also the reader's limit;
  and a hard encoded-size budget of 1 MiB minus 8 KiB (Forge 1.20.1 sends the tile as one custom payload and vanilla refuses payloads
  over 1,048,576 bytes), items that do not fit are left out. Anything simplified or left out sets the `truncated` flag, which the
  map shows as "distant railways incomplete" in the Stations note; at most 6 cells in view,
  beyond that the map asks the user to zoom in. Status codes: ok, busy, denied, unavailable (no MTR / wrong version), failed;
  denied/unavailable stop further requests for the session. Verified in a real client against the integrated server
  (`-Pdistant`, see `docs/evidence/distant-mtr/`); **not** verified on a dedicated server or with two clients.
- The MTR layers show the dimension the player is in (MTR keeps one client data set per world).
- Only MTR 4.x was built against and tested (4.0.5). Other major versions switch the layers off with a notice.
- Verified in a real client against a railway created through MTR's own `update_data` operation; see `docs/evidence/dashboard/`.

## Evidence
Real-client screenshots, commands and results (and the limitations): [docs/evidence/dashboard](../evidence/dashboard/README.md).
