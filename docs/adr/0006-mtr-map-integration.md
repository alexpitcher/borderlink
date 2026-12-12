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
  exact, and traces each route between consecutive platforms with a shortest-path search over MTR's rail graph (rail length as
  cost). Where two platforms are not joined in the data the client has, the line is drawn straight and the route is marked
  incomplete rather than invented.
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
  line is drawn only between platforms that are loaded; the rest show as incomplete. The map does not ask MTR for more.
- The MTR layers show the dimension the player is in (MTR keeps one client data set per world).
- Only MTR 4.x was built against and tested (4.0.5). Other major versions switch the layers off with a notice.
- Verified in a real client against a railway created through MTR's own `update_data` operation; see `docs/evidence/dashboard/`.

## Evidence
Real-client screenshots, commands and results (and the limitations): [docs/evidence/dashboard](../evidence/dashboard/README.md).
