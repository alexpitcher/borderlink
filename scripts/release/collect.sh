#!/usr/bin/env bash
# Collects what a release publishes into ./release: the jar, a build note and checksums (#235). Run after `./gradlew build`.
# CI runs this on every pull request so the release workflow's packaging is exercised before a tag is ever pushed.
#   usage: scripts/release/collect.sh [commit-sha]
set -euo pipefail
cd "$(dirname "$0")/../.."

prop() { sed -n "s/^$1=//p" gradle.properties | tr -d '\r'; }
version="$(prop mod_version)"
commit="${1:-${GITHUB_SHA:-$(git rev-parse HEAD)}}"
jar="build/libs/borderlink-${version}.jar"
[ -f "$jar" ] || { echo "::error::$jar not found; run ./gradlew build first" >&2; exit 1; }

rm -rf release
mkdir -p release
cp "$jar" release/
cat > "release/borderlink-${version}-build.json" <<JSON
{
  "mod": "borderlink",
  "version": "${version}",
  "commit": "${commit}",
  "minecraft": "$(prop minecraft_version)",
  "forge": "$(prop forge_version)",
  "java": 17,
  "jar": "borderlink-${version}.jar"
}
JSON
(cd release && sha256sum "borderlink-${version}.jar" "borderlink-${version}-build.json" > SHA256SUMS && sha256sum -c SHA256SUMS)

# the note must be valid and name this build; the jar must be a real jar that carries the mod metadata
grep -q "\"version\": \"${version}\"" "release/borderlink-${version}-build.json"
unzip -tq "release/borderlink-${version}.jar" > /dev/null
unzip -l "release/borderlink-${version}.jar" META-INF/mods.toml > /dev/null    # no "| grep -q": it ends a long listing early, which pipefail reports as an error
echo "release files:"; ls -l release
