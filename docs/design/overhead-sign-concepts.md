# Overhead lane sign — design reset: three concepts (no production code yet)

**Status:** concept **A was selected by the owner and implemented** (see `docs/architecture/visual-runtime-contract.md`, "Overhead sign, concept A", and evidence `docs/evidence/issue-9/overhead-sign/`). The text below is the concept round kept for the record.

## Honest limits
- The ChatGPT Spaces linked in the review (art direction, spec, C13 signage, PIDS visual language) are **not accessible from this environment** (chatgpt.com is blocked). I used the concrete brief quoted in the review instead: modern European railway signage, restrained navy/white, purposeful pictograms, local-language-first bilingual hierarchy (two lines where they fit), French LCD #14263C/white/#7BCFFC, German #19334F/white/#B32632, British charcoal/amber, C13 navy #173A63 / off-white #F5F7FA. Gate semantics (green/amber/red) are kept for state only.
- The images are **flat mock-ups drawn with Pillow** (`scripts/concepts/overhead_concepts.py`; Barlow SemiBold, SIL OFL; pictograms are simple original geometry), **not in-game renders**. The approach images paste each face into the real 3 / 6 / 10 m screenshots at the current sign's actual on-screen box, so apparent size/distance is real, but there is no perspective, lighting or housing in them.
- MTR was inspected as model files only (see `checkpoint-reference-note.md`): flat 1.1–2 unit-deep panels, multi-block tiling, pole/rail mounting. No MTR images viewed, nothing copied.

## Shared grid (all concepts)
32 × 11.6 units (two blocks wide) as now; 36-unit-equivalent margins on a 1600×580 face (≈ 0.7 unit); one square state area (full height minus margins) + one label area; **no flags, stripes or dots**; language order = the lane's configured order (local first, English second), both lines **always shown** (no rotating word) — a single-language lane shows one larger line. Words are the existing public words (Open / In use / Closed / Emergency; fr: Ouverte / Occupée / Fermée / Urgence; de: Offen / Besetzt / Gesperrt / Notfall); long words no longer need scaling because primary and secondary sizes are fixed per sign. No lane number or eligibility is shown (neither exists as real data).

## Concepts
| | face | mount |
|---|---|---|
| **A — integrated lane indicator** | navy #173A63 panel; dedicated square state cell (green/amber/red) with bold pictogram (down arrow / person / cross / warning triangle); white primary line + pale-blue English line | two stainless rods (½ block drop) and a thin aluminium top rail; 2-unit-deep flush body |
| **B — restrained wayfinding lightbox** | off-white #F5F7FA backlit face, navy frame and type, round state disc, hairline divider | recessed ceiling pocket with chamfered 1.5-unit lightbox (reads as built into the architecture; needs a ceiling above) |
| **C — modular status panel** | charcoal modules: pictogram module + text module with state-coloured edge; white primary, amber secondary (British LED family) | continuous header beam across lanes with short pendants (needs a beam; best for a multi-lane hall) |

Evidence: `docs/evidence/issue-9/overhead-concepts/` — `faces_*` (FR/EN, DE/EN and EN-only, four states each), `approach_*` (3 / 6 / 10 m real-scene composites), `mounts_side_elevation.jpg`.

## Recommendation
**A.** It reads best at 10 m in the composites (the square state cell is the largest high-contrast element), fits the navy/white family, handles bilingual and monolingual lanes with the same grid, and its rod mount works in any hall without requiring a recess or beam. B is the most "architectural" but depends on a ceiling pocket and loses at distance (pale face, small disc); C is strongest as a multi-lane gantry and weakest as a standalone sign.

## Placement/validation still to do after a direction is chosen (from the earlier review)
Tight standard/compact lane spacing, all four orientations, an obstruction/adjacent-block case, documented placement constraints, and a "no wrong lane link" test; coordinate before changing lane-link rules. Fixing the broken decorative pixels/layering is moot if the decoration is removed (all three concepts drop it).
