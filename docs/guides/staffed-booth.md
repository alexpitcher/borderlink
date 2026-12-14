# Staffed passport control booths (issue #61)

A staffed booth is an airport-style immigration booth: a counter with a glazed screen, an enclosed officer's cubicle under a lit canopy,
and a villager-shaped **immigration officer** who takes your passport, reads it, stamps it, hands it back and lets you through. It is
the same checkpoint as an e-gate: the officer shows the decision, the lane makes it (ADR 0013).

## What a passenger does
1. Wait behind the painted line while someone else is being served, then walk up to the **front** of the booth and stand in the box at the desk.
2. Hold your passport and **right-click the officer or the counter**.
3. Watch: you pass the passport through the window, the officer takes it, reads it, **stamps** it (✔ approved or ✖ refused), and hands it
   back. Only then does the gate beside the booth open: step to the side and through, as at any e-gate (a refusal leaves it shut).

What you see while it happens: the officer turns to look at you as you walk up, and the tray's rim brightens. While he inspects, the sign
over the gate shows "processing" and the gate's lights pulse amber. When the stamp comes down they turn green (or red), and the tray's
rim does the same.

What you hear (original synthesised sounds, scaled by `audio.volume`, off with `audio.enabled = false`): the passport sliding across the
tray as it goes in and as it comes back, a short scanner chirp as the officer starts reading, and the stamp landing. Each has a subtitle.

The real passport never leaves your inventory. What the officer handles is a cosmetic copy of its cover, flag and country name: no id,
serial or holder is sent to anyone, and nothing can be lost or duplicated if the officer is killed, the chunk unloads or the server
restarts. The stamp you see is the visible form of the decision; the permanent record is the crossing event the lane writes exactly once
when you are seen beyond the exit (or the refusal event, once).

## What the lane decides
Everything is the e-gate's: passport validity, immigration policy, visas and authorisations, territory authority, facility and lane
number, lane mode (all / nationals / foreigners, set in the dashboard like any gate). A staffed booth never bypasses policy.
A refusal at the document check (no passport in hand, wrong lane, expired) is immediate: the officer shows a quick stamp and hands the
passport back. If you walk away from the counter (more than 4 blocks) while the officer has your passport, the attempt ends and the gate
stays shut. An approval is checked again when the officer is done: if your passport is revoked (or the policy changes) while the officer is
stamping and handing it back, the gate stays shut, the refusal is recorded and the officer shows his displeasure.

## Building one
**One click:** use the **Checkpoint Builder** from the creative inventory, not the individual Booth Desk block.

1. Right-click in the air and select **Staffed Booth** at the top. The builder sets a standard lane with an entry reader and at least two blocks between the doors.
2. Choose the booth side and length, then click **Done**.
3. Face the way passengers will walk. Aim at the floor where the gate entrance should go, check the outline and right-click to place everything.

To switch back, open the builder and select **E-Gate**. This keeps the side and length and starts with a standard lane with the reader at the exit.

