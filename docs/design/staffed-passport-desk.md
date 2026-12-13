# Staffed passport inspection desk (#61)

A functional alternative to the e-gate: a passenger presents a passport to a villager immigration officer at a physical desk, watches the officer inspect and stamp it where applicable, receives it back, and proceeds through the controlled lane if authorised.

## Implementation contract

- Model a compact modular desk with officer-side and passenger-side positions, passport inspection surface, status indicator and compatible controlled barrier. Supply original editable Blockbench source and generated game assets. Provide a realistic staffed-lane appearance, not an automated reader with a decorative NPC. Consider accessible desk height and queue layout.
- Investigate native villager workstation/POI/profession AI versus a dedicated villager-derived officer. Choose a reliable assignment and persistence strategy, no wandering away mid-inspection, no trading screen as inspection UI. Provide an explicit unstaffed status and documented staffing workflow.
- Reuse existing equipment identities, door ownership, facilities/lane numbers, territory authority, passport and visa policy, journey records and stamp semantics. Integrate with checkpoint builder where appropriate; do not fork immigration rules. Coordinate security alarms with #65 (wrong holder or blacklisted passport).
- Server-authoritative inspection phases: idle, presentation, inspection, decision, return, authorised crossing or refusal/return path. One passenger/session per desk, configurable delay, bind to document ID and holder, revalidate before authorisation. Respect existing emergency and fail-open semantics; do not invent automatic detention.
- Animate passport handover, officer reading/handling, stamp gesture where policy warrants, and return. Prefer a synced visual proxy of the actual passport appearance while authoritative inventory ownership stays with the player. No duplication/loss on cancellation, death, disconnect, chunk unload, officer removal or restart. Do not apply stamps/crossing records twice or before the appropriate authoritative event.
- Expose staffed-lane availability, configurable eligibility and status through existing admin UI and terminal displays. Keep ordinary refusals distinct from security alerts. No private passenger data broadcast on public displays.

## Acceptance

1. End-to-end staffed lane in a disposable world: real officer at desk, visible passport transfer/inspection/return, correct admission and refusal; no placeholder UI. Include screenshots and animation evidence.
2. Test valid, invalid, expired, another player's and blacklisted passports where supported; verify policy parity, records, no duplicate or lost documents, concurrent players, officer absence, interruption, restart and adjacent-lane isolation. Add unit and GameTests using actual server path; run build and CI.
3. Verify real client with shaders off/on and multiplayer; report untested combinations explicitly. Coordinate with #59 visual regressions rather than introduce a separate render workaround.
4. Document workstation placement, assignment, permissions, timing, operational states and safe removal. Preserve existing automated lanes and world compatibility.

Start with a focused ADR for officer lifecycle and session/animation integration, then deliver a complete vertical slice. This document is an implementation handoff, not a claim that the desk exists or works yet.
