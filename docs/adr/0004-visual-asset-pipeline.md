# ADR 0004 — Visual asset pipeline and animated gate leaves (issue #3)

Status: accepted for the prototype; owner review welcome.

## Decisions
1. **Blockbench `.bbmodel` files are the committed source of truth** (`assets-src/blockbench`), with the texture sheet embedded. A stdlib-only exporter (`scripts/export_assets.py`) cuts runtime block-model JSON and PNGs from them deterministically; CI verifies the committed runtime files equal the export (`--check`) instead of regenerating textures. Rejected: hand-written JSON (not editable in a modelling tool); generating at build time (hides what ships, needs Python in Gradle).
2. **One scene per product, several runtime models** (name patterns per output) so housings, leaves and indicator lenses are authored together but baked separately.
3. **Leaves are animated client-side** from the synchronised `phase` blockstate by a small block entity + renderer, not by per-tick block-state changes: smooth motion costs no network traffic, the server keeps the discrete authoritative states and collision, and a door that was unloaded or just joined snaps to its correct pose. Rejected: more blockstate phases (a handful of steps still looks discrete); entities (persistence/sync burden).
4. **Collision follows the visuals' end states**: closed = bar, open = two slim housings (12 px clear). Leaves fold *inside* the housings, so no animated geometry ever needs collision.
5. **Reader display is drawn by the existing block-entity renderer** onto modelled, tilted glass, with geometry shared through `ReaderGeometry` and a test tying it to the model. Text comes from concise `borderlink.display.*` strings per language; icons are a sprite sheet tinted per state; nothing is per-country.
6. Authoring from code (`scripts/author`) is kept as a documented bootstrap tool, not a CI step, so hand edits in Blockbench are never overwritten silently.

## Consequences / limitations
- Adjacent door cells show a 4 px pier; an accessible lane without piers needs a connected-housing variant (blockstate neighbour awareness) — deferred, tracked in the PR.
- Animation timing is client-side wall-clock-of-game-ticks; at very low TPS it follows game time, not real time.
- Translucent leaves are drawn through the block-entity renderer; shader packs / Embeddium-style renderers are untested.
- `.bbmodel` files have not been opened in the Blockbench application in this environment.
