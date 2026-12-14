# ADR 0013 — Staffed passport control booths with immigration officers (issue #61)

**Status:** accepted · **Builds on:** ADR 0008 (equipment), ADR 0009 (documents), ADR 0010 (ownership), ADR 0011 (facilities), ADR 0012 (builder)

## Problem
An e-gate reads a passport automatically. Some checkpoints should instead be *staffed*: a person at a booth receives the passport,
looks at it, stamps it, hands it back and lets the passenger through. The risk is building a second immigration engine (a decorative
NPC that "approves" things, a trade GUI, a parallel crossing log). The booth must be the same checkpoint with a human face.

## Decision

### 1. A staffed lane **is** a chamber-reader lane
A staffed booth is an ordinary chamber-layout lane (ADR 0012: entry door, chamber, exit door, reader at the exit line) plus a
**booth desk** block in the lane's side wall one cell *behind the reader along the direction of travel*. The reader's controller
already owns everything a crossing needs, so nothing is duplicated:

| Concern | Owner (unchanged) |
|---|---|
| Passport validity, visa/entry policy, authorisations | `PolicyEngine` through the controller's `DecisionProvider` (READER, then CHAMBER stage) |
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
tap ──► HANDOVER ──► INSPECT ──► decision ──► STAMP ──► RETURN ──► release
        (passenger→officer)  (GateMachine PROCESSING)   (release hold)    exit opens / entry opens
```
`GateTimings.processingTicks` = HANDOVER + INSPECT. The CHAMBER-stage decision is made at the end of PROCESSING exactly as for an
e-gate. A new `GateTimings.releaseDelayTicks` (default 0, so every existing lane is unchanged) keeps the lane in PROCESSING for
STAMP + RETURN *after* the decision, so the officer finishes stamping and returns the passport before the barrier lifts or the
passenger is sent back. **The approval is revalidated at the actual release**: if the passport is revoked or the policy changes while the officer is stamping and returning it, the lane
refuses it (the exit never opens, the refusal is recorded once, the officer shows it); a refusal already reached is never upgraded. Disconnect, death, leaving the chamber, emergency, closure and restart are handled by the machine's existing
paths during the hold (nothing is stamped on the ledger; the officer snaps back to idle).

A refusal at the READER stage (no passport in hand, expired, wrong lane) is immediate, as at an e-gate; the officer plays a short
hand-over, a REFUSED stamp and the return, and the entry reopens straight away.

### 5. Staffing and unavailability
The desk block entity spawns the officer when placed, re-links it by UUID on load, discards duplicates, teleports a displaced officer
back to the post and respawns a missing one after a short grace. While the officer is absent or dead the controller puts the lane
out of service with the dedicated status `borderlink.status.unstaffed` using the existing `setOutOfService` semantics (doors shut when
empty, entry opens if anyone is inside, any transaction ends as a fault). The officer is invulnerable except to `/kill` and the void,
so absence means an operator removed it, the desk was broken, or the chunk is not loaded.

### 6. Interaction
Right-click the officer or the desk while holding your passport. The reader itself refuses taps on a staffed lane with a hint to see
the officer. Everything else (`NOT_IN_CHAMBER`, `BUSY`, one occupant at a time) is the existing chamber-scan behaviour, so two
players can never share an inspection.

### 7. Booth geometry: a dedicated booth, not a lane with a wall
`CheckpointPlan` gains a **staffed** flag (standard, chamber-layout lanes only). The booth is its own designed structure, built from
dedicated blocks, the way an airport immigration booth reads:

```
 k=-2   [back wall][back wall][back wall][back wall][back wall]   walls: 2 high, solid below (booth_wall), glazed above (booth_wall_glass)
 k=-1   [end wall ][  free   ][  free   ][ OFFICER ][end wall ]   the post is behind the desk; the cubicle runs the whole counter
 k= 0   [ post    ][ COUNTER ][ COUNTER ][  DESK   ][ READER  ]   a glazed counter, three sections, a passport slot at each
 k=+1   [  entry door  ][      chamber (depth >= 3)      ][ exit ]   queue posts and belts along both sides, a stop line on the approach
 a=       depth-3      depth-2    depth-1     depth     depth+1
 canopy over all fifteen cells, in the cell above the walls (booth_canopy)
```
Every cubicle panel is flush against the cell edge that faces the officer, so the cubicle is a clean one-block room and the walls read
as thin panels. The passport crosses the counter through a slot in the desk's glass screen. The prefab places the desk, which spawns the
officer; walls and canopy are optional scenery that is skipped, never forced, when a cell is already built. A desk placed by hand beside
a reader works without them.

## Consequences
* One decision engine, one ledger, one barrier implementation.
* `GateMachine` gains one optional timing and a transient post-decision hold; the fuzzed safety invariants are extended to cover it.
* Staffed booths require the chamber layout; a desk beside a legacy-layout reader reports a lane problem instead of guessing.

## Not done here (honest scope)
* Accessible/family lanes with several simultaneous passengers: not invented; a staffed lane serves one passenger at a time like every
  lane. Accessible (wide) staffed lanes are a follow-up.
* Officer speech/voice lines, multiple officer skins/uniforms per country, and a country-specific stamp design on the proxy.
* The passenger's own held item is still drawn in their hand during the animation (the proxy is additional, as with the e-gate scan
  pad). Hiding it would require a client-side held-item override.
