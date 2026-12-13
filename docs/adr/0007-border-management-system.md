# ADR 0007 — Authoritative crossing events and the Border Management System (BMS)

**Status:** accepted · **Builds on** ADR 0005 (territory and jurisdiction) · **Issues:** #4 (country administration), #6 (border management)

## Decision
1. Every outcome of a gate transaction is written to a **border ledger** as an immutable `BorderEvent`. The ledger, not the
   older `CrossingLog`, is what the BMS reads. `CrossingLog` is still written (dual store) so nothing that reads it breaks;
   it can be removed in a later change.
2. A **Border Management** block (`borderlink:border_management`) opens a server-authoritative administration GUI. Every request
   is re-authorised from the live player on the server; the client never sends "who I am" and never receives data outside the
   viewer's scope.

## The event
`BorderEvent` carries: unique event id; transaction id (nullable); optional international journey id; clearance (`ENTRY` =
the destination country's control, `DEPARTURE` = the origin country's control); outcome (`CLEARED`, `REFUSED`, `INTERRUPTED`,
`ABANDONED`); reason key; player UUID and name snapshot; passport id/serial/issuing country (nullable when none was shown);
the **authority country** that ran the checkpoint; checkpoint id and name snapshot; equipment id; origin/destination country;
real **UTC epoch milliseconds**; and a `legacy` flag.

Rules the code enforces and the tests cover:
- **CLEARED is recorded only when the gate machine reports actual passage** (the passenger stood on the exit side for the
  dwell time), never at approval. Approval followed by walking back is not a crossing.
- Refusals (`ScanRefused`, `TransactionEnded(REFUSED)`), disconnects/faults/resets (`INTERRUPTED`) and unused admissions
  (`TIMED_OUT` → `ABANDONED`) are separate outcomes. A restart in the middle of a transaction is meant to record `INTERRUPTED` with reason
  `server_restart` (implemented in the reader adapter; **not covered by an automated test or runtime run yet**).
- **Idempotent** by event id and by transaction id; replaying a save or re-adding an event is a no-op.
- **No invented history.** Records migrated from the old log keep `legacy = true` and `UNKNOWN_TIME` (-1); they never match a
  date filter and are counted separately ("no recorded time"). Name and serial are filled from the passport if it still exists.
- **Authority attribution:** a record belongs to the country whose authority ran the checkpoint, not to the traveller's
  nationality. A gate with no checkpoint binding records nothing (it cannot be attributed).
- **Retention:** configurable count and age; the ledger prunes oldest first on add.
- Boarding and geographical crossings are **not inferred**. Departure clearance and arrival clearance are two checkpoints.
- Journey correlation is an **integration point** only: `JourneyCorrelator` (default returns none) is set through
  `BorderLinkServices.setJourneys`.

## Persistence (schema 3)
`DataNbt` schema 2 → 3 adds a `ledger` list and a `bms` compound (operating overrides and per-admin notification choices).
Loading a schema ≤ 2 save imports each old crossing as a legacy `CLEARED` event. A damaged event is skipped and reported, never
fatal. Reset requests are transient (not saved).

## Authorisation and scope
`Scope` is `global` or a set of country ids. Global server admins see everything; country administrators see only events whose
authority country they administer, passports their country issued, and gates their country governs. Revocation, closing,
reopening, maintenance and reset require administering the gate's/passport's country. A request for something outside the
scope gets the same answer as for something that does not exist, so foreign records are not confirmed.

## Protocol
Channel protocol version bumped to 2. `BmsRequest`/`BmsResponse` are bounded, validated codecs (`BmsCodec`): page size ≤ 50,
filter text ≤ 40 chars, enums validated, hostile input rejected. Pagination and filtering run **on the server**; the client
receives one page at a time. Sessions are per opened block: rate-limited (20/s), distance ≤ 24 blocks, block must still be a
BMS terminal, closed on disconnect. CSV export is paged (200 rows/page, max 5000 rows) and audited; the client writes the file
to `<game dir>/borderlink-exports/` from the pages it was authorised to receive.

