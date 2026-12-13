# Copying, pasting and importing checkpoints (schematics)

## What the mod guarantees

A lane is derived from the blocks standing in the world (ADR 0010), so a pasted lane needs no special handling. What a **pasted block
entity** carries with it, and what the mod does with it:

| Carried by the copy | What happens on paste |
|---|---|
| The reader's equipment id | If another position already holds that id, the paste gets a **fresh identity** (the registry gives a duplicate a new id). The copy never inherits the original's crossing history, facility number, BMS closure/maintenance override or gate settings: those live in the world data under the id, not in the block. |
| Each door's owner id (ADR 0010) | The id points at the original reader, which cannot reach the pasted door, so the door is recognised as stale and taken over by the pasted reader. The original's doors are not touched. |
| The reader's remembered layout | Used only to break a tie; a rotated or mirrored paste is re-read from its geometry (reader `FACING`/`DOORS_LEFT` and wide-door halves are rotated and mirrored by their block methods). |
| A running transaction (`gate` snapshot, `tx_meta`) | The copy's transaction names the *original* identity, so the copy refuses to write an event for it (the existing "attempt belongs to another gate identity" guard) and its machine recovers to idle. A crossing is never recorded twice. |
| The checkpoint binding | A **generated** binding (`auto_bound`) is re-planned for the new identity from where the copy stands, so it takes the jurisdiction of the ground it was pasted on. A binding made **by hand** (`/borderlink bind`, datapack) is the operator's explicit choice and is kept as written: a hand-bound gate pasted into another country keeps its original checkpoint until an operator rebinds it. |
| The facility number | Not stored in the block; the pasted gate joins (or starts) a facility by where it stands and takes the next free number. |

A pasted lane that is incomplete (half pasted, a missing door line, a chunk not yet loaded) is reported by the lane's own diagnostics: the
Checkpoint Inspector names the missing part and what to place. It never works half-built and never operates another lane's doors.

## What is tested

`SchematicGameTests` builds a lane, copies it with Minecraft's `StructureTemplate` (block states and block-entity NBT, the same data a
schematic file holds) and pastes it unrotated, rotated 90 degrees, mirrored (an accessible pair) and rotated 180 + mirrored (the
original layout). In each case it checks: a fresh identity; both lanes valid; every door owned by its own reader; side walls closed; both
registered; the paste inherits none of the original's gate settings; the original is undamaged.

## What is not tested

- **WorldEdit and Create themselves were not run.** The pinned jars (WorldEdit 7.2.15, Create 6.0.8) are not part of the GameTest setup, so how
  they handle block-entity NBT on `//paste` or a schematicannon is not verified here. Only the vanilla mechanism they build on is.
- Interrupted pastes across chunk borders, and pasting into an unloaded chunk, are not exercised by an automated test.
- Save and reload of a pasted lane on a dedicated server was not run; the NBT round trip of owner and layout is covered by
  `OwnershipGameTests`.
