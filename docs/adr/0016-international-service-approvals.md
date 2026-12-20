# ADR 0016: Country approvals for international railway services

Status: Accepted by the owner (decision for #234); implementation not started.

## Context

RailwayLink (a separate mod) runs railway services on MTR. A route that crosses a border is an *international service*. RailwayLink must not invent country approvals itself (a second source of truth for border policy); it asks BorderLink. BorderLink alone decides immigration; a ticket is never clearance. AGENTS.md requires that egress stays safe after a refusal or failure.

## Decision (owner)

1. **BorderLink owns the approval.** For each international service and each country it crosses, BorderLink holds one approval record.
2. **States:** `REQUESTED`, `APPROVED`, `DENIED`, `WITHDRAWN`. A service is *cleared* only while every crossed country is `APPROVED`.
3. **Who answers:** the administrators of that country (the same set the public API already exposes: named country administrators and global administrators). The requesting railway operator can request and re-request, never approve.
4. **Withdrawal may halt a running service**, as chosen by the owner.

## Constraint on halting (needs owner confirmation)

AGENTS.md makes safe egress after refusal a product requirement, so "halt" is defined narrowly: BorderLink only **publishes** the withdrawal; it never moves, stops or deletes a train. The consuming mod may stop the service **at the next station where passengers can leave**, never between stations, never at a point with no platform. A withdrawal never blocks passengers already on board from leaving, and never prevents the service returning empty to its depot. If the owner wants a harder stop, that is a new decision.

## Contract (to build)

- API (`api` package, minor bump): `internationalApprovals(serviceId)` returns, per crossed country, state, who decided, when, and a reason key; `requestApproval`, `decide` are **not** in the read-only API. Changing state goes through BorderLink's own administration UI and a narrow, authorised service call that records the actor. Consumers may only *request*.
- Events: `BorderLinkChangedEvent` gains `APPROVAL_REQUESTED/APPROVED/DENIED/WITHDRAWN` kinds (`countryId`, service id).
- Persistence: server-authoritative, versioned in `borderlink.dat`; an approval for a service RailwayLink no longer has is kept until a country administrator clears it.
- UI: country administrators answer from the dashboard (no commands, see the project's UI-only rule). Texts are translation keys.
- Optional dependency: BorderLink never depends on RailwayLink; a service id is an opaque string.

## Alternatives rejected

- **RailwayLink holds approvals.** Rejected by the issue and owner: second source of truth.
- **Withdrawal never affects running trains.** Safest, but the owner chose that withdrawal can halt.
- **Halt immediately wherever the train is.** Violates safe egress.

## Open for the owner

Confirm the narrowed meaning of "halt" above; whether a global administrator may answer for a country; whether `DENIED` before departure blocks the first departure or only entry past the border.
