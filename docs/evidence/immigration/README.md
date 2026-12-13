# Immigration, visas and agreements — evidence

Produced on the pinned target (Minecraft 1.20.1, Forge 47.4.28, Java 17.0.21) in a Linux sandbox with **software OpenGL (Mesa
llvmpipe) under Xvfb**. Read the labels: they say what kind of evidence each item is.

## 1. Automated tests (no client)
`./gradlew --offline test --rerun-tasks` → **436 tests, 0 failures, 0 skipped** (BUILD SUCCESSFUL).
Immigration-specific classes: `PolicyResolverTest` (7), `ImmigrationPolicyTest` (8), `PolicySummaryTest` (4), `AgreementTest` (14),
`AuthorizationTest` (13), `AuthorizationConsumptionTest` (5), `ImmigrationServiceTest` (16, includes the cross-country admin denials and
"a country you cannot administer looks like one that does not exist"), `ImmApiTest` (6, the request bodies the screens send),
`DataNbtImmigrationTest` (5), `RailwayScenarioTest` (6, the France–England channel railway as configuration only), plus the BMS
additions in `BmsServiceTest`, `BmsCodecTest`, `DataNbtBorderEventsTest`, `BorderLedgerTest`, and `LangCompletenessTest` (every key in
en/fr/de with matching placeholders).

## 2. In-world GameTests (real gate, headless server)
`./gradlew --offline runGameTestServer` → **All 89 required tests passed** (82 earlier + 7 new in `ImmigrationGameTests`):
open borders admits anonymously with no passport record; an own national returns under a *prohibited* fallback; visa required →
refused at the chamber → visa issued → consumed **exactly once** on the completed entry → next attempt refused as exhausted (and a
save/reload in between does not change the count); an abandoned attempt does not consume; a revocation before processing refuses
with a safe release; a revocation or policy change **after** the decision was approved neither traps nor punishes the passenger and
the entry is counted; a regional-union group rule admits with a `group:` basis.

## 3. Real Minecraft client, integrated server (local runtime)
Driver: `src/gametest/.../dev/ImmigrationShowcase.java` (dev-only, inert unless `-Pimm`).
Run (phase 1 on a fresh world, then phase 2 reopens the saved world):
```
LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew --offline runClient -Pimm
… same with -Pimm=2
```
Result of the run that produced these files: phase 1 **7 passed, 0 failed**; phase 2 **1 passed, 0 failed** (checks are logged as
`PASS:`/`FAIL:` by the driver; the screenshots were reviewed by eye).

What is real: the real client, the real integrated server, the real network channel and codecs, the real screens (dashboard →
Edit country → Rules → *Immigration policy…*, the kiosk screen, the BMS screens), the real gate (`GateMachine` + reader adapter) and
the real persistence path. Every record in the BMS comes from a real gate transaction.

| File | Shows |
|---|---|
| 01 | Country dashboard, Rules tab, the **Immigration policy…** button |
| 02 | A country that never saved a policy: **Passport Control** with the example-passenger preview already answered |
| 03–05 | The Open Borders, Regional Union and Controlled Immigration presets (summary + preview change) |
| 06–09 | Rules, Visas & ETA offers, Citizenship, History tabs |
| 10–11 | Two groups containing the same nationality: the **conflict is named** and the first group wins; the Groups tab |
| 12–13 | Kiosk: "entry to Aurelia is: Visa required" for a Borealis passport, offers, then the visa issued |
| 14–17 | Agreement lifecycle on the real screen: proposed (waiting for Borealis), in force, issued authorizations in all states (valid / expired / no entries left), cancelled |
| 20–23 | BMS: overview; an entry showing **basis, policy revision, authorization, stay-until**; refusals *Visa required* and *No entries left*; Visas & stays table |
| 24–25 | BMS revoke: confirmation, then *Revoked* with the reason and who |
| 26–27 | Possible-overstay view (empty state), traveller profile with travel authorizations |
| 30–31 | After a **full restart**: the Visas & stays table and the entry decision details are intact |

Bugs this run found and fixed (they would not have shown in unit tests): the revocation reason was lost when the confirmation screen
rebuilt the pane, and the service's error key never matched the mapping so a missing reason was reported as "no such
authorization"; the BMS detail pane clipped long labels/values; the preview stayed on "Working it out…" until the first edit; the
conflict warning and the footer were clipped; a cancelled agreement showed a raw country id. `ImmApiTest`/`BmsServiceTest` now pin the
key mapping.

What is simulated (be sceptical accordingly):
- Nobody presses movement keys. Positions are set directly and gate taps call the same `tap` entry point as a right-click. The kiosk
  and BMS are opened through the same server entry points the blocks' right-click uses, and buttons are pressed through the real
  widgets' `onPress`.
- One real client. Other travellers (Marta, Jonas) are server-side mock players; their authorizations (one **expired**, one
  **valid**) are **seeded through the registry** so the table shows every state. They did not travel.
- Agreements were **proposed / accepted / left through the service** (the same calls the screens make), not by filling in the
  agreement editor in the client; the screens only display them. The editor itself was not driven.
- The single-player owner is a **global** administrator, so country-scoped denial (an administrator of country A acting for B) is
  **not** shown here; it is covered at service level (`ImmigrationServiceTest`, `ImmApiTest`, `BmsServiceTest`) only.
- The possible-overstay list is shown as the **empty state**: a real overstay needs real days to pass (`StayWatch` logic is unit-tested).
- An ETA is offered (07) but never issued in the client run (the Borealis nationality was not eligible for it: the kiosk shows the
  button disabled with the reason, 12); ETA issuance is covered by `ImmigrationServiceTest` only. Own-national return, open borders,
  group basis and policy-change-while-occupied are covered by GameTests, not by screenshots.

## 4. Not done / not verified
- **Dedicated server**: not run (needs `eula=true`, deliberately not written on the maintainers' behalf).
- **Two-client multiplayer**: not run.
- **Real walking**, real skins of real accounts, performance on a real GPU: not exercised (software GL at 1280×720).
- **French and German** are complete (a test checks every key and placeholder) and machine-assisted; **no native-speaker review**; the
  screenshots are English.
- The three clocks (game ticks for passports, real UTC for authorizations/agreements/stays) are documented in ADR 0008; a server
  whose real clock is changed will change when authorizations expire. No NTP/trust claim is made.
- Citizenship rules (issue #8 will extend them) are implemented as the interface described in ADR 0008, not as the full citizenship
  product.
