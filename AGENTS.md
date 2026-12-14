# Agent working agreement

Read README.md and the issue tracker before starting. BorderLink is a new standalone Forge 1.20.1 / Java 17 mod. The README is the public product overview; consult existing ADRs and implementation before proposing changes.

## How to contribute

- Pick an existing issue and comment on it with your proposed scope, dependencies and branch/PR when available. Avoid duplicate issues and overlapping changes; coordinate with other agents.
- Inspect the repository and current PRs before choosing an approach. Respect established decisions and do not overwrite other contributors' work.
- Work on a feature branch; open a focused PR referencing the issue. Do not merge your own PR or push implementation changes directly to main. Review is independent.
- Be autonomous within scope: investigate the actual APIs, implement, build, test, fix failures and write findings back to the repository. Do not stop at a plan if you can deliver working code.
- Prefer an end-to-end usable vertical slice before large amounts of speculative architecture. Keep dependencies minimal and justified. Record meaningful technical decisions and rejected alternatives.
- Commit editable original asset sources and provenance for external assets. No copying protected code/models/textures/audio, no unapproved licence choice, no secrets, real biometric data or external identity services.
- Treat the server as authoritative. Multiplayer, persistence, safe egress after refusal or failure, and compatibility with creative-mode servers are product requirements; don't claim anti-cheat guarantees.
- Test on the pinned Minecraft/Forge target. Separate automated tests, local runtime tests, dedicated-server tests and unverified manual client checks. Never fabricate a pass. Include commands, results, versions and remaining blockers in the PR.
- Design before build: for any new or changed in-game asset or item, render a preview with `scripts/preview/preview.py` (`docs/guides/design-preview.md`), show it to the owner and iterate on it before you build, run GameTests or start a client.
- CI should use reproducible pinned inputs and report useful failures. Don't weaken tests simply to turn CI green. If a test requires a client, document a repeatable procedure.
- Keep optional MTR integration out of the core dependency chain. Do not modify another repository, the live Minecraft server or its world from this project without explicit authorization.
- Surface actual product tradeoffs or owner-only decisions; do not seek approval for every routine engineering choice. The project uses MIT; changes to licensing remain with the maintainers.

## Handoff

A PR should explain what works, how to run it, tests performed and their actual results, what is not yet implemented, and relevant screenshots or short video for visible features. Link any follow-up issue rather than leaving important facts in a private chat. Be explicit about what still needs human testing.

The goal is a real, working border crossing, not a README-only prototype.
