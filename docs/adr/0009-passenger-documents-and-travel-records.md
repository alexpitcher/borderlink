# ADR 0009 — Passenger documents: booklet, self-service kiosk, travel records

**Status:** accepted · **Builds on** ADR 0007 (ledger), ADR 0008 (immigration, three clocks) · **Issue:** #8

## Decision
The passenger's own surface is **one server-side API** (`PassengerApi`) over the registries that already exist; the booklet
screen and the kiosk terminal are two views of it. There is **no second database**: the passport item carries only a reference
(the passport id) and cosmetic data. Everything shown or done is read or decided on the server at the moment of the request.

## Rules that hold for every request
1. **The viewer is the authenticated player.** No request names a holder. A passport id is a *reference*: it must exist and be the
   viewer's own. A copied, found, forged, deleted or malformed id all get the identical refusal, so nothing about other people is
   confirmed (`PassengerApiTest.aCopiedOrForeignPassportOpensNothing`, `anotherPlayersTravelRecordsAndReceiptsAreNeverReturned`).
2. **Kiosk requests re-derive live state every time** (`PassengerSessions`): player alive, same dimension, within reach, block still
   a kiosk, and the country the kiosk belongs to *now*. A territory change takes effect immediately; a request made against the
   old country is refused and the screen refreshed. Rate limited.
3. **The three clocks are never mixed** (ADR 0008): passport validity is in-game days; authorizations and ledger events are real
   UTC; an unknown time stays unknown (`-1`) and is shown as such.
4. **No new border events.** Stamps and receipts are views of existing ledger events (receipt keyed by the event id, so it cannot
   be duplicated). A stamp exists only for a *completed* entry or departure with a known direction: **no stamp for a refusal, an
   interruption or an inferred departure.** Personal statistics count completed records only; events with unknown direction are
   reported as "unclassified", not folded in.
5. **Durable before handed over.** An issued/renewed/replaced passport is flushed to disk before the item is given. A crash can
   leave a record without an item (recoverable with "replace lost") but never an item for a record that does not exist.

## Lifecycle (`PassportService`)
- **Apply:** reuses `CitizenshipService` (who may become a national). Eligible applications are processed at once; applying twice
  makes one passport.
- **Renew:** allowed inside `Documents.RENEWAL_WINDOW_DAYS` of expiry. The old record becomes `REPLACED` (successor linked), the
  new one is `ACTIVE`; authorizations and the whole history stay attached to the holder. A repeated or racing request finds the
  old passport already superseded and issues nothing.
- **Replace lost:** same atomic supersede with reason `lost`. The old booklet is cancelled for good even if found again.
- **Revocation** cannot be bypassed by any route (renew or replace of a revoked passport is refused).
- Expiry does not end citizenship; only the issuing authority's revocation does.

## Booklet (right-click the passport item)
Identity (skin portrait, issuer, nationality, number, issue/expiry, status), Visas (active/expired authorizations of the holder),
Travel (paged server-side, bounded; filter entries/departures; open a receipt), Statistics, Settings (reminders). The book model
is original (`passport.bbmodel`, one model for every country, tinted per item from cosmetic data); the emblem and lettering are
drawn at runtime from the country's `Look`. Text uses the player's language with English fallback (en/fr/de shipped; French and
German need native review). Long bilingual captions shrink to fit rather than overflow.

## Kiosk (right-click while holding nothing or a passport)
My passport (apply / renew / report lost, each behind an explicit confirm), Visas and ETAs, My authorizations, **Check a journey**
(eligibility preview + `LaneGuide`), Requirements for a destination. The preview explains what is missing and **never writes
anything**; it is guidance, not admission: the gate revalidates at the scan, and a lane that is closed or in maintenance is listed
as closed, never suggested.

## Reminders
Optional, per player, default on, privately delivered. Each (passport, stage) is claimed once ever, so relogging, restarts or the
hourly check never repeat it. Only the latest passport per nationality is considered.

## Not done in this change
- National ID card and temporary emergency travel document (both optional in the issue): not implemented.
- Printable/exportable receipts outside the game: only the in-game receipt exists.
- Journey history pairing and collectable crossing certificates (deferred refinements in the issue).

## Consequences
The kiosk and booklet add two messages (ids 8 and 9, channel protocol 7). The passport item is a reference only, so duplicating
it duplicates nothing: a copy opens nothing for anyone but the holder, and a holder who loses one replaces it at a kiosk.
