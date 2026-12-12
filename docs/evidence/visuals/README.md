# Visual evidence (issue #3) — real Minecraft client, 1280×720

Captured with `./gradlew runClient -Pscreenshots` (Forge 1.20.1-47.4.28, Mesa llvmpipe software GL under Xvfb; no GPU, no audio).
Frame timing under software rendering is coarse, so intermediate animation frames are approximate.

| File | Shows |
|---|---|
| `01_lane_overview_idle`, `02_lane_from_chamber_side`, `40_night_lane_overview` | whole lane, day and night (lit indicators and screen are fullbright) |
| `03_reader_front_idle`, `04_reader_closeup_angled`, `41_night_reader_closeup` | reader pedestal, display, scanner deck, camera, lamp |
| `05_gate_closed_front`, `06_gate_indicator_closeup` | closed gate: glass leaves with frosted band, housings, red-cross indicators |
| `08_gate_opening_early` → `09_gate_opening_mid` → `10_gate_opening_late` → `11_gate_open`, `12_gate_open_oblique` | leaf swing into the housings, driven by the real state machine (door slowed to 80 ticks for capture); green arrows when open |
| `13_player_scale_passenger_in_lane`, `14_player_scale_front` | player scale (a NoAI villager stands in the chamber between open doors) |
| `20`–`24_reader_state_*` | real states: ready, please-enter, denied (no passport), out of service |
| `50`–`55_display_*` | **forced client-side display states** (checking, approved, return, expired, wrong lane, emergency): rendering showcase only |
| `30_kiosk_front`, `31_kiosk_angled` | kiosk |

`21_reader_state_checking` shows *please enter* because "checking" only occurs with the passenger inside the chamber; use the `50` gallery frame for the checking layout.
