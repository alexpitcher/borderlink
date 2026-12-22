# Client showcases in CI

A *client showcase* is a dev run of a real Minecraft client (`./gradlew runClient -P<property>`) that drives a scene and writes named
screenshots to `run/screenshots/`. They are how a visible change is checked in game, and they are not GameTests: a screenshot shows a
state, it does not prove a behaviour. Behaviour belongs in a GameTest.

## What runs on a pull request

CI decides, from the files a pull request changes, which showcases it needs (`scripts/ci/plan_showcases.py`, using the `paths` in
`scripts/ci/showcases.json`):

- A change that touches none of a showcase's paths launches no Minecraft client. A typo, a docs-only or manifest-only change is
  never slowed by this.
- Every showcase a change touches runs once, on its own runner, in a virtual display (`.github/actions/client-showcase`).
- The normal build, unit tests, in-world GameTests, packaging checks and the tested-main artifact are unchanged. The showcase jobs
  are additional and do not change which checks are required.
- On a push to `main` no showcase runs: a tested main build publishes its artifacts.

A run is verified, not merely uploaded (`scripts/ci/check_showcase.py verify`). It passes only when the client exits cleanly, the
showcase logs its done marker, and every screenshot named by the showcase's own `shot("...")` calls exists as a real PNG. A failure is
labelled so you know where to look:

| label | meaning |
| --- | --- |
| `timeout` | the client was stopped by the time limit |
| `behaviour` | the showcase's own wait gave up (`timed out waiting for: ...`): the scene did not reach a state it waited for |
| `initialisation` | the showcase never logged a line: the client did not reach the world (for example a stall at texture loading) |
| `incomplete` | the showcase started but did not reach its done marker |
| `artifacts` | the run finished but a named screenshot is missing or is not a valid PNG |
| `client` | the Gradle run failed for another reason |

The uploaded artifact `showcase-<name>-<sha>` holds the screenshots and `run/logs/latest.log`, pass or fail.

## Running the visual suite on demand

Use **Actions → CI → Run workflow** and set `showcases`:

- `all`: every showcase that is not marked diagnostic.
- `booth,security`: exactly those, diagnostic ones included.
- empty: the showcases the branch's change touches, as on a pull request.

Diagnostic showcases (expensive investigations such as a full pack download) are marked `"diagnostic": true` in the registry. They
never run on a pull request or in `all`; name them explicitly.

## Running a showcase locally

Java 17 is required (Forge 1.20.1). On Windows:

```powershell
./gradlew runClient -Pbooth
python scripts/ci/check_showcase.py verify booth
```

`verify` reads `run/logs/latest.log` and `run/screenshots/`. Delete the showcase's saved world before a re-run
(`run/saves/bl_*`): a showcase builds at fixed coordinates and refuses to build over blocks left by an earlier run.

## Adding a showcase

1. Give the showcase a Gradle property in `build.gradle` (`if (project.hasProperty('name')) property 'borderlink.name', 'true'`).
2. Add an entry to `scripts/ci/showcases.json`: the property, the source file, the exact done marker the showcase logs when it
   finishes, and the `paths` whose changes should run it.
3. `python scripts/ci/check_showcase.py validate` must pass. The unit tests (`python -m unittest discover -s scripts/ci -p 'test_*.py'`)
   run in CI.

Do not add a separate client job to `ci.yml`. A showcase is a registry entry, not a job.
