# Border Management System — administrator guide

## Getting a terminal
For a seated workstation with physical displays and the same gate operations, see [Border Operations Console](operations-console.md).

Get the **Border Management Terminal** from the creative tab or with `/give @s borderlink:border_management` (no crafting recipe exists yet).
Place it anywhere; right-click it to open the BMS. Only global server administrators and country administrators (named in the
territory dashboard) can use it; everyone else gets a short refusal.

## What you see
| Tab | Shows |
|---|---|
| Overview | 24 h / 7 d / 30 d attempts, outcomes, entries, departures, travellers; 14-day chart; checkpoints open/closed/maintenance; passports valid/not valid |
| Entries / Departures | Completed and refused clearances by clearance type, newest first; detail panel with skin portrait, authority, route, passport, event/transaction/equipment ids |
| Refusals / Interrupted | Refusals with reason; interrupted and abandoned attempts |
| Visitors | The **last recorded** status of each person (not a live location) |
| Travellers | Search people; documents, validity, recent events |
| Passports | Search; validity; **Revoke** (issuing country's administrators only) |
| Checkpoints | Live phase, 7-day activity; **Close / Maintenance / Reopen / Safe reset** |
| Audit log | Who changed what in your scope (including exports and closures) |
| Settings | Which events are sent to your chat (refusals, interruptions, abandonments, gate changes) |

Filters (traveller, passport, checkpoint, country, period) are applied by the server; only one page at a time is sent.
Times are UTC. Records imported from before the ledger existed show "Time not recorded" and are never invented.

## Scope
Global server administrators see everything. A country administrator sees records of checkpoints their country governs,
passports their country issued, and the gates it runs. Anything else behaves as if it does not exist.

## Closing a gate
Select a checkpoint, press **Close** (or **Maintenance**) and confirm. The gate refuses new scans, shuts its doors when empty
and lets anyone already inside out through the entry; the interrupted attempt is recorded with its reason. **Reopen** restores
service. **Safe reset** releases anyone inside and returns the gate to idle; the attempt is recorded as interrupted, never as
a crossing.

## Export
Press **Export CSV** on a register tab. The file is written on the machine running the client to
`<game directory>/borderlink-exports/bms-<register>-<UTC time>.csv` (UTF-8 with BOM, spreadsheet-formula-safe). Only rows you
may see are sent, from one stable snapshot (events arriving during the download never duplicate or skip a row); at most 5000 rows
(newest first) per export, and the screen says when the export was capped; the export is written to the audit log.
The CSV includes the policy revision, the basis of the decision, the authorization used and the stay-until time.

## Gates must be classified
The checkpoint list shows gates the territory dashboard classifies as crossings (place the gate inside a country, then set
*arrival from X* or *departure to X* in the dashboard). Records are only created for gates bound to a checkpoint.
