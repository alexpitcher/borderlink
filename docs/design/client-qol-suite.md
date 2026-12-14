# Client-side quality-of-life suite

## Goal
Make Train 3.0 easier to build, navigate and debug without adding dedicated-server dependencies or changing gameplay. Maintainer specifically requests a top-of-screen block identification overlay; Jade is the first priority.

## Candidates (Forge 1.20.1)

| Mod | Purpose | Priority |
|---|---|---|
| Jade | Block/entity identification, source mod | Required |
| Controlling | Keybind search and conflict detection | High |
| Mouse Tweaks | Inventory dragging and scrolling | High |
| BetterF3 | Configurable readable debug overlay | High |
| Just Zoom (or compatible equivalent) | Adjustable zoom | High |
| Screenshot to Clipboard | Share playtest screenshots | Medium |
| ShulkerBoxTooltip | Container previews | Optional |
| Better Ping Display | Numeric multiplayer latency | Medium |
| AppleSkin | Hunger/saturation HUD | Optional (creative project) |
| Better Advancements | Improved advancement UI | Optional (creative project) |

Keep existing JEI, Xaero maps and performance mods. Avoid duplicate functionality, unnecessary HUD clutter, server-side requirements, or mods requiring Fabric/Iris. Consider creative-mode building usefulness first.

## Implementation
- Verify exact Forge 1.20.1 versions, download sources, licenses, required dependencies and client-only operation from upstream metadata; do not guess pins. Use an alternate maintained mod only when necessary and explain the substitution.
- Update `modpack/pack.json` and regenerate `third-party.json` with the existing resolver; mark these mods and exclusively client-side dependencies `env.client=required` and `env.server=unsupported` with rationale. Do not change existing shared dependencies' environment flags. Keep optional candidates out if they provide little value or cannot operate on an unmodified server; document why.
- Build/validate the mrpack using the existing scripts. Verify dedicated-server export has none of the new client-only artifacts and that a client joins the existing server without them installed there. Jade may expose less detail without server support; baseline block/mod identification must work without it.
- Use a disposable client instance to test startup, creative inventory, block identification on BorderLink/MTR/Create blocks, keybind conflicts, zoom, F3 and screenshot workflow; test Oculus/Embeddium with shaders off/on, and Windows/macOS where available. Do not claim successful launches or compatibility without evidence. Check #59 rendering regressions are not worsened.
- Default HUD should be unobtrusive, zoom should have no conflicting keybind, and no server permission or policy changes are needed. Include exact pins, test evidence, limitations and removal/rollback instructions.

## Status
Pinned in `modpack/pack.json` / `third-party.json`: Jade, Controlling (+ Searchables), Mouse Tweaks, BetterF3, Just Zoom (+ Konkrete), Screenshot to Clipboard, Better Ping Display. All `env.server=unsupported`; the server install set is unchanged. Not included: ShulkerBoxTooltip, AppleSkin, Better Advancements (little value for creative building), Zoomify (no 1.20.1 Forge build), OK Zoomer (all rights reserved).
Offline checks (SHA-1, mods.toml dependencies) are done; the runtime items in Implementation (client launch, Jade overlay, keybind conflicts, zoom, F3, screenshots, shaders on/off, joining the existing server without these mods) are **not yet tested** and need a client; see `modpack/README.md`.
