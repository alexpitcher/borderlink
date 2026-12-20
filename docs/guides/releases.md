# Releases for downstream projects

A maintainer publishes a version by pushing a tag that matches `mod_version` in `gradle.properties`:

```powershell
git tag v0.1.0
git push origin v0.1.0
```

`.github/workflows/release.yml` then builds that commit with the same steps as CI (`./gradlew build` with the unit tests, and `./gradlew runGameTestServer`) and, only if they pass, creates a GitHub release named for the version, Minecraft and Forge, marked pre-release while BorderLink is in early development. It refuses a tag that does not equal `v<mod_version>`.

Each release holds:

| File | What |
|---|---|
| `borderlink-<version>.jar` | the mod jar, exactly what `./gradlew build` puts in `build/libs/` (a normal Forge production jar) |
| `borderlink-<version>-build.json` | version, commit, Minecraft version, Forge version, Java version |
| `SHA256SUMS` | checksums of the two files above |

A downstream CI (RailwayLink, #235) can pin a version instead of a commit and download it from a stable URL:

```
https://github.com/alexpitcher/borderlink/releases/download/v<version>/borderlink-<version>.jar
https://github.com/alexpitcher/borderlink/releases/download/v<version>/borderlink-<version>-build.json
```

Check `SHA256SUMS` after downloading. The public API your mod may call is described in [integration-api.md](integration-api.md); `BorderLinkApi.API_VERSION` is separate from the mod version.
