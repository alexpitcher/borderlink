# ADR 0005 — Territory, jurisdiction and equipment inheritance

**Status:** accepted · **Issue:** #4 (country administration and territory management)

## Problem
A checkpoint used to be a pair of countries ("from", "to") attached to a gate, which forced gates onto artificial boundary
lines and could not express two things real checkpoints do: an **arrival** gate and a **departure** gate standing wholly inside
one country, and a checkpoint **run by one country on another's land** (juxtaposed controls). It also made equipment config
a chore: every gate had to be told what it was.

## Decision: three separate questions, answered separately
For any piece of equipment the server works out, from where it stands and one small setting on the gate:

| Question | Answer comes from |
|---|---|
| **Where is it?** (physical location) | the zones the countries own: the country whose zone contains the equipment (for a gate: the gate block, else the entry end, else the exit end of its lane) |
| **Who governs it?** (authority) | the location by default; a gate can be set to be run by another country |
| **What is it for?** (clearance, origin, destination) | the gate's one setting: `ARRIVAL` (clearing travellers *into* the authority's country from a named origin) or `DEPARTURE` (clearing them *out of* it to a named destination) |

`core.territory.Assignment` is the result: `Crossing(location, authority, clearance, origin, destination, lane, basis)`, `Home(country)`
for equipment that is not a gate (kiosks), or `Unassigned(reason, location)` — outside every country, needs a direction,
invalid setting, unknown type — which fails **closed** and says why. `Checkpoint` carries `authorityCountryId` and
`clearance()`. `PolicyEngine` applies the destination country's entry policy to ENTRY clearances; DEPARTURE clearances check the
traveller's documents but do not apply any destination policy (that is the arrival country's business).

Passport **lane eligibility** is a third, independent setting (`ALL`, `NATIONALS` of the authority, `FOREIGNERS`), so one station
can have a nationals lane and a visitors lane. A lane whose two ends lie in different countries (the old boundary-straddling
layout) is still inferred (`Basis.STRADDLES_BOUNDARY`), so existing worlds keep working.

## Inheritance
The country's presentation (`core.model.Look`: name, code, colour, languages in order, flag) is copied onto equipment from the
**authority** country: gate reader displays use the country's languages (French first, English second for France; German first
for Germany; English for the UK), draw its flag and colour edge; kiosks draw the same and issue **their own country's** passports.
Equipment re-resolves when the world's `TerritoryState.stamp()` changes (zone edit, country edit, equipment added/removed), so
moving a boundary or editing a country updates existing equipment within a few ticks. A copied block (`/clone`, structure)
carries no identity: the registry keys equipment by block entity id, re-issues it on load when it collides, and the copy is
assigned from where it now stands. A binding that a hand set on the original (`/borderlink bind`, a kiosk's issuing country) is the
original's privilege: a copy keeps it only where it stands in the same country as the original (a second lane beside the first), and
otherwise comes up unbound and out of service (`EquipmentCopy`, `CopyGameTests`; also verified through WorldEdit 7.2.15's own `//copy` and `//paste`, `WorldEditCopyGameTests`). A generated (territory) binding is never copied; it is
derived again from the copy's own position.

## Administration and permissions
Server operators can do everything. A country may also have **administrators** (players, up to 32 per country, chosen from players
online): they can edit that country's territory, definition and the gates that stand in it, nothing else. Every request is checked
on the server per edit (an edit batch touching two countries needs authority over both); the client only hides buttons.
Creating or removing countries and picking presets is operators only. Custom countries get ids `borderlink_custom:<slug>` chosen by
the server; names and codes must be unique.

## Extension
Country presets (`data/<ns>/borderlink/presets/*.json`, plus `RegisterCountryPresetsEvent` for addons) and equipment types
(`RegisterEquipmentTypesEvent`: id, how to locate it, how to describe it) are open registries; the built-in gate and kiosk use the
same API as an addon would.

## Consequences
Gate setup is one decision (direction) instead of two countries and a checkpoint id; wrong setups produce a visible
"needs direction" instead of silently using a guess. The data schema stays at version 2 (the territory section's format changed
in place on an unreleased branch; there are no released worlds to migrate).

## Evidence
Real-client screenshots, commands and results (and the limitations): [docs/evidence/dashboard](../evidence/dashboard/README.md).
