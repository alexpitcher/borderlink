# ADR 0008: Physical checkpoint equipment (issue #9)

Status: proposed with the PR for issue #9. Builds on ADR 0004 (asset pipeline) and the existing gate state machine.

## Decisions

1. **One controller, several door styles.** `GateStyle` (STANDARD, COMPACT, PREMIUM, WIDE) only changes models, housings and collision; every style is driven by the same `GateMachine` through `BlockEntityGateReader`. No equipment class per country or per style.
2. **The wide gate is a pair of half-blocks, not a wider model.** `gate_wide` has a `part` (LEFT/RIGHT) and is placed like a bed. Each half carries only its outer housing, so the two cells together leave one contiguous opening (no pier) while collision stays per-cell. The leaves are two-panel bi-fold panels animated client-side from the synced phase. `LaneAssembler.widePairProblem` takes a lane with a broken pair out of service. Rejected: a 2-wide multiblock entity (needs persistence of structure, breaks copy/paste), and a single 32 px model (cannot be one block).
3. **Closed collision is identical for every style** (2 px bar at the leaf line); open collision is the housings only. Visuals never extend collision beyond what is drawn.
4. **Overhead displays link by geometry and store nothing.** `OverheadLink` (pure) picks the one lane whose cells lie 2–8 blocks below the display and whose approach the screen faces; none → UNLINKED, several or wrong way round → AMBIGUOUS. It never binds to a neighbour. The display polls the reader every 5 ticks and syncs only a coarse public state (`OverheadState`): never a refusal reason, name or transaction. Status colours are fixed; national colour appears only as flag + thin edge.
5. **Scan-deck light and door accents are cosmetic, derived from synced state.** No new events, no persistence changes.
6. **Audio replaces note-block cues** with original synthesised sounds; the door motor sounds once per door movement edge (`BlockGateDoor.setTarget` now reports whether it started a movement). Config `audio.enabled`, `audio.volume`, `audio.welcome`.
7. **Arrival welcome is presentation after the durable commit.** `WelcomePolicy.shouldWelcome` requires ENTRY, CLEARED and a freshly committed ledger entry (the `BorderRecorder.commitCleared` return value, so replays/duplicates are silent). The server sends the player only the country's `Look`; the client renders the country's own languages first. It cannot affect recording.
8. **Decorative flags are not equipment.** `BlockEntityDecorFlag` asks the territory map which country the block stands in every 40 ticks and syncs that country's `Look`; nothing is registered or persisted. The cloth is rasterised from the existing `Flag` by the pure `FlagRaster` (all four patterns), so presets and custom countries share one path. Outside every country the cloth is neutral graphite.
9. **Floor markings, queue posts, partitions and the decorative reader are inert blocks**: no block entity, no equipment, no events.
10. **Icons** use CC0 pictograms committed unmodified under `assets-src/symbols/` (see the register).

## Consequences / known limits
- `.bbmodel` files were authored from code (`scripts/author/*.py`) and never opened in the Blockbench app.
- Languages without a bundled terminal file (e.g. `nl`, `ga`, `lb`) fall back to English text in welcomes/overhead words.
- The optional camera/UUID-verification housing was not built.
- Floor decals and several models are first-pass art; the maintainers expect to revisit them.
