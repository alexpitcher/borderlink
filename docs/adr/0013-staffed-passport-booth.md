# ADR 0013 — Staffed passport control booths with immigration officers (issue #61)

**Status:** accepted · **Builds on:** ADR 0008 (equipment), ADR 0009 (documents), ADR 0010 (ownership), ADR 0011 (facilities), ADR 0012 (builder)

## Problem
An e-gate reads a passport automatically. Some checkpoints should instead be *staffed*: a person at a booth receives the passport,
looks at it, stamps it, hands it back and lets the passenger through. The risk is building a second immigration engine (a decorative
NPC that "approves" things, a trade GUI, a parallel crossing log). The booth must be the same checkpoint with a human face.

## Decision

### 1. A staffed lane **is** an entry-reader lane
A staffed booth is an ordinary entry-layout lane (ADR 0012: reader beside the entry door, entry door, chamber, exit door) plus a
**booth desk** block in the booth's front row, in the cell next to the reader on the side *away from the lane*, facing the approach.
The passenger walks up to the front of the booth and stands at the desk; the lane runs beside the booth. The reader's controller
already owns everything a crossing needs, so nothing is duplicated:

| Concern | Owner (unchanged) |
|---|---|
| Passport validity, visa/entry policy, authorisations | `PolicyEngine` through the controller's `DecisionProvider` (READER stage when the officer is asked, again when the officer is done, then CHAMBER stage in the lane) |
| One transaction per lane, bound passenger + passport, timeouts, disconnect/death, restart recovery, emergency, fail-open | `GateMachine` |
| Barrier (the exit door line) and its safety rules | `GateMachine` door targets, `BlockGateDoor` |
| Direction, lane mode (all / nationals / foreigners), territory authority, facility and lane number | equipment registry, `GateSetting`, `FacilityAssigner` |
| Crossing and refusal records, exactly once per transaction | `BorderRecorder`, `Effect.RecordCrossing` (idempotent by `txId`) |

A staffed lane therefore inherits lane eligibility configuration: staffing never bypasses policy, and an administrator sets a staffed
lane to nationals-only, foreigners-only or everyone with the same dashboard controls as an e-gate.

### 2. The officer is a dedicated entity, not a vanilla villager
`ImmigrationOfficer` (extends `Mob`) is *villager-derived* in appearance (villager proportions, nose, brow) with its own model,
skin and arms that can move. It is **pinned**, **invulnerable**, has no AI, no trades, no inventory and no vanilla GUI. The booth desk
block entity owns the link (officer UUID, post position) and is the only authority on whether the booth is staffed.

Rejected alternatives:

* *Native villager + job-site POI.* Assignment is probabilistic and re-evaluated by the brain (unemployment, profession reset, schedule
  walking, bed/meeting-point goals), the trade GUI is the villager's default interaction, and its animation is limited to a head shake
  and crossed arms. "Stays at the assigned station" cannot be guaranteed and a passport hand-over cannot be animated.
* *Armor stand / display-only proxy.* Cannot be "absent", cannot die or unload, so there is no honest staffing state. The issue
  explicitly rejects a decorative NPC.
* *A new GUI or trade screen.* Rejected by the issue and unnecessary: the existing `ScanResult`/`Effect` messages already tell the
  passenger the outcome.

### 3. The passport never leaves the player
The authoritative item stays in the passenger's inventory for the whole inspection. The server pins the passport **id** when the tap is
accepted (the existing `ScanRequest`/`GateMachine` transaction), and the animation is a *visual proxy* sent to clients: a cosmetic copy
of the passport's look (no id, no holder data) that travels passenger → counter → officer, is inspected, stamped and returned. There is
nothing to lose, duplicate or desynchronise if the officer dies, the chunk unloads or the server restarts. Consequently "exactly-once
stamp accounting" is the ledger's exactly-once crossing/refusal event; the officer's stamp is the visible form of the decision.

### 4. Timeline (all server ticks, configurable)
```
tap ──► HANDOVER ──► INSPECT ──► STAMP ──► RETURN ──► the entry door opens ──► short chamber check ──► exit opens
        └──────── GateTimings.preAdmitTicks, both doors shut ────────┘
```
The passenger stands at the desk and presents the passport. The READER-stage decision is made at once, as at an e-gate. If it is
approved, the machine stays in `ADMITTING` with **both doors shut** for `GateTimings.preAdmitTicks` (default 0, so every existing lane
is unchanged; a staffed lane sets it to HANDOVER + INSPECT + STAMP + RETURN). The officer shows exactly that sequence. When it is over
the **approval is looked at once more** (it may have lapsed while the passport was being stamped): if it no longer holds, the entry
stays shut, the refusal is recorded once and the officer shows his displeasure; otherwise the entry opens and the lane carries on as
any entry-scan lane: the passenger steps to the side and through the gate, the chamber runs a short last check (the CHAMBER-stage
decision, 1 s) and the exit opens. Disconnect, death, an emergency, a closure and a restart are handled by the machine's existing
paths during the inspection (nothing is stamped on the ledger; nobody is inside, so no door moves; the officer snaps back to idle).

A refusal at the READER stage (no passport in hand, expired, wrong lane) is immediate, as at an e-gate; the officer plays a short
hand-over, a REFUSED stamp and the return, and the doors never move.

`GateTimings.releaseDelayTicks` (a chamber-scan lane that waits after deciding, revalidating before it acts) remains a general,
tested capability of the machine but no booth uses it.

