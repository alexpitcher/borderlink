# Integration API for other mods

BorderLink offers a small, read-only, versioned API in `io.github.alexpitcher.borderlink.api` (requested by RailwayLink, #230, #232). Everything outside `api` and `api.event` is internal and may change in any release. The API never changes border state and it is never an authorisation: BorderLink alone decides immigration.

Your mod keeps BorderLink optional: check `ModList.get().isLoaded("borderlink")` and only touch the API from code that runs when it is.

## Version policy

`BorderLinkApi.API_VERSION` is `major * 1000 + minor`. A removal or changed meaning bumps the major; an addition bumps the minor. Check once at startup:

```java
if (!BorderLinkApi.isCompatible(1000)) { /* disable the integration and log why */ }
```

A unit test (`PublicApiSurfaceTest`) fails if a public signature exposes anything but JDK types, `MinecraftServer`, `ServerPlayer` or the API records, so a consumer never needs an internal class.

## Queries (server thread)

```java
BorderLinkApi api = BorderLinkApi.of(server);
api.countries();                                   // id, display name, 0xRRGGBB colour, ordered by id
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
