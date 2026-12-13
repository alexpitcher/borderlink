# ADR 0010 — Equipment ownership and lane relationships (issue #10)

**Status:** proposed with the ownership PR · **Builds on:** ADR 0005 (territory), ADR 0008 (equipment)

## Problem
A lane used to be *derived*: from its reader's position and blockstate the controller found "every door of the right facing in
the door columns" and treated them as its own. That is convenient for one gate and wrong in a terminal:

| Situation | What the old code did |
|---|---|
| Two lanes built in line, one-to-six cells apart | The first lane's **chamber-scan reader was read as an entry-scan reader** whose "chamber" is the gap and whose far door is the *next lane's entry door*. Reproduced by `OwnershipGameTests.tandemLanesEachKeepTheirOwnChamber` on `main`. |
| A reader removed, or a lane that broke | Fail-open and `onRemove` opened **every matching door within ±7 cells in the reader's columns**, including a neighbouring lane's. Reproduced by `removingAReaderNeverTouchesAnotherLanesDoors` on `main`. |
| Two readers on opposite sides of one door line | Both controllers drove the same doors every tick. |
| A pasted lane next to its original | No way to tell whose doors are whose. |

## Decision
1. **A door has at most one owner**: the equipment id (ADR 0005 registry identity) of the controller that claimed it, stored in the
   door's block entity (`BlockEntityGateDoor.owner`, persisted, never sent to clients). Nothing else is stored: the lane is still
   derived from the blocks, and ownership is only the record of *who derived it first*.
2. **Claiming is automatic.** When a controller resolves a complete lane it claims every door of it. Nothing to configure.
3. **First come, persistently.** A controller never takes a door another live controller owns. A later reader that wants the same
   door is refused with a message naming the owner's position (`LaneResolution.Owner.OTHER_LIVE`). Ownership is persisted, so the
   outcome is stable across restarts and does not depend on tick order after the first tick.
4. **Ownership survives faults, not removal.** An obstructed chamber or a broken lane does not release its doors (a neighbour must
   not inherit them while someone may be inside). Removing the reader opens the doors it owned and releases them. A reconfiguration
   (flipped side, moved door) releases the doors the lane no longer uses.
5. **A record that cannot be true is stale.** The recorded owner is accepted only if a loaded controller of that identity actually
   reaches the door, or its registered position makes that plausible and its chunk is not loaded (then the lane waits: *unknown*,
   not a failure). Anything else (owner gone, owner elsewhere, a pasted copy that still carries the original's id) is stale and the
   door is claimed afresh. This is what makes copy/paste, WorldEdit and Create schematics safe without hooking them.
6. **Fail-open only touches what is yours.** A controller that is broken or being removed opens the doors it owns, plus doors nobody
   else's geometry could be operating (so a lane that never ran still fails safe). It never opens a door owned by, or reachable
   from, another live controller.
7. **A reader that could serve two lanes does not guess.** A chamber-scan reader beside its exit door "sees" a lane ahead when
   another lane is built within six cells. The decision procedure is `core/gate/LaneResolution.chooseLayout`:
   a reading whose doors another lane owns is unavailable → if exactly one reading remains use it → else the layout this reader
   already served (persisted as `layout` in the reader) → else, for a reader written before layouts were remembered (loaded without
   the tag), the original entry-scan reading (an installed gate is never reinterpreted) → else **ambiguous**: admission is refused
   with a message that says how to resolve it. In practice a tandem terminal resolves itself as soon as the second lane's reader
   exists, because its doors then have an owner.
8. **Overhead indicators keep linking by geometry** (ADR 0008 §4): they already refuse to bind when more than one lane lies below
   them. They are indicators, not controllers, so they hold no authority over any door.

## What is deliberately not done
- No per-door GUI, no manual linking step, no new block. Ownership is derived and recorded, and a builder only ever sees it when
  something is wrong (inspector, a later increment).
- No hook into WorldEdit or Create. They place blocks and block entities; the registry (fresh ids for duplicates) and rule 5 handle
  what arrives. See `docs/guides/schematics.md` for what was and was not verified.
- Cameras do not exist in this mod (ADR 0008 "Consequences"), so there is nothing to own.

## Consequences
- Existing worlds: doors have no owner, readers have no `layout`. On the first tick after the upgrade every valid lane claims its
  doors and remembers its layout; nothing is migrated destructively and a downgrade simply ignores the extra tags.
- A lane in line with another and within six cells of it needs both readers (or a gap of more than six cells) before the *first*
  one resolves; until then it reports "could serve the lane ahead of it or the lane behind it".
- Controller identities and door owners are the only new persisted fields.
