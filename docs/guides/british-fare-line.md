# British fare line: Underground and National Rail gates, validators, ticket machines

BorderLink adds British ticket gates, smartcard validators and ticket machines (#152). They work through **MTR's own fare system**:
the same balance, zones, concessions and evasion fines as MTR's ticket barriers, and MTR's ticket machine screen. They need MTR
4.0.5 and appear only when MTR is installed, in the creative tab **British fare line (MTR fares)**.

| Block | What it does |
|---|---|
| Underground-style ticket gate (entry) / (exit) | Red paddle gate. Entry checks the passenger in (no charge); exit charges the fare. |
| Underground-style ticket gate (entry and exit) | Takes passengers either way; MTR decides whether it is an entry or an exit. |
| Underground-style wide-access gate | Wider glass paddles and the accessibility sign; either way. |
| National Rail-style ticket gate (entry) / (exit), wide-access gate | Dark cabinets with glass paddles; same behaviour. |
| Smartcard and contactless validator (Underground or National Rail style) | Use it to touch in or out without a gate (MTR's ticket processor). |
| Ticket machine (Underground or National Rail style) | Opens MTR's ticket machine: balance and top-ups for emeralds. |

## Building a gate line
1. Mark the station area with MTR's dashboard. Gates only open inside an MTR station.
2. Place each gate while **facing the way passengers will walk through it**: entry gates facing into the paid area, exit gates facing out.
   The cabinet goes on the left of the aisle. Bidirectional and wide gates work either way.
3. Fill the gaps between gates with any wall or fence: the gate block covers one aisle.

A passenger walks into the gate. If MTR accepts them, the paddles open, and they close behind the passenger or after two seconds.
If MTR refuses (balance below zero, for example), the paddles stay shut. MTR shows its own messages.

## Sources
Original art: `scripts/british_station/build.py` (`--check` to verify, `--preview` to render with `scripts/preview`). The look is the
generic British one: no operator logo, roundel, Oyster or GBR mark. Code: `compat/mtr/british/`. All MTR calls are in `MtrFares.java`.
Evidence: `docs/evidence/british-fare-line/`.
