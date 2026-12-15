# Passport-aware international railway ticketing: feasibility (#139)

Research only, as the issue asks. Nothing here is implemented and no mechanism is chosen; the decision is the owner's (see the end). Facts marked **[bytecode]** were read from the pinned MTR 4.0.5 jar with `javap` (`org.mtr.mod.data.TicketSystem`, `org.mtr.mod.block.BlockTicketBarrier`); none was exercised in the game.

## 1. What MTR's fare system actually is
- **There is no ticket item.** MTR 4 has no ticket/card item class; the player's money is a vanilla **scoreboard objective `mtr_balance`** and the entry state is three objectives `mtr_entry_zone_1..3` **[bytecode]**. The ticket machine only adds to the balance (`PacketAddBalance`, "Add $%s for %s emerald(s)" in the lang file).
- **Entrance/exit barriers** (`BlockTicketBarrier`, property `OPEN` = `CLOSED / PENDING / OPEN / OPEN_CONCESSIONARY`) call the static `TicketSystem.passThrough(...)` on entity collision. It asks the integration server for `nearby_stations`, then `onEnter` (stores the station's zones in the three scores; refuses with "insufficient balance") or `onExit` (compares with the stored zones, charges, clears) **[bytecode]**.
- Fare constants: `BASE_FARE = 2`, `ZONE_FARE = 1`, `EVASION_FINE = 500`. The fare is a function of the zones crossed; I did not trace the exact formula. "Concessionary" (free passage) is `player.isCreative()` **[bytecode]**.
- Consequences: a fare is **per player, per station zone, with no origin/destination and no purchase of a specific journey**. There is no "ticket for Aurelia to Borland" to attach eligibility to, and no purchase moment to refuse at.

## 2. What BorderLink already offers
- `PassengerApi.eligibility` / `PolicyEngine.preview` (kiosk action `k_eligibility`, #136): an informational "would my documents be accepted at this checkpoint for this destination" answer using the gate's own rules; `LaneGuide` names the lanes that would take the traveller. It reads state, writes nothing, and the real scan decides again.
- The gate, not the ticket barrier, is the authority: clearance is recorded in the ledger at the checkpoint. Revocation, expiry and policy changes take effect at the next scan.

## 3. Options
| # | Mechanism | Fits the issue's rules? | Cost / risk |
|---|---|---|---|
| A | **No coupling.** Ticketing stays 100% MTR; the traveller checks eligibility at a BorderLink kiosk (existing); the gate revalidates at the border. | Yes: "ticket eligibility is not immigration clearance", domestic fares untouched, identical behaviour without BorderLink, revocation between purchase and travel is handled because nothing is promised at purchase. | None new. Does not stop someone buying fare to a country they cannot enter (the same as today). |
| B | **Layout convention.** Place the fare barrier on the public side and the BorderLink lane between it and the platform (or the reverse for arrivals); document it in the builder guide. | Yes. | Documentation and, optionally, a prefab; no code. |
| C | **Advisory hint at the ticket machine / PIDS** ("international: check documents at BorderLink kiosk"). | Yes, if purely informational. | Needs a client-side hook into MTR screens or a BorderLink block next to the machine; a block is cheap, a screen hook is fragile. |
| D | **Hook `TicketSystem.passThrough`** (mixin) to keep a fare barrier closed unless the holder would clear the border. | **No.** It makes a ticket barrier a border decision, couples the core to MTR internals that change between versions (MTR's simulation core is binary-only, see ADR 0003), duplicates the gate's authority, and cannot be correct after a later revocation. | High; rejected. |
| E | **Read `mtr_balance` / entry zones** to price or log international journeys. | Not needed for any stated requirement. | Couples economy data to border data; not recommended. |

## 4. Answers to the issue's questions
- *Native MTR fare/ticket hooks:* only the static `passThrough` and scoreboard objectives exist; I found no event or hook API in the classes I read (`TicketSystem`, `BlockTicketBarrier`); I did not scan the whole jar. Anything beyond reading scores means a mixin (option D), which is not recommended.
- *Handle revocation between purchase and travel:* by design nothing is promised at purchase; the scan decides.
- *No fabricated stamps:* unaffected; the ledger records only gate events (#137).
- *Impact on native fares:* none under A/B/C.
- *Without BorderLink:* MTR behaves exactly as today; BorderLink's `compat/mtr` is unchanged (it reads MTR's network for the map).

## 5. Recommendation and the decision needed
Adopt **A + B** (already true, plus documenting the layout) and optionally **C** as a small informational block, and do not build D. Coordinate with #130 and #89 only if multi-operator tickets (#141) are pursued: that would be a different product (real ticket items and per-journey purchase), not a hook into MTR's balance system.

**Owner decision:** is "eligibility is checked at the border and at the kiosk, never at the fare barrier" acceptable, or do you want a ticket-side hint (C)? Until you answer, nothing is built.
