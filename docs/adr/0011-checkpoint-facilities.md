# ADR 0011 — Checkpoint facilities and lane numbers (issue #10)

**Status:** proposed · **Builds on:** ADR 0005 (territory and jurisdiction), ADR 0010 (equipment ownership)

## Problem
Every gate generated its own checkpoint (`borderlink:gate/<id>`), so a terminal with forty lanes had forty unrelated
checkpoints, no way to name or operate them together, and lane numbers that were free text with a best-effort duplicate check
against *loaded* gates of the same (per-gate!) checkpoint, which could never match. A copied gate kept its label.

## Decision
1. **A facility is only a grouping.** `FacilityRegistry`: `Facility(id, name, country, dimension, auto)` and a membership
   `(equipment id → facility id, number)`. It has no area and no policy of its own: where a lane stands and who governs it stay in the
   territory map and the equipment registry (ADR 0005), so this is not a second territory system. `country` is the governing
   (authority) country, so a UK-run checkpoint on French soil is a UK facility.
2. **Membership is automatic.** When a territory-bound gate resolves to a crossing, `FacilityPlanner` looks at lanes of the same
   authority and dimension within 24 blocks horizontally / 12 vertically: none → a new facility "Checkpoint *n*"; exactly one →
   join; two or more → never guessed (left unassigned and reported; an administrator chooses). A gate that stops being a crossing
   leaves; one that changes authority moves. A gate bound by hand (`/borderlink bind`, datapack) is never grouped by the system.
3. **The lane number is part of the identity.** The lowest free number 1..999 in the facility. A copy has a fresh equipment
   identity (ADR 0005), so it gets its own number and never the original's membership. Removing a gate frees its number; an
   automatic facility with no lanes disappears, a renamed one stays until an administrator deletes it.
4. **The sign shows the number.** The overhead indicator shows the administrator's label if there is one, else the lane's number.
   A manual label is checked against the other lanes of its facility (labels *and* numbers), so a duplicate is withheld rather than
   shown twice. Numbers need no check: they are unique by construction.
5. **Persistence** is two optional lists in the territory section of the world data (schema 6). A world written by an earlier build
   loads with no facilities; a build that predates schema 6 refuses the newer data rather than dropping it.

## Rejected
- *Facility = region of territory*: it would make a second boundary system and force facilities onto country borders.
- *Number from a counter that never reuses*: stable but eventually unreadable on a three-character sign; reuse of the lowest free
  number is what real terminals do.
- *Nearest facility wins when two are in reach*: a wrong guess puts a lane in the wrong facility silently; refusing is visible.

## Not in this change
Naming, moving lanes between facilities and operating a facility as a whole belong to the builder inspector and BMS increment; this
change is the data model and the automatic parts.
