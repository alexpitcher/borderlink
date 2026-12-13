# Country-scoped permissions: audit of every way in

Rule: **a country administrator needs no operator rights, and can act only on a country they administer.** An operator (permission
level from `adminPermissionLevel`, default 2, or the single-player owner) acts everywhere. Authority is always decided on the server from
the live player ({@code Authorization.actor}); a client sends only an operation and identifiers.

## Entry points reviewed

| Way in | Check | Result |
|---|---|---|
| Dashboard requests (`RequestMessage` -> `DashboardSessions.handle`) | live session bound to the block and distance, rate limit, `actor.any()`, then `TerritoryService`: every edit checks `canAdminister(country)` per region; creating/removing countries, admins, presets are operator-only; gate setup needs the country the gate stands in | sound |
| Immigration requests (`ImmRequestMessage`) | session bound to the dashboard's block, `actor.any()`, `ImmigrationService` re-checks `canAdminister` per country (a country the actor cannot administer reads as absent) | sound |
| BMS requests (`BmsRequestMessage`) | session bound to the BMS block, `Scope` limits every list/profile/export to countries the actor administers; gate operations (`SetOps`, `Reset`, and the new facility versions) require the gate's authority country | sound |
| Map tiles (`TileRequestMessage`) | `actor.any()`, rate limited; geography only | sound (public geography) |
| Passenger booklet/kiosk (`PassRequestMessage`) | holder-bound by the server; no administrative power | sound |
| Builder item (`PrefabService`) | `actor.any()` and every footprint column inside a country the player administers (ground no country governs: operators only); spawn protection | added in #52 |
| Inspector item (`LaneInspector`) | same rule as the setup screen (`mayConfigureGate`) | added |
| Facility close / reopen / reset (BMS) | all-or-nothing: the actor must be allowed to operate every lane of the facility | added |
| Block interactions (flip a reader, setup hints, placer registration, kiosk hints) | **were** `hasPermissions(2)` / `isAdmin` (global only) | **fixed**: `Authorization.mayAdministerAt(player, level, pos)` |

## Findings

1. **Fixed - flipping a reader needed a hard-coded permission level 2** (ignoring the configured admin level, and excluding country
   administrators who may otherwise reconfigure that gate). It is now `mayAdministerAt`: operators anywhere, a country administrator only
   on their own country's ground, nobody else. Tested (`ScopeGameTests`).
2. **Fixed - a country administrator who placed a reader or kiosk got none of the setup hints or the automatic side-panel sealing**, because those
   were operator-only. They now apply wherever the placer may administer.
3. **Fixed - facility-wide closures did not notify** the people who subscribed to closure messages (single-gate closures did). They do now.
4. **Decision for the maintainers, not changed:** a country administrator may set a gate on their own soil to be *run by a foreign
   authority* (`authority` in `configureGate`). That puts the gate, its policy and its records into the foreign country's BMS without that
   country agreeing. It is the existing mechanism for juxtaposed controls, so it is left alone; if consent should be required it is
   one extra check in `TerritoryService.configureGate`.
5. **Out of scope of this mod:** breaking, placing or griefing equipment in survival is governed by the server's land-claim or spawn
   protection, as for any block. BorderLink does not add its own claim system; the builder honours `Level.mayInteract`.

## Network messages

Every client-to-server message is handled on the server thread, resolves the sender from the connection (never from the payload),
and refuses silently or with a message when the sender holds no live session or no role. `BuilderRequestMessage` only changes the item
the sender holds. `NetworkRegistrationTest` pins the message set and protocol version.

## Not tested

No real multi-player session was run: the rules are tested as unit tests and as GameTests with mock players that have real connections
objects but no client.
