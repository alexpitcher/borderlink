# MTR's web map: what it really exposes, and what that means for the railway portal (#133)

Audit only, as the issue's first step asks ("inspect the pinned MTR/TSC web map and the APIs it actually supports"). Nothing is built, deployed or opened to a network. Facts marked **[bytecode]** were read from the pinned MTR 4.0.5 jar with `javap` (`org.mtr.core.Main`, `org.mtr.core.servlet.*`, `org.mtr.core.map.*`, `org.mtr.mod.Init`, `InitClient`); facts marked **[run]** were observed on real Forge 1.20.1-47.4.28 with the shipped modpack, in a world, on the Core box on 15 December 2026 (raw captures in [`docs/evidence/web-map-133/`](../evidence/web-map-133/)).

## 1. What is there
MTR 4 embeds the Transport Simulation Core, and with it a **Jetty 9.4.54 web server**, in every game that hosts a world (single-player included) **[bytecode, run]**.

| Path | What | Source |
|---|---|---|
| `/` | The "Transport System Map" single-page app (a static site compiled into `WebserverResources`, about 2 MB of classes) | `Main$MainWebServlet` |
| `/mtr/api/map/*` | MTR's own JSON API, `SystemMapServlet`: `stations-and-routes`, `departures`, `arrivals`, `clients`, `directions` | **[bytecode]** |
| `/oba/api/where/*` | A OneBusAway-compatible API, `OBAServlet`: `agencies-with-coverage`, `agency`, `current-time`, `route`, `routes-for-agency`, `routes-for-location`, `route-ids-for-agency`, `schedule-for-route`, `schedule-for-stop`, `arrival-and-departure-for-stop`, `arrivals-and-departures-for-stop`, `arrivals-and-departures-for-location`, `block`, `shape`, `register-alarm-for-arrival-and-departure-at-stop`, `cancel-alarm`, `report-problem-with-stop`, `report-problem-with-trip` | **[bytecode]** |

The port comes from MTR's server config (`Server.getWebserverPort`) and is moved to the next free one if taken (`Init.findFreePort`): 8888 in this run. Responses carry `Access-Control-Allow-Origin: *`. `SystemMapServlet` caches its responses (windows of 3 s and 30 s appear in it; which endpoint uses which was not traced). MTR also ships **Dynmap and Squaremap** updaters (`UpdateDynmap`, `UpdateSquaremap`); neither mod is installed here.

## 2. What was observed **[run]**
Flat world with no stations, `bl_bms_showcase`, one player ("Dev"), no flags or config changes.

| Request | Result |
|---|---|
| `GET /` | 200, the map app (it loads Material Icons from `fonts.gstatic.com`) |
| `GET /mtr/api/map/stations-and-routes[?dimension=0]` | 200, `{"stations":[],"routes":[],"dimensions":["minecraft/overworld","minecraft/the_nether","minecraft/the_end"]}`; with no `dimension` it answers for all |
| `GET /mtr/api/map/departures?dimension=0`, `.../arrivals?dimension=0` | 200, empty lists (no stations) |
| `GET /mtr/api/map/clients?dimension=0` | **200, `{"id":"380df991-...","name":"Dev","x":100,"z":-4,...}`** |
| `GET /mtr/api/map/stations-and-routes?dimension=99` | 400 |
| `GET /oba/api/where/agencies-with-coverage.json`, `current-time.json` | 200, a single stock agency "My Agency" |
| socket | `0.0.0.0:8888` and `[::]:8888` listening: **every interface** |

**No request needed a key or a login.** Not exercised: the payloads of a real network (the world had no stations, so `stations-and-routes`, `departures`, `arrivals` and the OBA stop/route calls were seen empty), `directions` (the journey planner takes start and end positions or station names and a time, `DirectionsRequest`; its response was not fetched), and `POST` (the base servlet has a `doPost`; not used here).

## 3. What this means for #133
- **Public by default, and one endpoint leaks private player data.** Anything that can reach the port can read every online player's **UUID, name and X/Z position** from `clients`, with no authentication and cross-origin access allowed. The issue says "no passport records or private player information on public routes", so MTR's port must not be exposed as it stands. (This is MTR's behaviour, not BorderLink's: BorderLink adds no routes.)
- **No privileged surface exists to protect.** MTR's operations (edit routes, depots, sidings) are an internal message queue (`Main.sendMessageC2S`), not HTTP. The web API is read-only apart from the OBA `register-alarm` and `report-problem` calls, which this audit did not test. So "authenticated scoped operator inventory and controls" is **not** something to reuse; it does not exist and would be new.
- **The issue's public features, against what MTR gives:**

| Wanted | MTR 4.0.5 | Verdict |
|---|---|---|
| Live departures and arrivals | `departures`, `arrivals`, OBA `arrivals-and-departures-for-stop` | reuse |
| Routes and stations | `stations-and-routes`, OBA routes and shapes | reuse |
| Journey planning | `directions` | reuse (payload to verify on a real network) |
| Disruptions | no endpoint found; OBA has only `report-problem-with-*` | gap |
| Operator inventory, status, controls | none | gap (and needs the server-side authorization the issue requires) |
| A map page | `/` | reuse; it fetches fonts from a third-party host, which matters for an offline or privacy-minded deployment |

## 4. Hooks, if BorderLink were ever to add routes
`Init.createWebserverSetup(Consumer<Webserver>)` stores a **single static consumer** that is applied to the Webserver when it is created, and `Webserver.addServlet(ServletHolder, path)` is public **[bytecode]**. MTR's own `InitClient` sets that slot, so a dedicated server (no client) has it free, while a single-player game has MTR's client occupying it and a second caller would **replace** it. Jetty and the servlet API are relocated inside `org.mtr.libraries`, so any servlet would be written against MTR's shaded classes. Not tried; this is a lead, not a verified path.

## 5. Options and a recommendation
| # | Option | Cost / risk |
|---|---|---|
| A | **Do not expose MTR's port; front it with a filtering reverse proxy** that only forwards the routes the owner wants public (everything except `/mtr/api/map/clients`) and adds its own auth for anything else. No mod code. | Needs a host and a proxy config; hosting and auth are Alex's decision (the issue). Untested here. |
| B | **A BorderLink read-only servlet** on the same web server (`/borderlink/api/*`) for BorderLink-specific public data (open checkpoints and their status; never passport or crossing records), via the hook above. | Uses a single-slot static hook and MTR's shaded Jetty; fragile across MTR versions. Only after the owner wants it. |
| C | **Dynmap / Squaremap** for a map with player privacy settings, fed by MTR's own updaters. | A new mod dependency; the pack does not have one. |

Recommendation: **A for any public exposure**, and treat the `clients` endpoint as the first thing to block. Defer **B** until there is a concrete BorderLink dataset someone wants public. Keep operator controls out of scope until a hook for them exists (see #130, #132). This matches the issue's own phasing ("authenticated scoped operator ... after safe server hooks exist") and its "no second simulator or standalone duplicate map".

## 6. Decisions for the owner
1. Is the web map meant to be public at all? If yes, who hosts the proxy, and is a hostname/TLS in scope?
2. Is hiding `clients` entirely acceptable, or should players opt in to being shown?
3. Does a BorderLink-specific public dataset (B) have an actual use yet?

## 7. Not verified
- Payloads with real stations, routes and departures; the `directions` response; `POST` behaviour; the OBA alarm and report endpoints.
- The `createWebserverSetup` hook on a dedicated server, and whether MTR's server config changes the bind address.
- A proxy configuration of any kind.
- The behaviour of Dynmap/Squaremap integration.
