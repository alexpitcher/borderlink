# ADR 0014 — Each dimension is its own network

**Status:** accepted · **Source of the request:** project owner, issue #147 ("treat each dimension as an independent network by default"; passports "fully separate per dimension", with the choice presented in the Country Admin dashboard, per server, operator-only).

## Decision
1. **A country belongs to the dimensions that hold its territory (and to its creation dimension before any territory is drawn).** Countries imported without a dimension (datapacks or `/borderlink example import`) belong to every dimension until placed so they can be claimed anywhere; countries added or created from a Country Admin block store their creation dimension (`country_origins`) so they stay in that dimension even before their first zone is drawn. `NetworkScope` (`inDimension`, `countriesIn`, `checkpointInDimension`, `scopeInDimension`) is the single definition. Machines take their country from the territory they stand in.
2. **Every workstation, screen and command operates on its own dimension's network.** Country Admin (`DashboardService`), Immigration (`ImmApi`), Border Management (`BmsService`), the Border Operations Console (`ConsoleSettings` / `ConsoleService`), Passport Kiosk destination/eligibility/visa surfaces (`PassengerApi` / `ImmigrationService`), Security device checkpoint bindings (`SecurityDevices` / `SecuritySessions`), generated `FOREIGNERS` lane checkpoints (`AutoCheckpoints`), and `/borderlink` commands & suggestions list and accept only countries, checkpoints, facilities and gates belonging to that dimension's network, refusing cross-dimension mutations server-side.
3. **Independent copies instead of re-keyed data.** Everything is already keyed by country id (passports, policies, agreements, administrators, the ledger). So "the same France in two dimensions" is two countries with two ids: adding a preset again in another dimension makes `borderlink:france_the_nether`. Names and codes only have to be unique among countries that share a dimension. No stored key changes.
4. **Passports follow a per-server switch, default off.** Off: a checkpoint refuses a passport issued by a country outside its dimension's network (`DenialReason.OTHER_NETWORK`), kiosks do not issue visas or residence permits to another network's passports, and `FOREIGNERS` lanes list only foreign countries of that dimension. On: foreign-dimension passports are accepted like any foreign passport. The switch is stored in the world data (`passports_across_dimensions`) and changed from the dashboard by operators only, with an audit entry.

## Migration
None is needed. Existing ids, passports and territory are untouched, and each existing country simply belongs to the dimensions its territory is in. Legacy saves without `country_origins` load cleanly with empty origins, and saves from before `passports_across_dimensions` load with it off. A legacy country with territory in several dimensions stays shared across them until its zones are removed from all but one; nothing is reassigned automatically.

## Rejected alternatives
- *Key `Definitions` by (dimension, id)*: touches about 130 call sites and the save format for the same observable result.
- *Filter only the dashboard UI*: the issue asks for server-side isolation.
- *A per-country passport setting*: owner chose one per-server operator switch.

## Known limits
- With `passports_across_dimensions` turned on, two countries with the same display name in different dimensions (preset copies) share that display name on global passport items and are distinguished by country id.
- The dashboard's dimension button has only the current dimension to offer, so walking to another dimension's workstation is how you switch networks.