The staffed prefab places the gate (the integrated e-gate's doors and side wall) and the reader, and in addition:

* a **four-section counter** across the front: the reader's own corner section, the **booth desk** next to it with the **handover
  point** (a framed opening in the glass, a recessed tray with a lit rim, a lit "passport here" pictogram) and two **booth counter**
  sections, each with an access panel and a framed screen;
* the **cabin**: a lane-side, back and far wall, **three blocks high** (a solid panel below, framed frosted glass above), with corner
  columns, a **roof** with recessed downlights over the cabin and the gate, and a slim **sign band** across the front and the gate;
* the **sign band** is live: the lane number (set it with the gate's lane label), "Passport control" in the country's languages, and
  the lane's open/closed state over the gate itself;
* floor marks: a **waiting line**, a **box** to stand in at the desk and an **arrow** into the gate;
* the **officer**, who arrives a couple of seconds after the desk.

**By hand:** place an entry-layout reader as usual, then put a *Booth Desk* in the cell next to it on the side away from the lane's
doors. Placed beside a reader it turns to face the approach by itself, and the reader takes the look of a counter section. The cell
behind the desk is the officer's post and must be free and floored; the counter sections and the cabin blocks (*Booth Counter*, *Booth
Wall*, *Booth Window Wall*, *Booth Canopy*, *Booth Header Sign*) are optional scenery. A row of *Booth Header Sign* blocks two above
the counter row is one sign, drawn from its left-most block.

## Removing a booth
**Left-click the Booth Desk once** (the counter section with the passport tray) to remove a new builder-placed booth, its officer,
gate and floor markings. You need permission across the whole build, and its chunks must be loaded. The builder leaves pre-existing
blocks, different replacement blocks and shared lane walls in place. Breaking a different part does not dismantle the booth.

Hand-built desks and booths placed before the builder started recording its pieces have no safe list of blocks to remove.
Breaking those desks removes the officer but leaves the lane and the cabin in place. The same applies if the original reader is gone.

## Staffing and unavailability
The desk keeps one officer at its post: a missing officer is replaced after about two seconds, a duplicate is removed, a displaced
officer is put back. The officer is invulnerable (creative-mode players, `/kill` and the void can still remove it). While the officer is
absent, or the desk does not face the approach, the booth is **out of service** with the status *"Booth unstaffed"*: doors shut
when empty, the entrance opens if someone is inside, and an inspection in progress ends as a fault (recorded as `unstaffed`). It
reopens by itself when an officer is back.

## Setting up a booth
An administrator of the country the booth stands in (or an operator) right-clicks the **desk** with an **empty hand**: the same gate setup
screen as any gate opens (direction, the other country, who runs it, which passports the lane takes), with a **Staffed booth** section:

| Setting | What it does |
|---|---|
| Booth number | 1 to 3 letters or digits, shown on the sign band (it is the gate's lane label; `/borderlink gate label` sets the same thing) |
| Sign title | replaces "Passport control" on the band, shown as written (up to 24 characters). Up to three wordings can be separated by `\|` (for example `Border Control \| Contrôle aux frontières`): the first is shown, the others take turns on the second row (together with the lane's category line, when it has one). Empty = the default in the country's languages |
| Booth open / closed | closed: the officer goes off duty and the lane is out of service ("Booth unstaffed"); open: an officer returns |
| Inspect | how long the officer reads a passport (2 to 20 s), or the server's default |
| Officer | one of five appearances (the same uniform) |

One **Apply** saves the gate's setup and the booth's settings together, or neither. The server checks every value and the player's
authority again; a passenger who right-clicks with a passport in hand presents it as before.

## Booths built before this layout
A booth built with the first staffed-booth layout (desk behind a chamber-layout reader) is closed as *"Booth unstaffed"* and tells
anyone who uses it to rebuild it: take it down and place it again with the Checkpoint Builder. It never turns into an automated gate.

## Server defaults (`serverconfig/borderlink-server.toml`, `[booth]`, server ticks)
| Key | Default | Meaning |
|---|---|---|
| `handover_ticks` | 14 | passport passed across the counter |
| `inspection_ticks` | 60 | **inspection duration**: the officer reads the document before deciding |
| `stamp_ticks` | 10 | stamping the verdict |
| `give_back_ticks` | 14 | handing the passport back before the gate opens |

A whole inspection lasts the sum (about 5 s by default) with both doors shut. The lane's own gate timings (`[gate]`) still apply to doors and
walking, and the chamber runs a one-second last check after the officer.

## Permissions
Placing the prefab needs the same authority as any builder lane (an operator or an administrator of the country whose ground it is). The
desk and cubicle blocks are ordinary blocks anyone may place by hand; they gain nothing without a reader whose lane they serve, and the
lane's configuration stays with the country administrators.

## Limitations (honest scope)
* One passenger at a time per booth, like every lane. Accessible (wide) and chamber-layout lanes cannot be staffed; family or group
  inspection is not invented. A double booth (one officer, two gates) is not built: put a left booth and a right booth side by side.
* The passenger's own hand still shows the passport during the animation (the officer's copy is additional), as with the e-gate scan pad.
* No officer speech, country-specific uniforms or stamp designs yet.
* A restart during an inspection interrupts it (recorded as an interruption); the passenger walks back out and starts again.
* Shaders: validated with and without a shader pack only where stated in the PR; see the PR for the real-client evidence and what a
  human still has to check.
