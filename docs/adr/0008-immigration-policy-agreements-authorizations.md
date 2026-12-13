# ADR 0008 — Immigration policy, agreements, visas and travel authorizations

**Status:** accepted · **Builds on** ADR 0005 (territory), ADR 0007 (ledger, BMS) · **Issue:** #7 · **Interfaces for:** #8 (passport booklet), #9 (equipment)

## Decision
Every country has an **immigration policy** (who it admits, on what terms), countries can sign **agreements** that widen what
they admit, and a country can issue **travel authorizations** (visas, ETAs, residence permits) that the gate checks. All of it is
decided by one pure evaluator on the server; screens only show and edit what the server holds. Nothing here is real law:
presets are neutral templates and "union", "visa", "ETA" are configuration, not hard-coded institutions (an EU-like union is a
country *group* in a policy, never a country).

## Three clocks (never mixed)
| What | Unit | Why |
|---|---|---|
| Passport validity (`PassportRecord.expiresAtTick`) | game ticks (24 000 per day) | unchanged since phase 1; a passport ages with the world |
| Authorization validity, agreements, restrictions, permitted stays | **real UTC epoch milliseconds** | an administrator's "valid for 30 days" must not depend on how long the server has been asleep or how fast the world's clock runs |
| Ledger events | real UTC epoch milliseconds (`-1` = unknown for legacy rows) | ADR 0007 |

Historical dates are never reinterpreted: a legacy event stays "no recorded time", a ledger event keeps the time it had.

## The policy
`ImmigrationPolicy` = preset label, flags (`documentRequired`, `ownNationalsAdmitted`, `minValidityDays`, `residentsExempt`),
named **groups** (priority-ordered sets of countries), **rows** (one per country or group → a `Rule`), a **fallback** rule, how each
authorization kind is **offered**, and the **citizenship** rules the kiosk applies. A `Rule` is an `Access` (`FREE_MOVEMENT`,
`VISA_FREE`, `ETA_REQUIRED`, `VISA_REQUIRED`, `PROHIBITED`) plus a permitted stay and transit hours.

Presets (starting values only): **Open Borders**, **Passport Control** (the default for a new country), **Regional Union**,
**Controlled Immigration**. A country that has never saved a policy runs the policy its legacy entry rules translate to
(`fromLegacy`, revision 0) so nothing changes for existing worlds; creating a country needs no advanced configuration.

Groups are **per country**: a country says only whom *it* admits. The same nationality may sit in two of a country's groups; the
**first group in the list wins** and the resolver reports the overridden group so the editor can explain it (deterministic and
visible, never silently order-dependent).

### Precedence (`AccessResolver`, one place)
1. own national → admitted (if the policy admits its own nationals)
2. an active individual **restriction** by this country → refused
3. **residence permit** of this country (if residents are exempt) → admitted
4. the policy rule: explicit **country row > first group row > fallback**
5. **agreement provisions** between the countries (more favourable wins) — but an *explicit country row* saying `PROHIBITED` is
   never overridden by an agreement (a country can always say no to one named country)
6. enforce the resulting access: free/visa-free admit; ETA/visa require a matching usable authorization (or a transit allowance);
   prohibited refuses

Every admission records a machine **basis** (`own_national`, `resident`, `visa_free:group:union`,
`authorization:eta:country:…`, `…:agreement:<id>@<rev>`, `open_borders`, `exit`) and the policy **revision** of the authority that
decided, on the ledger event. The BMS shows both in words.

**Open Borders** means `documentRequired = false`: a traveller with no document is admitted *anonymously* — the ledger records
the event (basis `open_borders`) but there is no passport and no `CrossingRecord`. A valid document is only logged.

