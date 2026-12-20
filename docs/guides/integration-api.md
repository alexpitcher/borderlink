# Integration API for other mods

BorderLink offers a small, read-only, versioned API in `io.github.alexpitcher.borderlink.api` (requested by RailwayLink, #230, #232). Everything outside `api` and `api.event` is internal and may change in any release. The API never changes border state and it is never an authorisation: BorderLink alone decides immigration.

Your mod keeps BorderLink optional: check `ModList.get().isLoaded("borderlink")` and only touch the API from code that runs when it is.

## Version policy

`BorderLinkApi.API_VERSION` is `major * 1000 + minor`. A removal or changed meaning bumps the major; an addition bumps the minor. Check once at startup:

Binary compatibility is part of the promise: within a major, a constructor or method an older consumer was compiled against is kept (as an overload) rather than replaced. `ApiCountry` gained `languages` in 1.5 and still has its three-argument constructor (empty languages), so a consumer built against 1.0-1.4 keeps linking; `BorderViewTest` checks it.

```java
if (!BorderLinkApi.isCompatible(1000)) { /* disable the integration and log why */ }
```

A unit test (`PublicApiSurfaceTest`) fails if a public signature exposes anything but JDK types, `MinecraftServer`, `ServerPlayer` or the API records, so a consumer never needs an internal class.

## Queries (server thread)

```java
BorderLinkApi api = BorderLinkApi.of(server);
api.countries();                                   // id, display name, 0xRRGGBB colour, languages (own order), ordered by id
api.regions("minecraft:overworld");                // inclusive block-column rectangles; null = every dimension
api.countriesAdministeredBy(playerUuid);           // named administrators of a country
api.isGlobalAdministrator(serverPlayer);           // operator level or singleplayer owner (all countries)
api.countryAt(dim, x, z);                          // "" when in no country
api.countriesIn(dim, x1, z1, x2, z2);              // countries touching an inclusive area
api.crossings(dim, fromX, fromZ, toX, toZ);        // ordered changes of country along a straight line
api.countriesAlong(dim, fromX, fromZ, toX, toZ);   // distinct countries visited, in order
```

### Agreed edge cases

- **Overlap.** Regions of different countries never overlap (the server refuses the edit), so a position is in at most one country. Regions of the same country may overlap and are one territory.
- **No country.** A position in no region is in no country: `""` / empty set. A line leaving a country onto open land is reported as a crossing with an empty side (`betweenCountries()` is false); filter on that for real borders only.
- **Block edges.** A region owns whole block columns and both corners are inside it. A line runs between the *centres* of its two end columns, and a region owns the continuous square `[minX, maxX+1) x [minZ, maxZ+1)`. The country on each stretch is decided at the stretch's midpoint, so a line along an edge or through a corner still has one deterministic answer. Two touching regions give one crossing at the shared edge.
- **Dimensions.** Regions never apply across dimensions; every query takes the dimension.
- **Order.** Crossings are ordered from the first position to the second. `t` is 0.0 at the first column's centre and 1.0 at the second's.

Change notifications and control points are separate requests (#231, #233).

## Change notifications (#231)

`BorderLinkChangedEvent` is posted on the Forge bus (`MinecraftForge.EVENT_BUS`), server side, once per change, however it was made:

| Kind | When | `regionId` |
|---|---|---|
| `COUNTRY_CREATED` / `COUNTRY_UPDATED` / `COUNTRY_DELETED` | any definition change (name, colour, entry rules, ...) | empty |
| `BORDER_ADDED` / `BORDER_CHANGED` / `BORDER_REMOVED` | a region of the country appeared, moved/resized, or went | the region |
| `ADMINS_CHANGED` | the country's named administrators changed | empty |

`countryId()` is always the affected country. Moving a region from one country to another posts `BORDER_REMOVED` for the old country and `BORDER_ADDED` for the new one; deleting a country also posts `BORDER_REMOVED` for each region and `ADMINS_CHANGED` if it had administrators. The event is posted after the change is applied, so `BorderLinkApi` already shows the new state. It carries no player data. Listeners must be quick and must not throw (logged and swallowed). Changes made while the server is stopped (for example editing the data file) are not events; read the API once at startup.

## Border control points (#233)

`api.controlPoints(dimension)` (API 1.1) lists the gates that currently check a border crossing: id, dimension, block position, the country the gate **stands in**, the **origin** and **destination** countries, the country whose **authority** runs it, and `active`.

- **A control point belongs to a pair of countries** (the direction it checks, origin to destination) and has a position. The authority is separate because a foreign authority may operate a gate on another country's soil.
- **`active`** is true when the gate is set up as a crossing and its operator has not closed it or put it into maintenance. It does not follow an opening schedule and does not mean the gate's chunk is loaded.
- A gate that is not yet set up (no direction chosen), outside every country, or of an uninstalled type is not listed.
- A station is "a border station" when a control point's position is inside or next to it; BorderLink does not define stations, so that test stays in your mod.

`BorderLinkChangedEvent` also posts `CONTROL_POINT_ADDED`, `CONTROL_POINT_CHANGED` (re-directed, moved, closed, reopened) and `CONTROL_POINT_REMOVED`, with `controlPointId()` set and `countryId()` the authority country.

## Advisories (#229)

`api.advisories()` (API 1.2) lists what a station board or announcement may tell passengers about border crossings now. There is **no separate advisory store**: an advisory is derived from existing state, so it cannot disagree with the gates.

| Kind | Source |
|---|---|
| `CROSSING_CLOSED` | an operator closed a control point in the Border Management System |
| `CROSSING_MAINTENANCE` | an operator put it into maintenance |

Each advisory has a stable `id` (`<controlPointId>:<kind>`), the crossing's origin, destination and authority countries, a **translation key** (`borderlink.advisory.crossing_closed` / `..._maintenance`, shipped in en, fr and de), its `%s` arguments (origin then destination display name) and a start time in epoch milliseconds. The end time is not known in advance, so the advisory simply stops being listed.

`BorderLinkChangedEvent` posts `ADVISORY_STARTED` and `ADVISORY_ENDED` (`controlPointId()` holds the advisory id, `countryId()` the authority). Changing from closed to maintenance ends one and starts the other.

Deliberately **not** advisories: individual entry restrictions and blacklists (they name people), and security alarms (transient, tick-based and lost on restart; their detail is not for the public). Extra checks in force are not modelled in BorderLink today. They can be added later as new kinds without a major version bump.

## Approvals for international services (#234, ADR 0016)

A mod that runs an international railway service asks each crossed country to approve it; the country's administrators answer in BorderLink. API 1.4:

```java
var route = List.of("fr", "uk");                                 // the complete list of countries the service crosses
api.approvals("eurostar-1");   // per country: REQUESTED / APPROVED / DENIED / WITHDRAWN, who decided, when, their note
api.mayEnter("eurostar-1", "fr"); // the entry rule: true only while France has APPROVED it
var asked = api.requestApprovals("eurostar-1", route, "Eurostar");
if (!asked.complete()) { /* unknown or unstorable countries: asked.unknown(), asked.notStored(); do not run the service */ }
api.isCleared("eurostar-1", route);   // true only when EVERY country in `route` (your complete, current list) has approved; empty route = false
api.forgetService("eurostar-1"); // when your service no longer exists; posts APPROVAL_REMOVED per country (drop what you cached)
```

- **The service id is yours**: any opaque text up to 64 characters, stable for the life of the service. BorderLink never depends on your mod.
- **Allowed answers:** REQUESTED to APPROVED or DENIED; APPROVED to WITHDRAWN; DENIED or WITHDRAWN back to APPROVED. A new request reopens a DENIED or WITHDRAWN one.
- **Who answers:** only an administrator of that country (or a global administrator), from the **Services** tab of the immigration screen (the same screen as policy and agreements). Another mod can only *ask*; there is no API to answer.
- **Events:** `BorderLinkChangedEvent` posts `APPROVAL_REQUESTED / APPROVED / DENIED / WITHDRAWN` with `serviceId()` and the answering `countryId()`.
- **Entry rule (owner decision):** a service **may not enter a country that has not approved it.** `mayEnter(service, country)` is false when never asked, requested, denied or withdrawn. Check it before departing towards a country and at each border. A service with no authority for a country must not enter it, but one already inside must still be able to leave (see below).
- **Withdrawal and running trains:** BorderLink only publishes the state; it never moves or stops a train. A consumer that halts a service because `isCleared` (or `mayEnter` for a country ahead) turned false should do it **at the next station where passengers can leave**, never between stations, and must let passengers already on board get off and the train return to its depot (safe egress, AGENTS.md).
- Deleting a country drops its approvals. Approvals are saved in the world and survive restarts.