## Operating overrides
`CLOSED` / `MAINTENANCE` / safe `reset`, per gate, stored in `BmsState`, enforced in the reader's tick through the same
out-of-service path as broken lane geometry: doors shut when empty, entry opens if someone is inside, the attempt is recorded as
`INTERRUPTED` (`closed_by_admin`, `maintenance`, `admin_reset`). Closing and reopening notify subscribed administrators.

## GUI
Overview (24 h / 7 d / 30 d cards, 14-day chart), entry, departure, refusal and interrupted registers, visitor register (**last
recorded status, not a live location**), travellers (skin portrait, documents, recent events), passports (validity,
revocation), checkpoint monitoring and control, audit log, and notification settings. Skins are resolved client-side by Minecraft's
own skin service (no BorderLink network call). All text is localised en/fr/de.

## Correctness rules added after independent review

- **Durable completion.** A completed crossing is committed to the ledger and the compatibility crossing log together
  (`BorderRecorder.commitCleared`, ledger first) and saved with one flush before any notification. From schema 3 the ledger
  is the single authority: on load the crossing log is reconciled *to* it (a log row whose transaction the ledger no longer
  holds is dropped), so retention eviction is never undone by a restart. Only schema < 3 saves import the old log into the
  ledger. The ledger is idempotent by transaction id, so recovery can never append INTERRUPTED for a transaction that cleared.
- **Context captured at acceptance.** Passport id, equipment id, checkpoint and authority are captured when a tap is accepted,
  persisted with the gate (`tx_meta`) and carried on `TransactionEnded`. Closure, reset or fault of an occupied lane, and
  recovery after a reload, write one terminal event from that context. A gate with a different equipment id (a copied block)
  or with no context writes nothing rather than attributing history to its current configuration.
- **Closure at request time.** Operating overrides are enforced inside `tap`, so a closure issued in the same tick refuses the tap.
- **Visitor register.** Status is the last *cleared* entry or departure per (authority, player); refusals and interruptions do not
  replace it. Date/name/search filters apply after the status is derived. It is not a live location and legacy/retention gaps
  can make history incomplete.
- **Unknown provenance.** The old crossing record has no authority or clearance, and today's checkpoint definition cannot
  establish them (the same journey can switch from departure to arrival control under one id). Every migrated legacy row
  therefore has an empty authority: visible to global administrators only, never counted as entry/departure, direction
  shown as "Unknown".
- **Revoke** returns the same failure for a nonexistent passport and one the actor may not administer.

## Known limitations / rejected alternatives
- Gates that the territory registry classifies as crossings appear in checkpoint monitoring, and so do readers hand-bound to a
  datapack checkpoint: the reader reports its binding every tick (`BmsState.handBound`, persisted), and a hand-bound checkpoint takes
  precedence over the territory classification (added with the immigration work, ADR 0008).
- CSV export reads one server-side snapshot per administrator (newest first, at most 5000 rows, scope-bound, dropped when the last
  page is sent, the session closes or the scope changes), so rows arriving while a download is under way never duplicate or skip a
  row; a request for a later page without a snapshot is refused as expired and the screen says so.
- Real two-player and dedicated-server behaviour was **not** exercised (see `docs/evidence/bms/README.md`). Country-scoped
  access is covered by service-level unit tests and the pure `Scope` tests, not by a second client.
- fr/de strings are machine-assisted and need a native-speaker review.
- The clock is the server's `System.currentTimeMillis()`; no NTP/trust claims are made. The client clock is never used.
- Advanced visas, treaties, customs, manifests and the personal passport booklet are later work; the event schema and
  `JourneyCorrelator` are the intended attachment points.
- Rejected: per-event network pushes (unbounded), client-side filtering of a full registry (leaks private data), storing events
  in per-player capability data (not queryable by administrators).
