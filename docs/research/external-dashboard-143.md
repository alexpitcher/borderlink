# Authenticated external BorderLink management dashboard: feasibility and threat model (#143)

Research only; nothing is built. Hosting, authentication and deployment belong to the owner, so this ends with decisions for him, not a design commitment. **[code]** = read in this repository; **[bytecode]** = read from the pinned MTR 4.0.5 jar with `javap`; neither was run as a web service.

## 1. Starting point
- All BMS operations are already a transport-independent request/response layer: `BmsService.handle(BorderLinkData, Actor, BmsRequest, Env)` **[code]**. `Actor` is a plain record `(UUID, name, authorized, countries)` built by `Authorization.actor(ServerPlayer)` from live server state (operator level or country grants), so a different front end could call it **without a `ServerPlayer`**. Scope, per-country grants, the audit log (`audit(...)` on every mutation), paged export (200 rows/page, 5000 max) and the "unauthorized" refusal all live inside it.
- Authority today is the Minecraft server: a player must be online with the right permission level or grant. There is no account system, password or session outside the game.

## 2. Should it extend MTR's web service?
No. What I found of it **[bytecode]**: Jetty is bundled in the MTR jar (`org/eclipse/jetty`), started from `org.mtr.core.Main$MainWebServlet` in MTR's binary-only simulation core, with a client servlet that proxies map requests (`ClientServlet`). I found no authentication layer in the classes I searched (a search for `Authorization`, `password`, `bearer`, `apikey` matched only the generated static-resource holder `WebserverResources`); this is not an exhaustive review. Reasons not to attach BorderLink data to it:
- It is a public-by-design map; putting passport and crossing data behind the same listener and port invites accidental exposure.
- The core is binary-only and its servlet surface is not a supported extension point, so a change in MTR breaks us silently (ADR 0003, ADR 0006).
- BorderLink must work when MTR is absent (optional integration, ADR 0003).

## 3. Recommended shape if it is ever built
A separate, **opt-in, off-by-default, BorderLink-owned** listener, kept out of the core dependency chain (own module or config switch), bound to loopback by default so the owner chooses the exposure (reverse proxy with TLS, VPN or tunnel).

- **Authentication.** A short-lived, single-use token issued **in game** to an online player (command or the BMS terminal), exchanged for a session cookie bound to that player's UUID, expiring on idle, on logout from the game server and on revocation of the player's permission. No passwords stored, no third-party identity service. The role is re-derived from live permission and country grants on every request, never cached in the token.
- **Authorization.** Only through `BmsService.handle` with an `Actor` built by the same rules as `Authorization.actor`, so web and in-game scope are identical and cannot diverge. No second permission table.
- **Audit.** Every request that changes state writes the existing audit entry with the actor and an `origin: web` marker; failed logins and token exchanges are logged separately.
- **Data minimisation.** Version 1 serves the overview, the checkpoint list and the audit view. Passport serials, holder names and the ledger stay in-game-only unless the owner opts in per field; where served, the existing paging caps and country scoping apply and responses carry `Cache-Control: no-store`.
- **No gate control in v1.** Read-only first. Gate state changes and passport revocation (the two high-impact writes) are a separate later decision with a confirm step, rate limit and in-game notification to the affected country's administrators.

## 4. Threat model (summary)
| Threat | Mitigation in the shape above | Residual |
|---|---|---|
| Unauthenticated access | Off by default; loopback bind; token exchange required for every route | Owner's proxy exposure choices |
| Stolen session | Short idle expiry; revoke on game-side permission loss; `HttpOnly`, `SameSite=Strict`, TLS required when not loopback | Cookie theft on a compromised browser |
| Token interception | Single use, short life, issued only in game | Chat/screen leaks of the token |
| Privilege confusion between web and game | One `Actor` derivation, one `handle` | A bug in the derivation affects both |
| Over-sharing personal data | Field allow-list, scope, paging caps, no ledger by default | Owner opts in |
| CSRF / injection | `SameSite=Strict`, JSON only, no string-built queries, output encoding | Standard web risk; needs a review |
| Remote destructive actions | None in v1; later: confirm, rate limit, notify | Decision needed |
| Denial of service | Small request budget per session, server-thread work queued not run inline | Public exposure is the owner's |
| Real-world data | The project's rule: no real biometric data or external identity services; all data is in-game fiction | None added |

## 5. Feasibility and cost
Technically feasible without touching the existing BMS code: a thin HTTP adapter, a token store and a small front end. The server thread must remain the only place that mutates `BorderLinkData` (requests are marshalled onto it). The dependency question is the real cost: the JDK's `com.sun.net.httpserver` suffices for a loopback JSON API, avoiding a new library; a UI would be a static page.

## 6. Decisions for the owner
1. Is a web dashboard wanted at all, given the in-game BMS terminal already covers these roles?
2. If yes: loopback-only with the owner's own proxy, or should BorderLink ever bind a public port?
3. Which fields may leave the game (v1 suggestion above), and may it ever write?

Until these are answered I would not start implementation.
