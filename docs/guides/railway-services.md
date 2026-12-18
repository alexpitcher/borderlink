# Railway Services (timetable administration)

Part of the Country Administration dashboard: **Railway services** (button in the dashboard's right column). It lists the scheduled services around the dashboard block, lets administrators cancel or reinstate the *passenger information* for one service, and shows the recent changes.

## What cancelling does, and does not do

Cancelling an entry changes what BorderLink-aware passenger information shows (Stage 3 wires the boards; Stage 2 is the server record and this screen). **It does not stop, hold, reroute or otherwise alter the MTR train.** The screen says so in its header. BorderLink has no function to cancel a physical MTR service and never claims to.

## The screen

- Columns: **scheduled** time (fixed), **expected** time (live, only when MTR has live data; amber when more than a minute late), route, destination, station, platform, status.
- Search (any text), and station / route / platform filters. Filters are applied on the server.
- Status: scheduled, awaiting live data, on time, delayed, early, at platform, cancelled.
- Cancel (with an optional reason, 80 characters) and Reinstate act on the selected row only. There is no bulk cancellation. Cancel first asks in a dialogue that repeats the service, the reason and that the MTR train is not stopped; Esc means Keep.
- On a narrow window the button is at the left of the dashboard's bottom bar; on a wide one it is in the right-hand column.
- Recent changes: the last 12 timetable entries of the audit log visible to you (country admins see their own countries; global admins see all).
- The list refreshes every 5 s and after any change.

## Permissions

A country administrator may cancel and reinstate services at platforms inside their territory; global administrators (operators) may manage all. A platform outside every country can only be managed by global administrators. Checks are server-side on every request, from the dashboard block the screen was opened from (same distance / dimension / block-presence / rate-limit discipline as the immigration screens).

## Why a cancellation cannot disappear by accident

The book of cancellations is server state, saved with the world (`service_cancellations`). A record is removed only by:

1. an administrator reinstating it;
2. its hold running out (`timetable.cancelled_hold_minutes`, default 15, after the scheduled time; MTR dropping the departed row does not shorten it);
3. being judged missing from MTR's timetable **and** that judgement surviving every guard below, then a further 10-minute grace in which a returning service revives it.

Guards before a record may even be considered missing: the answer must list another service of the same platform *and* route; the slot must be more than 2 minutes ahead; it must lie inside what the answer covers (a full 40-row page that ends earlier proves nothing); it must be missing in 3 separate answers at least 5 minutes apart. An empty answer, a timeout, an unloaded chunk or a regenerating depot therefore change nothing. Expiry uses MTR's own clock (offset learned from each answer) and does nothing until one answer has been seen after a restart.

## Service identity

A service is (platform, route, scheduled time = arrival - deviation). The scheduled time is not perfectly constant: replayed probes moved it by 3 ms, but a real client run moved a service by about 5 s when MTR switched it from schedule-only to live data. Identity therefore tolerates 20 s (`ServiceKey.TOLERANCE_MS`), the nearest row of the same route at the same platform wins, and while the service is listed its record follows it to the new time. A neighbouring service of the same route is never that close.

## Late answers and other dimensions

Every read of the timetable has its own token. An answer is used only while its token is the pending one: a read that returns after the timeout, after the screen was closed or after a newer request began is dropped and changes nothing. Before an answer may cancel or reinstate, the player's authorisation, dimension, distance and dashboard block are checked again. Cancelled entries that MTR no longer lists are shown, and can be reinstated, only for platforms the current read covers, so another dimension's cancellations never appear here.

## Technical notes

- Server-only MTR access: `compat/mtr/MtrTimetable` (read-only; `get_data` then `arrivals`, 40 per platform). Without MTR the screen opens with a note and cancellations are still listed/reinstated.
- Cancel and reinstate do a fresh read first; the client names a service only by platform / route / scheduled time and the server must find it in the fresh rows. A read MTR never answers is dropped after 5 s with "Nothing was changed".
- Network protocol 13 (messages 17/18).

## Verified / not verified

See the PR description for the run commands and results. Not verified by an automated test: the screen on a real client at all GUI scales, a dedicated server, several clients at once, and a world restart with live MTR; those are listed in the PR as manual checks.

## Depot regeneration (Stage 4)

BorderLink follows a regenerated MTR timetable automatically; nobody has to clear anything by hand.

- **Event.** MTR records when each depot last finished generating (`Depot.getLastGeneratedMillis`, only counted when the status is `SUCCESSFUL`). While at least one cancellation exists, the server asks MTR for that stamp every 5 s (`TimetableSource.fetchDepotGeneration`). A change is the "depot was regenerated" event: after a 10 s settling time the server reconciles at once.
- **Rule after such an event.** A cancellation whose service still exists (same platform and route, matched by the one-to-one nearest rule) is kept, and follows the service if its scheduled time moved. One whose service is missing from an answer that shows its route, and which is not about to depart, is removed outright (not greyed first).
- **Guards that always apply.** An empty or partial answer, another dimension's answer, a route that is not shown, and services about to depart prove nothing. Without a generation stamp (no MTR, or an unreadable response) only the older guarded reconciliation (three absences over five minutes, then a ten-minute grey period) applies.
- BorderLink never cancels a physical train and never changes MTR data; a regeneration is MTR's own operation.
