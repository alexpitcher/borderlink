# ADR 0015: Ticket-based travel, what MTR gives us and what is ours

**Status:** proposed (first slice merged with this ADR) · **Source of the request:** project owner, issue #176. Pinned versions audited: MTR 4.0.5 (Forge 1.20.1) and JCM 2.3.0.

## What MTR 4.0.5 already does (read from the jar, `javap`)
- **Fares are a scoreboard, not a ticket.** `org.mtr.mod.data.TicketSystem` is a class of static methods. A player's money is the scoreboard objective `mtr_balance`; entering a gate stores the entry station's three zone numbers in `mtr_entry_zone_1..3`; leaving reads them back, charges a fare (`BASE_FARE = 2`, `ZONE_FARE = 1`, from the zones) and clears them. A gate used out of sequence is fined (`EVASION_FINE = 500`; the exact branches are in `onEnter` / `onExit`, read from bytecode, not run). There is **no ticket object, no origin or destination station, nothing to validate a journey against**: only "has paid in, now settling out".
- **Public hooks.** `TicketSystem.passThrough(world, pos, player, isEntrance, isExit, sounds..., failSound, callback)` is the whole gate decision and is what `BlockTicketBarrier` (on collision) and `BlockTicketProcessor` (on use) call; `getBalance` and `addBalance` are public static. `passThrough` is **asynchronous**: it asks MTR's core for `nearby_stations` at the gate's position (`NearbyAreasRequest`) and finishes in a callback. `PacketOpenTicketMachineScreen` / `PacketAddBalance` are only a balance top-up (emeralds for credit); the ticket machine sells no journeys.
- **Players only.** Every entry point takes a `PlayerEntity`, so a simulated passenger cannot use it as it stands.
- **JCM changes it from underneath.** `com.lx862.jcm.mixin.TicketSystemMixin` injects into `TicketSystem.onExit` and `incrementPlayerScore` (the Fare Saver discount). Anything that *wraps* `passThrough` keeps working with JCM; anything that replaces it would break Fare Saver.
- **BorderLink already wraps it.** `compat/mtr/british/MtrFares` calls `passThrough` for the British gates and opens MTR's ticket machine screen; it is the only class that touches `TicketSystem`.

## Decision
1. **Do not fork MTR's fare engine and do not extend it.** It has no concept of a destination and cannot be given one without replacing `passThrough`. Unconfigured networks keep exactly today's behaviour (balance walk-through).
2. **Tickets are BorderLink's own server-side records**, in `core/ticket` (pure Java, no game types, so players and simulated passengers share the rules): `Ticket` (holder, network, origin and destination station id, fare, validity, state `ISSUED -> IN_PROGRESS -> COMPLETED`, or `EXPIRED` / `VOID`), `TicketBook` (issue, enter, exit, staff release, expiry, journey log) and `JourneyEvent` (every attempt, accepted or not). The first slice, with tests, is merged with this ADR.
3. **Rules the book enforces:** entry only at the ticket's origin, exit only at its destination after an entry; a rejected attempt leaves the ticket untouched (a wrong turn does not burn it) and is logged as rejected, never as travel; only the holder on the right network may use it; every attempt carries an id so a replay after a lost packet or restart returns the first answer and consumes or charges nothing twice; staff can void a stuck ticket (the exception path); unused tickets lapse, one already in progress does not. **Ticket validation is not immigration clearance:** the book never writes a border event or a stamp.
4. **Reuse, as the issue asks:** payment comes from MTR's balance (`getBalance` / `addBalance`: "stored balance may fund a purchase but is not itself a ticket"); station identity at a gate comes from the same `NearbyAreasRequest` MTR uses; the physical gates are MTR's barriers and BorderLink's existing gate equipment, with national variants; a price can be taken from MTR's zone numbers on `Station` until a different rule is decided.
5. **What is genuinely missing and ours:** the ticket record and its persistence, a purchase screen for origin and destination (MTR's machine screen only tops up), gate validation against a ticket instead of the balance, the booth/console journey view, and a stable passenger API for PassengerLink (#89).

## Slices (each its own PR)
1. This ADR and `core/ticket` with its tests (done here).
2. Persistence: a `tickets` store in the BorderLink world data (schema bump, no destructive migration) and a server tick that expires unused tickets.
3. Purchase: a ticket machine screen (origin, destination, price from MTR zones, paid from MTR balance), issuing the record and a ticket item that only names the id.
4. Gates: entry and exit validate through `TicketBook`; retries use the attempt id; a staff-assisted release.
5. Booth/console: searchable journey history and recent validation events, scoped to the authorized country, network and dimension.
6. PassengerLink adapter (with #89): the same `TicketBook` calls with `Holder.simulated`.

## Rejected alternatives
- *Extend MTR's scoreboard to hold a destination:* the zones are the only state it keeps and `passThrough` decides everything in one static method; adding a destination means replacing it and losing JCM's Fare Saver mixin.
- *Make the ticket item the ticket:* an item's NBT is client-editable; the item only names the server record.
- *Let a failed attempt use the ticket up:* a wrong gate would punish the passenger for a layout mistake; the issue asks that failed attempts never masquerade as travel.
- *One shared rule for domestic and international travel:* this issue does not authorize passport checks on domestic travel; border clearance stays a separate, independent check.

## Known limits
- Fare maths beyond MTR's constants (return tickets, validity lengths, concessions) is a design decision still open; `TicketBook` takes the fare as an input.
- Station ids are MTR's `long` ids. A gate has to be tied to exactly one station; how a gate far from a platform names its station is slice 4's question.
- Nothing here has run in a game yet: slice 1 is rules and unit tests only.