### 5. Staffing and unavailability
The desk block entity spawns the officer when placed, re-links it by UUID on load, discards duplicates, teleports a displaced officer
back to the post and respawns a missing one after a short grace. While the officer is absent or dead the controller puts the lane
out of service with the dedicated status `borderlink.status.unstaffed` using the existing `setOutOfService` semantics (doors shut when
empty, entry opens if anyone is inside, any transaction ends as a fault). The officer is invulnerable except to `/kill` and the void,
so absence means an operator removed it, the desk was broken, or the chunk is not loaded.

**Booths from the first layout (PR #72).** That prefab put the desk one cell behind a chamber-layout reader. Such a lane is detected
(a desk directly behind a chamber-scan reader) and stays out of service as unstaffed, with a "rebuild this booth" hint, until it is
rebuilt; it never falls back to an automated e-gate, and neither the reader nor the officer takes a passport. A chamber lane with no
desk behind its reader is unaffected.

**Walking away.** If the passenger, still online, steps more than 4 blocks from the desk while the officer deals with them, the attempt
ends at once as interrupted (`walked_away`); no door has moved, so the lane simply rests again.

### 6. Interaction
Right-click the officer or the desk while holding your passport. The reader itself refuses taps on a staffed lane with a hint to see
the officer. Everything else (`BUSY`, one transaction at a time) is the existing entry-scan behaviour, so two players can never share
an inspection; the next in the queue waits behind the stop line.

### 7. Booth geometry: a dedicated booth, not a lane with a wall
`CheckpointPlan` gains a **staffed** flag (standard lanes only; asking for it makes the layout entry-scan and the chamber at least two
cells long). The booth is its own designed structure, built from dedicated blocks, the way an airport immigration booth reads: a
free-standing, enclosed cabin whose front faces the passengers who walk up to it, with the gate beside it.

```
 travel ──►   (a)    -2      -1       0        1        2        3
 k=+2 (outer)       [line]   .      [e-gate wall: entry, mid ... exit]   the integrated e-gate's own side wall
 k=+1 (lane)        [line] [arrow]  [ENTRY ][chamber][chamber][ EXIT ]   the gate opens beside the booth; sign band and roof run over it
 k= 0               [line]   .      [READER]|  wall  |  wall  |__wall__|  the reader is the booth's corner counter section
 k=-1               [line] [stand]  [ DESK ][OFFICER][  free ][__wall__]  the passenger stands at a=-1 facing the desk's handover tray
 k=-2               [line]   .      [COUNTER][ free ][  free ][__wall__]
 k=-3               [line]   .      [COUNTER][ free ][  free ][__wall__]
 k=-4                               |  wall  |  wall  |  wall  |          far wall on its inner edge
```
Three layers, in the integrated e-gate's material language (graphite plinth with the cyan status line, brushed steel, slim dark
aluminium, near-clear glass): a solid lower wall (`booth_wall`), framed frosted glazing (`booth_wall_glass`, two cells) and, across the
front, the counter's framed screens up to a slim sign band (`booth_fascia`) that continues over the gate. A flat roof (`booth_canopy`)
with recessed, lit downlights covers the cabin and the gate's first cells. Intermediate mullions are 1.2 px; the pieces on the cabin's
corners carry a 2.5 px corner column (`post_lo`/`post_hi` on the wall piece). Lit parts (status lines, lamps, the handover tray's rim,
downlights) are drawn at full brightness through Forge's per-face light override, for the dark and for shader packs.

The sign band is a live sign, not a texture: its left-most block draws the lane label (an administrator's lane number), "Passport
control" in the governing country's languages, and the lane's public state (the overhead signs' pictogram tile, never colour alone)
over the gate cell itself. It is the same kind of sign as the overhead lane display, not a parallel one: it links to its lane with the same `OverheadLink` rule (the one lane directly below one of its cells, read from the approach), carries the same synchronised data (`OverheadState`, `OverheadInfo`, the governing `Look`) and draws through the same `SignFace` (pictograms, panel colours, lane tile, category line, typeface); only its layout is its own. It replaces the overhead lane display for a staffed lane. The passenger's way is painted on the floor: a
waiting line across booth and gate, a box at the desk, an arrow into the gate.

The handover point is the desk: a framed opening low in its glass, a recessed tray with a lit rim under it and a lit "passport here"
pictogram on the tray's front; right-clicking the desk (or the officer) presents the passport. The counter's glass is solid to
players, so nobody climbs into the cabin. The officer's monitor stands to one side, so he faces the passenger across a clear counter.

The booth stands on the reader's side of the lane, so `mirror` puts it on the other side: a left booth and a right booth. Every wall
panel is flush against a cell edge on the cabin's outline. The prefab places the desk, which spawns the officer; the reader shows
itself as the corner counter section while a desk stands beside it (`staffed`, set by its controller). Walls, roof, sign band and floor
marks are optional scenery that is skipped, never forced, when a cell is already built. A desk placed by hand beside a reader (on the
side away from its doors) works without them.

## Consequences
* One decision engine, one ledger, one barrier implementation.
* `GateMachine` gains one optional timing (`preAdmitTicks`) and a transient verification step; the fuzzed safety invariants are extended to cover it.
* Staffed booths require the entry layout; a desk beside a chamber-layout reader reports a lane problem (unstaffed) instead of guessing.

## Not done here (honest scope)
* Accessible/family lanes with several simultaneous passengers: not invented; a staffed lane serves one passenger at a time like every
  lane. Accessible (wide) staffed lanes are a follow-up. One officer serving two gates (a double booth) would need two readers sharing
  a desk and is not built; two booths side by side, one with its gate on each side, are.
* Officer speech/voice lines, multiple officer skins/uniforms per country, and a country-specific stamp design on the proxy.
* The passenger's own held item is still drawn in their hand during the animation (the proxy is additional, as with the e-gate scan
  pad). Hiding it would require a client-side held-item override.
