# Inter-operator ticketing, reservations and revenue sharing: research & feasibility (#141)

**Status:** Research & design recommendation only — **no implementation, no commercial/fare policy committed.** Decisions remain with Alex (Section 6). Evidence tags: **[code]** = read in `alexpitcher/borderlink` (`origin/main`, including ADR 0015 / #193 / #194); **[bytecode]** = inspected from the pinned `MTR-forge-4.0.5+1.20.1.jar` and `JCM-forge-2.3.0+1.20.1.jar` via `javap`.

---

## 1. What MTR 4.0.5 and BorderLink (`#176`) actually provide

### 1.1 Native MTR 4.0.5 fare & riding model **[bytecode]**
- **Three station fare zones, no operator ID:** `org.mtr.core.generated.data.StationSchema` stores exactly three numeric fields — `protected long zone1`, `zone2`, `zone3` — plus `exits`. Stations have **no operator owner, fare table, or tariff class**.
- **Scoreboard balance & tap-in state:** `org.mtr.mod.data.TicketSystem` stores money in vanilla scoreboard objective `mtr_balance` and tap-in state in `mtr_entry_zone_1..3`. On exit, `onExit` computes the minimum zone delta across the three zone axes (`BASE_FARE = 2`, `ZONE_FARE = 1`, `EVASION_FINE = 500`), deducts from `mtr_balance` (with JCM's `TicketSystemMixin` applying Fare Saver discounts), and clears the entry scores. Creative-mode players (`isConcessionary`) open barriers with `OPEN_CONCESSIONARY` at zero charge.
- **Train riding & seats (`VehicleRidingEntity`):** `org.mtr.core.data.Vehicle.updateRidingEntities(ObjectArrayList<VehicleRidingEntity>)` tracks mounted players by relative `(x, y, z)` car offset and `ridingCar` index inside `VehicleExtraData`. MTR has **no numbered seat entities, coach classes, or boarding-door access hooks** — players board any open door and stand or sit freely inside the car bounding box.

### 1.2 BorderLink's `core/ticket` foundation (`#176`, ADR 0015) **[code]**
- `#193` and `#194` merged a pure, server-authoritative `Ticket` / `TicketBook` / `JourneyEvent` store persisted in world data, funded from `TicketSystem.getBalance` / `addBalance`, while leaving unconfigured MTR networks on native balance walk-through.
- Crucially, `Ticket` is already an explicit server record `(id, holder, network, originStationId, destinationStationId, fare, state)`, decoupled from MTR's single-hop zone scoreboard.

---

## 2. Feasibility by mechanic

| Mechanic | Reuse available | Feasibility on Forge 1.20.1 + MTR 4.0.5 | Recommendation |
|---|---|---|---|
| **Single-operator origin→destination ticket** | Covered by `#176` (`TicketBook` + MTR `zone1..3` pricing + `mtr_balance` payment) **[code]** | **High** (already in progress under `#176`) | Keep in `#176`; do not duplicate. |
| **Inter-operator through-ticketing** (one ticket covering Operator A → interchange → Operator B) | MTR `SimplifiedRoute` platform lists + `#130` RailwayLink operator registry | **High** if modelled as an ordered `List<Leg>` `(originStationId, destStationId, operatorId)` on `TicketBook`, with intermediate transfer gates allowing `IN_PROGRESS` continuation at the named interchange station | **Recommended Phase 1** *after* `#130` (operator registry) and `#176` (base gates) land. Never require two separate purchases for a connected journey unless an operator explicitly opts out. |
| **Coach / seat reservations** | `VehicleCar` index (`ridingCar`) + `(x, y, z)` offset exist in `VehicleRidingEntity` **[bytecode]**; no seat IDs or door-boarding locks exist | **Low for hard enforcement; Medium for advisory/cosmetic** (e.g. `Coach B · Seat 14A` printed on the ticket + optional PIDS coach-sector hint `A–F` matching `#85` sector markers) | **Do NOT enforce physical seat locking** (fighting MTR's binary `updateRidingEntities` packet stream causes rubber-banding and harms creative/social play). Offer **cosmetic/advisory coach + seat labels** only if desired. |
| **Inter-operator fare allocation (revenue sharing)** | `TicketSystem.addBalance` credits players only, not operators **[bytecode]**; `#130` owns operator entities | **Medium** as an append-only accounting ledger in `#130` (`OperatorLedger`: credits each leg's operator treasury on `COMPLETED` or pro-rata by route-km / zone-hops) | **Defer until `#130` & `#131` exist.** Do not invent taxation, dynamic yield pricing, or unapproved commercial treaties. If enabled later, default to simple **leg-proportional zone split** recorded in an operator ledger. |

---

## 3. Creative-mode & builder value

BorderLink servers mix **creative-mode builders/operators** with **survival/adventure passengers** (and simulated `#89` PassengerLink citizens):
1. **Creative players must never be soft-locked by balances:** Mirror MTR's `isConcessionary` precedent — in creative mode, ticket machines should issue a valid server `Ticket` for **0 emeralds / free concessionary issue** so builders and playtesters can test full purchase → entry gate → interchange → exit gate → booth journey logs without `scoreboard` setup.
2. **Unconfigured stations stay frictionless:** If neither station on a route opts into `#176` ticketed mode (or `#130` operator tariffs), native MTR barriers continue unmodified.
3. **Simulated passengers (`#89`):** Because `TicketBook` uses `Holder` rather than `ServerPlayer`, simulated commuters can book multi-leg through-tickets and generate realistic transfer/ridership statistics per operator without needing scoreboard entities.

---

## 4. Permission & authority boundaries

- **Railway Operator (`#130`):** May view ridership/revenue summaries for its own services and opt its services into through-ticketing or advisory coach numbering. Cannot read passport records or override another operator's tariff.
- **Station Authority (`#131`):** Controls which gates at its station enforce ticket validation vs open/balance mode, and grants staff-assisted gate release at its station.
- **Border Authority (`BorderLink`):** Sees journey validation logs in the Border Operations Console (`#78` / `#176`) strictly within its jurisdiction/dimension (`#147`). **A railway ticket or reservation never grants border entry, visa exemption, or a passport stamp.**

---

## 5. Recommended phased architecture (if approved)

1. **Let `#176` finish single-journey tickets** (`ISSUED -> IN_PROGRESS -> COMPLETED`) using MTR `zone1..3` fare calculation and `mtr_balance` payment (with free issue in Creative mode).
2. **Once `#130` defines `operatorId` per route**, extend `Ticket` optionally with `legs: List<TicketLeg>` so an interchange exit+re-entry at the transfer station advances `currentLeg` instead of consuming or rejecting the ticket.
3. **Keep reservations cosmetic/advisory** (printed `Coach` letter `A–F` aligned with `borderlink-railway` platform sector signs, zero physical seat ejection).
4. **Keep revenue sharing a read-only settlement counter** per `#130` operator (split by leg zone-count), with no player-to-operator currency sink until an economy model is explicitly requested.

---

## 6. Open decisions for Alex

1. **Through-ticketing default:** When `#130` multi-operator routes meet at an interchange, should through-tickets be **automatic across all operators by default** (European integrated tariff style) or require an explicit `#131` inter-operator agreement?
2. **Creative-mode issuance:** Confirm that creative-mode players receive real server-logged tickets at **zero balance cost** (preserving full gate + BOC log testing without emerald top-ups).
3. **Reservations:** Confirm **cosmetic/advisory coach + seat assignment only** (printed on ticket + sector hint, never ejecting players from MTR seats), or omit reservations entirely?
4. **Revenue allocation:** Omit operator treasuries for now (ridership counts only), or record a deterministic pro-rata fare split per `#130` operator?
