# Staffed passport control booths (issue #61)

A staffed booth is an airport-style immigration booth: a counter with a glazed screen, an enclosed officer's cubicle under a lit canopy,
and a villager-shaped **immigration officer** who takes your passport, reads it, stamps it, hands it back and lets you through. It is
the same checkpoint as an e-gate: the officer shows the decision, the lane makes it (ADR 0013).

## What a passenger does
1. Walk into the lane. The entrance closes behind you (one person at a time, as at a chamber-layout e-gate).
2. Hold your passport and **right-click the officer or the counter**.
3. Watch: you pass the passport through the slot, the officer takes it, reads it, **stamps** it (✔ approved or ✖ refused), and hands it
   back. Only then does the barrier lift, or the entrance reopen and send you back.

The real passport never leaves your inventory. What the officer handles is a cosmetic copy of its cover, flag and country name: no id,
serial or holder is sent to anyone, and nothing can be lost or duplicated if the officer is killed, the chunk unloads or the server
restarts. The stamp you see is the visible form of the decision; the permanent record is the crossing event the lane writes exactly once
when you are seen beyond the barrier (or the refusal event, once).

## What the lane decides
Everything is the e-gate's: passport validity, immigration policy, visas and authorisations, territory authority, facility and lane
number, lane mode (all / nationals / foreigners, set in the dashboard like any gate). A staffed booth never bypasses policy.
A refusal at the document check (no passport in hand, wrong lane, expired) is immediate: the officer shows a quick stamp and hands the
passport back. A refusal at the destination check (for example revoked while you are at the desk) is stamped ✖ after the inspection. An approval is checked again at the moment the barrier would lift: if your
passport is revoked (or the policy changes) while the officer is stamping and handing it back, the barrier stays shut, you are sent back
and the officer shows his displeasure.

## Building one
**One click:** the Checkpoint Builder has a *Staffed booth* button (standard lane, chamber layout; the chamber becomes at least three
blocks long, as long as the counter). The prefab places the doors, the reader and the overhead sign as usual, and in addition:

* a **three-section glazed counter** along the chamber: the **booth desk** (monitor, stamp pad, stamp) in the cell one behind the reader,
  facing the chamber, and two **booth counter** sections beside it, so the counter reads as one long screen with a passport slot at each
  position;
* the officer's **cubicle**: a back wall and an end wall at each end, two blocks high (solid below, glazed above), along the whole counter;
* the **canopy** over counter, reader and cubicle;
* **queue posts and belts** along the lane instead of the glass side panels an e-gate has, and a **stop line** painted on the approach;
* the **officer**, who arrives a couple of seconds after the desk.

**By hand:** place a chamber-layout reader as usual, then put a *Booth Desk* in the cell directly behind it (against the direction of
travel). Placed beside a reader it turns to face the chamber by itself. The cell behind the desk, away from the chamber, is the officer's
post and must be free and floored; the counter sections and the cubicle blocks (*Booth Counter*, *Booth Wall*, *Booth Window Wall*,
*Booth Canopy*) are optional scenery.

Breaking the desk removes the officer and returns the lane to an ordinary e-gate. Nothing about the lane is stored in the desk: the
reader looks for it every tick.

## Staffing and unavailability
The desk keeps one officer at its post: a missing officer is replaced after about two seconds, a duplicate is removed, a displaced
officer is put back. The officer is invulnerable (creative-mode players, `/kill` and the void can still remove it). While the officer is
absent, or the desk does not face the lane's chamber, the booth is **out of service** with the status *"Booth unstaffed"*: doors shut
when empty, the entrance opens if someone is inside, and an inspection in progress ends as a fault (recorded as `unstaffed`). It
reopens by itself when an officer is back.

## Configuration (`serverconfig/borderlink-server.toml`, `[booth]`, server ticks)
| Key | Default | Meaning |
|---|---|---|
| `handover_ticks` | 14 | passport passed across the counter |
| `inspection_ticks` | 60 | **inspection duration**: the officer reads the document before deciding |
| `stamp_ticks` | 10 | stamping the verdict |
| `give_back_ticks` | 14 | handing the passport back before the barrier lifts |

A whole inspection lasts the sum (about 5 s by default). The lane's own gate timings (`[gate]`) still apply to doors and walking.

## Permissions
Placing the prefab needs the same authority as any builder lane (an operator or an administrator of the country whose ground it is). The
desk and cubicle blocks are ordinary blocks anyone may place by hand; they gain nothing without a reader whose lane they serve, and the
lane's configuration stays with the country administrators.

## Limitations (honest scope)
* One passenger at a time per booth, like every lane. Accessible (wide) and entry-layout lanes cannot be staffed; family or group
  inspection is not invented.
* The passenger's own hand still shows the passport during the animation (the officer's copy is additional), as with the e-gate scan pad.
* No officer speech, country-specific uniforms or stamp designs yet.
* A restart during an inspection interrupts it (recorded as an interruption); the passenger walks back out and starts again.
* Shaders: validated with and without a shader pack only where stated in the PR; see the PR for the real-client evidence and what a
  human still has to check.
