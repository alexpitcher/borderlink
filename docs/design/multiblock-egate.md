# Investigation: a complete e-gate as one placeable assembly

Request: one item that creates a ~3-block checkpoint (entry barrier, integrated side walls, scanner, exit barrier, indicators) with one
continuous, manufactured look; reuse the controller/validation/animations; standard + accessible; automatic orientation, collision,
placement validation, safe removal; keep the individual blocks for custom layouts.

## How MTR does large equipment (MTR 4.0.5 jar, `org.mtr.mod.block`, inspected with javap)
- **Platform screen doors / APG** (`BlockPSDAPGBase`, `BlockPSDAPGDoorBase`): `BlockDirectionalDoubleBlockBase` = a vertical pair of ordinary blocks
  with a HALF property. Extra state properties (`END`, `UNLOCKED`) choose model variants. `getStateForNeighborUpdate2` re-validates the pair,
  `onBreak2` removes the counterpart, a block entity sits on the bottom half and the animation is the entity renderer's.
- **Tall station name boards** (`BlockStationNameTallBase`): a column of blocks; `onPlaced2` extends it, `getBounds` derives the extents from
  properties, `onBreak2`/neighbour updates keep the column consistent.
- **Lifts** are not blocks: tracks are blocks, the cabin is an entity; **vehicles** are server-side simulated and drawn by renderers.
- Pattern: *no MTR equipment is one big block*. A multiblock is several normal blocks that carry the collision/state, one block entity as
  controller, and break/neighbour hooks that keep the set consistent. Big visuals come from a block entity renderer.

## BorderLink already follows that pattern
`LaneAssembler` is the validator (doors, reader, chamber), `BlockEntityGateReader` the controller, `RenderGateDoor` the animated renderer and
`LaneSides` the wall placer. What was missing is a single *placement* action and a *unified look*.

## Options
1. **Placer item (built in this PR).** One item places the existing blocks (doors, reader, side walls) as a validated, oriented set
   (`ItemEGateAssembly`); `/borderlink gate remove <reader>` removes the set. Reuses 100% of the controller, validation and animation; the lane
   it creates is byte-for-byte what a hand-built one is, so nothing about existing lanes changes. Standard = 1 cell, accessible = 2 (paired wide
   door). Footprint 4 long (two door lines + two chamber cells) x (width + 2) including the wall columns.
2. **True single-model multiblock (not built).** A controller block renders one big baked model (booth shell, base, walls, reader housing) with
   a block entity renderer; the other cells become invisible collision/proxy parts, and the existing door/reader blocks stay as the logic
   carriers with an `assembled` state that hides their own static model. Gives unconstrained modelling (the booth is one object, no seams at
   cell boundaries) but costs: render-bounds/culling and lighting work, resource-pack-style model baking for the animated leaves in the big
   model, proxy-part break/neighbour-update rules, save compatibility, and more BER load per lane. Worth a prototype once the visual
   design is chosen.
3. **Structure template / blueprint.** Rejected: not rotatable/validated like blocks, doesn't remove cleanly.

## Recommendation
Option 1 is built (one click, reuses everything, glass partitions stay the existing separate block). Option 2 (one unified model) is the way to get the
"one manufactured product" look; it should be prototyped next as a separate step: a controller block with a block entity renderer drawing a single
booth model, with the existing door/reader blocks kept as logic carriers. Single blocks remain available for custom layouts. The remove command only
removes doors, reader and the walls the lane owns, never what stands in the chamber.
