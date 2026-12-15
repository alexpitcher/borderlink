# British fare line (#152): in-game evidence and recovery checklist

## Client run on Core, 15 Dec 2026
Forge 1.20.1-47.4.28 client (`runClient` gametest fixture), MTR 4.0.5, BorderLink at this branch. The fixture builds an MTR station
("Westbourne Road") through MTR's own `update_data` operation, so it is a real MTR station. Inside it, it builds an Underground-style
gate line and a National Rail concourse. Then it drives an adventure-mode player through the gates **with the real forward key** (the
server sees real movement) and logs MTR's balance after each step. Full log: `core-run-log.txt`.

| Step | Gate result | MTR balance |
|---|---|---|
| start | | 20 |
| Underground entry gate, walking in | opened in 0.4 s, closed behind | 20 (MTR charges nothing on entry) |
| Underground exit gate, walking out | opened, closed behind | 18 (base fare 2) |
| Bidirectional gate, in then out | opened both ways | 18, then 16 |
| Balance set to -5, entry gate | stayed shut; player held at the paddles (z 8.83) | -5 (no charge) |
| Topped up; Underground validator, touch in and touch out | | 25, then 23 |
| National Rail entry gate | opened, closed behind | 23 |
| Underground ticket machine | MTR's `TicketMachineScreen` opened, showing "Balance: $23" | |

One log line ("refused entry: gate opened after 63 ms") comes from the fixture's own flag, left over from the previous walk. The
player's final position (held at z 8.83, before the paddles) and the unchanged balance show the gate stayed shut.

Screenshots: `gates_01` the closed Underground line; `gates_02` a passenger through the open entry gate; `gates_03` a refused passenger
held at the paddles; `gates_04` National Rail entry open; `gates_05` the National Rail concourse; `gates_06` both concourses;
`gates_07` MTR's ticket machine screen. `design_preview.png` is the model preview, rendered with `scripts/preview` before the build.

## Recovery checklist (#152)
| Required asset | Item IDs | Source | Status |
|---|---|---|---|
| Underground-style entry, exit, bidirectional, wide-access gates | `borderlink:lu_gate_entry`, `lu_gate_exit`, `lu_gate_bidirectional`, `lu_gate_wide` | BorderLink, original art | Works with MTR fares (this run) |
| National Rail standard and wide-access gates | `borderlink:nr_gate_entry`, `nr_gate_exit`, `nr_gate_wide` | BorderLink | Works (entry tested in this run; exit and wide use the same code as the Underground ones) |
| Smartcard/contactless (Oyster-style) validators | `borderlink:lu_card_validator`, `nr_card_validator` | BorderLink | Works (touch in and out) |
| Underground and National Rail ticket machines | `borderlink:lu_ticket_machine`, `nr_ticket_machine` | BorderLink, MTR screen | Works |
| BTA British ticket barriers (entrance, exit, fence), EMR/Metrolink/Northern ticket machines | `jta:british_ticket_barrier_entrance`, `jta:british_ticket_barrier_exit`, `jta:british_ticket_barrier_fence`, `jta:*_ticket_machine` | British Transport Addon (MTR fare classes) | In the pack since #157; missing states repaired in #169 |
| BTA signs, wayfinding, platform furniture, shelters, bollards (about 1,380 blocks BTA no longer registers) | `jta:*` | British Transport Addon art, registered by BorderLink | #169 (0 broken states and items in a client audit) |
| Roundels, station clocks, Underground station identifiers | `londonunderground:*`, `jta:*roundel*` | London Underground Addon 2.2.4, BTA | Present in the pack (#157) |
| Catenary and trackside | | `borderlink-railway` pack | Coordinated with #85 |

Not restored, with reasons:
- **GBR, TfL or Oyster branding:** not drawn (trademarks), so the designs are generic British styles.
- **Two-block-wide wide-access gates:** a wide-access gate is one block, the same as the other gates. It has the wider glass paddles and the accessibility sign, and lets people through either way.

Not tested: a dedicated server with a client joining; concessionary passengers; the National Rail exit and wide gates individually
(they share their code with the tested Underground gates).
