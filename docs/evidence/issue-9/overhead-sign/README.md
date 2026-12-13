# Overhead sign (concept A) — real client evidence

Real client (`./gradlew runClient -Pequipment`, Xvfb + Mesa software GL, 1280×720 scaled to 960×540), scripted by the dev-only `EquipmentShowcase`. Names say what is **real** (controller state) and what is **FORCED** (presentation pushed onto the client display only; nothing server-side changes).

| files | what | real / forced |
|---|---|---|
| `o1_front_{3,6,10}m_real_available`, `o2_oblique_{3,6,10}m_real_available` | idle lane, front and oblique at 3 / 6 / 10 blocks, default French/English | **real** state, default languages |
| `o0_real_wait_front_3m` | a passenger is being processed: hourglass "Wait" | **real** |
| `o3_FORCED_{fr_en,de_en,en_only}_{3m,10m}*` | French-first, German-first and English-only lanes | state real, look **FORCED** |
| `o4_FORCED_3lang_{a,b,c}_3m` | three configured languages: the first stays, the others take turns on the second line | look **FORCED** |
| `o5_FORCED_{wait,closed,emergency,fault,unlinked,ambiguous}` | every public state; the technical fault and link problems cannot be produced from the showcase | **FORCED** |
| `o6_real_tight_lanes_*` | three real lanes at the tightest pitch (two columns): emergency, closed (BMS), idle; signs clear each other; one view from below | **real** states |
| `o7_facing_{north,south,east,west}_travel*` | all four facings (unlinked, geometry only) | **FORCED** (unlinked signs) |
| `o8_obstruction_wing*` | a solid block in the wing cell pokes into the panel (the documented bad placement) | geometry demo |
| `o9_close_front_1m`, `o9_night_*` | 1-block close-up; night/dim scenes (the sign is full-bright by design) | night: front 10 m and tight lanes real; `FORCED_fr_en` look on one |

## Not shown / limits
- A real technical fault, and real unlinked/ambiguous signs in the lane scene, were not captured (forced faces only).
- Selection/outline of the anchor part is covered by `EquipmentShapesTest`, not by a screenshot.
- Placement refusal is tested in `OverheadFaceTest` (pure rule); the in-world refusal itself was not exercised from a client.
- No audio, dedicated-server, two-client or MTR-coexistence run in this environment.