## Agreements
An agreement has parties, provisions (`FREE_MOVEMENT`, `VISA_FREE`, `ETA_REQUIRED`, `TRANSIT`, `RECOGNISE_PERMITS`; each directional
granter → beneficiary, or generated reciprocally), effective-from / expiry, and a lifecycle `PROPOSED → ACTIVE → EXPIRED |
CANCELLED` (also `DECLINED`, `WITHDRAWN`). Rules:
- **Every party must accept, through its own country's authorized administrator.** The proposer accepts only for the country it
  administers; **no administrator can grant rights on behalf of another country**. Operators may act for a party but each
  acceptance is an explicit, audited action *per country*.
- Amendment needs all parties (old ∪ new); the old terms apply meanwhile. A party may **leave** unilaterally and immediately (a
  bilateral agreement is then cancelled, a multilateral one continues without it).
- Expiry and effective dates are checked against real UTC at evaluation time; nothing is deleted, so history stays auditable.
- All actions are audit-logged; deleting a country cascades (its policy, agreements, authorizations, restrictions are removed).

## Authorizations: visas, ETAs, residence
`Authorization` = kind (`TOURIST_VISA`, `WORK_VISA`, `TRANSIT_VISA`, `ETA`, `RESIDENCE`), issuing country, **holder UUID + the
nationality it was issued for** (so replacing a passport does not lose it, and another player's passport can never use it),
validity window, permitted stay per entry, entries (1 = single, n, 0 = unlimited), `used`, revocation. Status:
`ACTIVE / NOT_YET_VALID / EXPIRED / EXHAUSTED / REVOKED`.

Issuance is automatic through the **kiosk "embassy model"**: a kiosk issues authorizations only for its **own** country (the
country its territory/binding says), after `applyCheck` (the policy offers that kind to this nationality, the access actually
accepts it — ETAs only where the rule is `ETA_REQUIRED`, visas where visas are accepted — the holder is not restricted, the
document is valid). **Residence permits are granted by an administrator, never applied for.** Holding any passport and
right-clicking opens the travel-authorization screen; an empty hand issues a first passport; sneaking with your own passport
replaces it. Whether a kiosk may issue a passport to someone of another nationality / non-resident follows the country's
**citizenship rules** (`CitizenshipService`, the interface #8 will build the booklet/renewal UI on, without duplicating logic).

### Single-entry consumption — exactly once, no new crash window
- **Deciding never consumes.** A decision pins `(policy revision, basis, authorization id, stay-until)` at the `CHAMBER` approval.
- **Only a completed authorized entry consumes** (the passenger was observed on the far side; ADR 0007's CLEARED rule).
  Refusals, interruptions, abandoned admissions, resets, closures never consume.
- Consumption happens inside `BorderRecorder.commitCleared`, only when the ledger add was *fresh* and the event carries an
  authorization id **and an ENTRY clearance**, and is idempotent per transaction id (`consumedTx`, last 100). It is covered by the **same single
  `BorderLinkData.flush`** that persists the CLEARED event, so the event and the consumption are written together or not at all.
- There is **no reconciliation on load.** An earlier draft replayed every retained CLEARED event into its authorization on
  each load; that was wrong, because `consumedTx` keeps only the last 100 ids, so for an unlimited authorization with more
  entries than that in the ledger the evicted ids looked new and were counted again on every load (found in review). The ledger
  and the authorization registry are saved in one compound and consumed in one in-memory step, so they cannot disagree;
  `AuthorizationConsumptionTest` reloads a 140-entry unlimited authorization repeatedly and asserts `used` and the history never change.
- **Acceptance is bound to the reviewed terms.** The accept request carries `Terms.digest()` (SHA-256 of the content, same on
  client and server) of the proposal or amendment on screen; `AgreementRegistry.accept` refuses with `err.stale_terms` unless
  it equals the digest of what is pending now (a revised proposal or a replaced amendment changes it), and the server sends the
  fresh view back. A missing digest is refused too.
- A policy change, revocation or expiry **before processing** applies to the fresh `PROCESSING` decision (refusal; the passenger
  is released through the entry, never trapped). **After approval nothing is applied retroactively**: the passage completes and
  the real entry is counted.

## Gate enforcement
`PolicyEngine.evaluate(stage, presentation, Context(defs, passports, immigration, tick, nowMillis))` is the only evaluator.
- `READER` stage: valid document held by its holder fitting the lane; if the authority's policy does not require documents
  (Open Borders) a missing/unusable document yields an *anonymous* approval.
- `CHAMBER` stage, **departure clearance**: only the document (+ holder) is checked; the destination's rules are not applied and
  nothing is consumed — whether the traveller may *enter* is the destination authority's decision at its own entry checkpoint.
- `CHAMBER` stage, **entry clearance**: the resolver above, then `minValidityDays`.
- The gate adapter evaluates **every carried passport** (hand first) and presents the first one admitted, so multiple
  nationalities/documents work without a UI.

The **railway scenario** (origin exit check before boarding, destination entry check after alighting, reverse mirrored) is four
ordinary checkpoints and two policies — configuration only (`RailwayScenarioTest`). BorderLink never infers boarding from a
departure clearance; an entry check does not depend on an exit check having happened.

Governing authority, territory and arrival/departure clearance stay separate concepts exactly as in ADR 0005/0007; this ADR
changes none of that.

## Persistence
Schema 4 (`SCHEMA = 4`): adds `immigration` (policy versions — last 20 per country with who/when —, agreements, authorizations,
restrictions) and four optional fields on ledger events (`policy_revision`, `basis`, `authorization_id`, `stay_until`). Reads are
defensive per record (a damaged record is skipped and reported, never fatal); schema ≤ 3 saves load unchanged.

## Protocol
`BorderLinkNet` protocol **3**. `ImmRequestMessage(op, CompoundTag)` C→S and `ImmMessage(kind, CompoundTag)` S→C carry NBT bodies
built by `ImmApi`. `ImmSessions` derive the admin context from the live dashboard session (never from the client), re-authorise
every request, require distance/block existence for kiosks, rate limit (20/s) and flush after a successful mutation. Failures for
"does not exist" and "not yours" are indistinguishable.

## BMS integration
- Register detail shows **basis, policy revision, authorization id, stay-until** per event; CSV gains the same four columns.
- **Visas & stays** tab: authorizations issued by the viewer's countries (filter all / usable / not usable, status colours,
  uses, validity, revoker + reason) with **revoke** (reason required, audited, scoped to the issuer), and **possible overstays**.
- Profile shows the person's authorizations (issuer-scoped) and any possible overstay; Overview counts overstays.
- **Overstay is evidence-aware, never proof of location.** A *possible overstay* is a person whose latest CLEARED event is an entry
  whose stay-until has passed, with no CLEARED event since (by any authority). The screen says "no departure recorded… location
  unknown"; a person may have left by a route BorderLink cannot see, logged off, or never returned. Nothing is punished.
- Every list is a country-scoped page; another country's records are never named.

## Interfaces for later work
- **#8 (booklet/renewal UI):** `CitizenshipService.check/issue` are the single source of "may this person get/replace a passport
  from this country"; `Issued(result, eligibility)` carries the reason. The kiosk is the only caller today.
- **#9 (equipment):** `Decision`/`DecisionInfo` carry the details; an *anonymous* approval has no passport. Gate models,
  geometry and renderers are untouched.

## Known limitations
- Real-law presets are deliberately absent. fr/de strings are machine-assisted and need native review.
- Policy/agreement editing needs the dashboard session (an administrator in range of a dashboard block).
- Authorizations are bound to (player UUID, nationality). Moving an authorization to another player is not a feature.
- Overstay uses real UTC; a server clock jump changes it (the server's clock is trusted, ADR 0007).
- Two-client / dedicated-server behaviour of country-scoped access is covered by service-level tests, not a second client.
- Unmatched entry or missing departure is a *possible* overstay only. No automatic punishment exists by design.
