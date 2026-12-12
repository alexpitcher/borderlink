# ADR 0002 — Layered, server-authoritative architecture

**Status:** accepted (issues #1/#2)

## Layers
| Layer | Package | Rules |
|---|---|---|
| Domain core | `core.*` | Pure Java. Policy engine, passport registry, crossing log, lane geometry, gate state machine. No Minecraft/Forge imports (enforced by test). Time is server ticks. |
| Persistence | `persist` | NBT (de)serialisation with an explicit schema; atomic file writes with backup fallback; damaged records skipped and reported; a *newer* schema refuses to load. |
| World adapter | `block`, `item`, `command` | Observes the world, feeds the state machine once per tick, performs its effects. Never decides on its own. |
| Client | `client`, `render` | Display only. Never referenced from common code. |

## Server authority
- The passport **item holds only a registry id**. Holder, status and expiry come from the server registry, so edited NBT, copied items and stolen items gain nothing (`wrong_holder`, `document_replaced`, `document_revoked` are separate typed refusals).
- The reader is evaluated twice: at the pedestal (document and lane eligibility) and again in the chamber (entry policy) so revocation mid-transaction is honoured.
- A crossing is written only after the bound player is observed beyond the exit door, keyed by transaction id, so retries, rescans and restarts cannot duplicate it.

## Safety invariants (tested by fuzzing and GameTests)
1. A door only closes when its cell is observed clear.
2. Every abort or restart reopens the **entry** side; nobody is trapped.
3. The exit only opens after an approving decision.
4. A crossing is recorded at most once, and only after the exit.
5. An unexpected occupant while idle is released through the entry.
6. If the controller block is removed, both doors fail **open**.

## Lane geometry
Derived from placed blocks (`LaneAssembler`), never stored, so copies/schematics/breaks always re-validate. Reader `facing` = direction of travel; `doors_left` = side of the door line; `width` (1–3) is explicit because two adjacent standard lanes are indistinguishable from one wide lane otherwise (found by a GameTest).

## Rejected
- Rolling nonces to detect copied items: duplicates are indistinguishable by design; wrong-holder/replaced/unknown-id cover the cases that matter.
- Hand-rolled DFU codecs: a strict Gson parser gives field-specific error messages for admins.
