# ADR 0012 — Checkpoint builder prefabs (issue #10)

**Status:** proposed · **Builds on:** ADR 0010 (equipment ownership), ADR 0011 (facilities)

## Problem
A lane takes five kinds of block in the right places (two door lines, a reader at the right side of the right line, side
panels, an overhead indicator) and a wrong guess silently produces a lane that does not work. Building a terminal of twenty lanes
by hand is slow and the mistakes are invisible.

## Decision
1. **The prefab is only blocks.** `CheckpointPlan` (pure) lists the pieces of a lane in lane coordinates (along travel, across,
   height) for a `Spec` (standard or accessible, chamber or legacy layout, length 1..6, reader side). `CheckpointPrefab` turns it into
   blocks. The reader's controller derives the lane from the blocks exactly as for a hand-built one, so every
   component stays an individual block that can be broken, replaced or moved, and ownership (ADR 0010) and facilities (ADR 0011)
   apply unchanged.
2. **Survey, then place.** `survey` is read-only and is what the client previews (green: ready; red: in the way; grey: an optional
   panel or indicator that will be skipped). `place` runs the same survey with the player and writes only into cells it accepted.
   Door, reader and chamber cells must be free (air or a replaceable non-fluid block) with a solid floor; the chamber must be
   two blocks clear; no cell may belong to another lane; the player must be allowed to build there (spawn protection). Anything
   else refuses the whole build and writes nothing. Side panels and the indicator are skipped when a cell is taken (an existing wall is
   fine), never forced.
3. **Authority is checked per column.** Every column of the footprint must lie in a country the builder administers; ground no
   country governs needs an operator. A footprint across a border needs both countries' administrators (or an operator). This runs
   on the server from the live player (`PrefabService.authorize`, unit-tested without Minecraft); the client preview cannot grant it.
4. **Placement:** the cell you aim at is the entry line's door cell beside the reader; the lane runs the way you face and the reader
   stands on your right (or left, mirrored). The reader is settled immediately, so its identity, door ownership and automatic
   checkpoint/facility/number exist when the build ends.
5. **Item, not a block or a command.** `borderlink:checkpoint_builder` stores its `Spec` in NBT. Right-click a floor cell places;
   right-click in the air opens the E-Gate / Staffed Booth chooser; each button is a one-word server request (`BuilderRequestMessage`)
   that edits the held item. The server believes nothing else from the client.
6. **The desk is the staffed prefab's removal point.** A new builder desk saves a placement receipt (dimension, anchor, facing,
   depth, side, reader identity and occupied prefab cells). This is only for player teardown, never lane operation. Reconstructing
   ownership from nearby blocks alone would also claim hand-built cabins and matching panels the survey skipped. Removal intersects
   the original cells with the current plan and matching pieces, preserves neighbouring lanes and checks authority and protection
   before removing anything. A moved copy or a desk without a receipt cannot dismantle a lane. A decorative block replaced with
   an identical state in the same recorded cell is indistinguishable from the original.

## Not done here (honest scope)
- A lane's passenger **direction** (arrival or departure) is still chosen once in the dashboard; the prefab does not guess it.
  Inheriting it from a sibling lane in the same facility is the obvious next step but changes policy, so it needs a decision.
- Resizing an existing lane in place (the builder only creates); the reader's own width and side stay hand-editable.
- Large terminals (many lanes in one click) and booths/kiosks: a repeat count would be a small addition to `CheckpointPlan`.
- The preview, chooser screen and item icon are client code with no automated test; see the PR for what was exercised.
