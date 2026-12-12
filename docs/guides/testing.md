# Testing guide — what runs where, and what has *not* been run

Run all commands with JDK 17 (`export JAVA_HOME=/path/to/jdk17`).

| Level | Command | What it proves | Status in this work |
|---|---|---|---|
| Unit (pure Java) | `./gradlew test` | policy, registry, lane geometry, gate state machine (scenarios + 40-seed fuzz with invariants), safe file IO, lang completeness, core isolation | run, passing |
| In-world GameTests (headless Forge server) | `./gradlew runGameTestServer` | real blocks/block entities/NBT: crossing in 4 directions, refusals, wrong holder/copied item, revoked/expired/replaced, concurrency, adjacent lanes, 2-wide lane, restart recovery, vanished player, emergency redstone, door obstruction, fail-open on controller removal, door collision per phase, persistence round trip, kiosk | run, 29 passing |
| Jar build | `./gradlew build` | reobfuscated jar, resources | run, passing |
| Client launch + screenshots (dev only) | `xvfb-run … ./gradlew runClient -Pscreenshots` | real client loads all assets, renders blocks and the bilingual display (software GL) | see PR for screenshots |
| Dedicated-server smoke | **not run** | needs the operator to accept the Minecraft EULA; the GameTest server does run the mod on the dedicated-server dist | not done |
| Two-client multiplayer | **not run** | no second client/network in this environment | manual procedure below |
| MTR 4.0.5 coexistence | **not run** | jar not downloaded; belongs to #5 | not done |

## Known limits of the automated tests
- Mock players do not run client movement: "walking" is a teleport between lane cells. Collision geometry is checked separately; timing and safety are covered by the fuzzed core.
- A real player disconnect is simulated by removing the player entity.
- "Restart" is simulated by re-creating the controller from its saved NBT, not by restarting the JVM.

## Mutation checks performed
Deliberately breaking the controller's recovery call and the exit-cell guard each made a GameTest fail; five deliberate breakages of the state machine each made a unit test fail.

## Manual two-client procedure
1. Start a server with the jar in `mods/`; join with two accounts A and B.
2. As op: `/borderlink example import`, build a lane (door, 2-cell chamber, door; reader beside the first door), `/borderlink bind gate <readerPos> borderlink_example:borealis_to_aurelia`, place a kiosk and `/borderlink bind kiosk <pos> borderlink_example:borealis`.
3. A uses the kiosk, taps the reader, walks through. B watches from the side: both must see identical door states. `/borderlink crossings` shows exactly one record.
4. Repeat while B tries to follow A in (must be refused), while A logs out in the chamber (lane must recover), and after restarting the server mid-check.
