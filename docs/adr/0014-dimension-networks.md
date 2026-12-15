# ADR 0014 — Each dimension is its own network

**Status:** accepted · **Source of the request:** project owner, issue #147 ("treat each dimension as an independent network by default"; passports "fully separate per dimension", with the choice presented in the Country Admin dashboard, per server, operator-only).

## Decision
1. **A country belongs to the dimensions that hold its territory.** It has no dimension field. A country with no territory yet belongs to every dimension (so it can be placed). `NetworkScope.inDimension` is the single definition. Machines take their country from the territory they stand in, so territory is the whole footprint.
2. **The dashboard shows one network.** The snapshot sent to an administrator contains only the countries, territory and machines of the dimension the Country Admin block stands in. Requests that name another dimension's region, machine or country are refused on the server (`borderlink.dash.err.other_dimension`); nothing is created across dimensions.
3. **Independent copies instead of re-keyed data.** Everything is already keyed by country id (passports, policies, agreements, administrators, the ledger). So "the same France in two dimensions" is two countries with two ids: adding a preset again in another dimension makes `borderlink:france_the_nether`. Names and codes only have to be unique among countries that share a dimension. No stored key changes.
4. **Passports follow a per-server switch, default off.** Off: a checkpoint refuses a passport issued by a country that has no territory in its dimension (`DenialReason.OTHER_NETWORK`); the kiosk's eligibility preview applies the same rule for the destination's network. On: such passports are accepted like any foreign passport. The switch is stored in the world data (`passports_across_dimensions`) and changed from the dashboard by operators only, with an audit entry.

## Migration
None is needed. Existing ids, passports and territory are untouched, and each existing country simply belongs to the dimensions its territory is in. A legacy country with territory in several dimensions stays one shared country across them until its zones are removed from all but one; nothing is reassigned automatically. A save from before the switch existed loads with it off.

## Rejected alternatives
- *Key `Definitions` by (dimension, id)*: touches about 130 call sites and the save format for the same observable result.
- *Filter only the dashboard UI*: the issue asks for server-side isolation.
- *A per-country passport setting*: owner chose one per-server operator switch.

## Known limits
- A country (or a freshly added copy) that has no territory yet is visible in every dimension until it is placed.
- Other places that list countries (BMS terminal overview, `ImmApi`, `PassengerApi` lists, console settings, command suggestions, automatic checkpoint generation) are not yet scoped to a dimension.
- With the switch on, two countries with the same display name in different dimensions (the copies) are distinguishable only by id.
- The dashboard's dimension button has only the current dimension to offer, so it is inert; walking to another dimension's Country Admin block is how you switch.
