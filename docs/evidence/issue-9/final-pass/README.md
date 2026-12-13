# Final design pass — evidence

Real client (`./gradlew runClient -Pequipment`, Xvfb + Mesa software GL, 1280×720, identical FOV/lighting/daytime), scripted by the dev-only `EquipmentShowcase`. `pair_*.jpg` = **before** (`e34366e`, top) over **after** (this pass, bottom), taken with the *same* scene script from the same camera positions. `after_*.jpg` = this pass only (no before counterpart).

Scene: roofed terminal, three lanes (wide / compact / premium), queue corridor, partition, floor decals, kiosk, flags. Eye height 1.62 blocks; approach shots at 3 / 6 / 10 blocks.

## Which images show real state-machine outcomes
| files | what | real or forced |
|---|---|---|
| `r1_idle_{3,6,10}m` | idle lane, sign "OPEN" | **real** controller state |
| `r2_closed_*`, `r3_open_again_*` | lane closed by an administrator, then reopened (BMS ledger `setOps`) | **real** |
| `r4_refused_no_passport_*` | a player **without a passport** taps the reader: the reader screen shows the *generic* "Access denied / Not cleared" (the private reason is only sent to the passenger); the lane returns to idle quickly so the sign is back at "OPEN" | **real** refusal (public status generic) |
| `n1_three_lanes_*`, `n2_*`, `n5_emergency_sign_close` | compact lane in **emergency** (a powered neighbour, as redstone does), wide and premium idle | **real** |
| `n3_kiosk_close`, `n4_reader_front_close` | kiosk (France look forced on the client display) and reader close-ups | kiosk look **forced** (presentation); reader real |
| `n6_FORCED_*`, `n7_FORCED_*` | fault and unlinked faces of the sign | **forced** client presentation (a technical fault cannot be produced from the showcase) |
| `n8_FORCED_multilang_luxembourg_{a,b,c}` | the sign cycling its configured languages every 3.5 s | **forced** look, real renderer |
| `e*` | station overview, gate, queue, partition, flags | static scene |

## Not shown / limits
- A real technical **fault** state was not captured; only the forced face above.
- The longest English word ("EMERGENCY") and French/German words are real renders; no custom 3-language lane with every state was captured (the unit test limits every public word to ≤10 characters).
- No audio and no second client/dedicated server in this environment (still unverified).
- Reference research was text-only (no image access); see `docs/design/checkpoint-reference-note.md`.
