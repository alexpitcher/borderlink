# BorderLink

BorderLink is a planned Minecraft Forge mod for immersive, fully automated fictional border crossings, initially intended for modern international railway stations but usable in airports, ferry terminals and other transport hubs. It should make an international journey feel meaningfully different from a domestic one, without requiring another player or an NPC to act as an immigration officer.

**Status:** pre-development. This README describes the intended experience, not implemented functionality. The first implementation agent is expected to research and propose the technical foundations.

## Target and boundaries

- Minecraft Java Edition 1.20.1, Forge 47.x, Java 17.
- Standalone functionality; compatibility with Minecraft Transit Railway (MTR) 4.0.5 and Create 6.0.8 is important, but neither should be a mandatory dependency for the core.
- Multiplayer dedicated servers are a first-class use case, including creative-mode worlds.
- Countries, territories, checkpoints and policies are fictional and configurable, not hard-coded to a particular map.
- Automated ordinary travel and self-service document issuance; no staffed border, NPC immigration officer or manual approval required.
- Roleplay infrastructure, not an anti-cheat or real-world identity verification product. Never collect real identity or biometric data. Do not require external services.
- Independent development; the base railway world must remain playable without BorderLink.

## Intended passenger experience

A passenger enters an international concourse, approaches a passport e-gate and scans their in-game document. The first barrier admits one passenger, closes, and the gate shows identity/eligibility checks in progress. The server validates the issued document, its holder, expiry and destination policy. An approved passenger exits through the second barrier and the crossing is recorded once they actually pass through. A refused passenger receives a readable reason and can safely return through the entrance. The lane resets automatically. No other player needs to intervene.

BorderLink should feel like a convincing transport facility, not a generic keycard reader with a renamed door.

## Product ideas

| Area | Desired outcome |
|---|---|
| Passports | Original 3D item and readable document UI; fictional issuer, holder, unique ID, issue/expiry dates; revocation and replacement. |
| Countries and immigration | Configurable countries/territories, nationality, visa-free agreements, visas, entry/exit rules and optional residency. |
| Self-service kiosks | Automated passport/visa issuance where eligible, with readable reasons for refusal. |
| Automated e-gate | Modular two-door glass lane with scanner, camera-style identity check, indicators, processing states, smooth animation and collision matching actual door state. |
| Signage and fixtures | Entry/exit signs, eligibility lanes, glass partitions, queue rails, accessible wider lane, bilingual/configurable wayfinding. |
| Audio | Original or licensed scanner beeps, gate motor sounds and success/refusal cues. |
| Multiplayer | Server-authoritative validation and persistence; safe concurrency, restart/disconnect recovery, emergency reset and safe egress. |
| Crossing history | Minimal in-game records, configurable retention, recorded only when appropriate; no external personal data. |
| Railway integration | Optional integration with MTR station facilities or documented APIs after standalone gates work; never rely on unverified internals. |

## Minimum useful prototype

One configurable fictional origin/destination, an automatically issuable passport, one working two-door gate, server-authoritative owner and validity checks, readable approval/refusal feedback, safe return on rejection, and persistence across a dedicated-server restart. A second client must see consistent state; simultaneous use must not leave either player trapped. This is an end-to-end vertical slice, not merely a collection of registered blocks. Visual polish, visas and a richer terminal can follow in coherent increments.

## Quality and inspiration

Real airport/railway e-gates and the publicly visible presentation of [CROWDSAFE](https://www.curseforge.com/minecraft/mc-mods/crowdsafe) are useful visual references. BorderLink is not a fork or a port. Do not copy code, textures, sounds, models, names or branding from another project without explicit compatible permission. Use original or properly licensed assets and record provenance. Verify any third-party licences; the repository's own licensing decision is still open.

A polished terminal should ultimately have convincing glass and metal geometry, animated displays, useful audio, proper rotation/placement and accessible feedback using text/icons as well as colour.

## Development

See [AGENTS.md](AGENTS.md) for the working agreement and [the issue tracker](https://github.com/alexpitcher/borderlink/issues) for starting work. Technical architecture, storage format, libraries, build layout and integration contracts are deliberately not prescribed here. Investigate real Forge 1.20.1 APIs, choose a justified implementation, record decisions, and demonstrate working behavior with tests and evidence.

Open decisions include the project's licence, exact policy defaults, visual style and lane dimensions, document issuance rules, and how optional MTR integration should behave. Fictional borders and world layout belong to individual servers rather than being hard-coded into the mod.

No code or assets are claimed to exist until they are actually committed and validated.

## Third-party software
BorderLink can display the railway network of [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway) 4.x on its territory map when that mod is installed. MTR is released under the MIT licence (© the MTR authors). BorderLink does not include or redistribute MTR: the build downloads release 4.0.5 (SHA-1 verified) only to compile and test the optional integration, and the shipped jar has no dependency on it. See `docs/adr/0006-mtr-map-integration.md`.

The Border Management System (crossing records, registers, checkpoint control, CSV export) is described in `docs/adr/0007-border-management-system.md` and `docs/guides/border-management.md`; its evidence and what was not verified are in `docs/evidence/bms/README.md`.

Immigration policy (presets, nationality rules and groups, visas/ETAs, agreements, citizenship rules) is described in `docs/adr/0008-immigration-policy-agreements-authorizations.md` and `docs/guides/immigration.md`; its evidence and what was not verified are in `docs/evidence/immigration/README.md`.
