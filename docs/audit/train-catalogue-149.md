# Train catalogue audit (#149)

Static audit of the rolling stock in the pinned modpack, from `modpack/tools/audit_trains.py` (reads `assets/*/mtr_custom_resources.json` of the jars in `modpack/third-party.json`; never launches Minecraft, never modifies a jar). Each entry is one car or variant (cab, trailer, livery), not one train: 1,159 entries across four packs.

| Pack | Entries | No description | No `iso_3166` tag | No region in name or tag | `iso_3166` contradicts the name |
|---|---:|---:|---:|---:|---:|
| MTR 4.0.5 | 423 | 423 | 41 | 41 | 8 |
| MTR London Underground Trains 1.0.5-beta.3 | 103 | 103 | 69 | 0 | 0 |
| MTR France Addon 2.0.1 | 613 | 276 | 584 | 264 | 2 |
| MTR Renfe Addon 4.0.2-hotfix.1V | 20 | 0 | 20 | 6 | 0 |
| **Total** | **1,159** | **802** | **714** | **311** | **10** |

"No region in name or tag" uses a small keyword table (country, city, operator words) and is a lower bound: `Class 345` is counted although a UK reader knows it. "Contradicts" is also heuristic. Examples: MTR's own `london_underground_d78_*` (8 entries) is tagged `iso_3166:HK`; the French addon's `MI 79/84 IDFM Cab (Double, Mini)` is tagged `HK`.

## How the in-game selector works (from MTR 4.0.5 bytecode, not yet seen in the game)
- The list shows `VehicleResource.getName()`; the typed search is a case-insensitive substring match on that displayed name only (`DashboardList` lowercases `DashboardListItem.getName` and the term and calls `String.contains`).
- The `description` is shown in a side panel for the highlighted entry but is not searched. `tags` (including `iso_3166:XX`) are not searched either.
- So "searching `Russia` or `France` finds trains" is only achievable by putting the region **in the `name`** of each entry.
- Names are literals in the pack JSON, not translation keys, so a lang/resource-pack override cannot change them. Entries are registered by `id`, and MTR logs `MTR {} resource contains duplicated id {}!` for a repeat; which entry wins was not tested, so overriding an add-on's entry from a second pack is not a safe route. One id (`minecart`) is already duplicated inside MTR itself.
- Russian rolling stock is not in the pack at all (#108), and the Russian Metro addon has no vehicle entries.

## What that means for #149
A visible region in every title cannot be delivered by BorderLink's own data alone, because the titles live in third-party pack JSON. The routes are:

1. **Upstream fixes** (name, description, `iso_3166` tag) to the four packs, e.g. the D78 tag. Correct and durable, but not in our control.
2. **A repacked copy of each add-on** with edited names. Rejected by the issue itself ("avoid modifying third-party binaries or redistributing unlicensed assets").
3. **A small BorderLink client-side display hook** (optional MTR integration, kept out of the core dependency chain) that decorates the displayed name from a BorderLink-owned `family -> region, operator, service type, description` table. It leaves ids and saves untouched and can cover entries whose packs have no tags. It needs a mixin or event into MTR's selector, which must be proven in the real game on the Windows test machine.
4. **Convention plus audit only** for what BorderLink ships, and this script as the completeness check for future additions.

This PR delivers (4): the audit tool and this report. It does not change any train name.
