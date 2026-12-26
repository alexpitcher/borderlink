# Public distribution audit — 2026-12-13

Scope: documentation and targeted GitHub searches of main at `770beef7bf0424b701b62190336144b68d7331ac`, plus review of the latest 100 commit subjects and selected commit details. This is a preliminary audit, not a full clone, binary inspection, legal clearance or all-ref secret scan.

## Findings

| Component | Evidence | Decision |
|---|---|---|
| Core models, textures, synthesized sounds | [Asset register](register.md), editable Blockbench sources and generation scripts | Documented as original; MIT for contributor-owned work, subject to contributor consent and verification. |
| Railway pictograms and Pinhead | [Symbol sources](../../assets-src/symbols/README.md), [Pinhead attribution](../../assets-src/symbols/pinhead/README.md) | Documented CC0; preserve notices, verify upstream bytes and include notices in distributions. |
| Barlow SemiBold | [Font provenance](../../assets-src/fonts/README.md), OFL-Barlow.txt | SIL OFL 1.1, not MIT. Build now copies OFL and MIT notices into the mod JAR; verify actual JAR contents. |
| MTR | Optional compile/runtime development dependency, pinned SHA-1 in gradle.properties | Not intended to be redistributed inside BorderLink; inspect final JAR. |
| Optional MTR signage pack | [AI sheet provenance](../../assets-src/ai-icons/PROVENANCE.md) | HOLD separate pack distribution until Ollie confirms source rights and permission; alternatively replace sheet with verified original/CC0 graphics. Root MIT does not establish missing rights. |
| Station board voices (`sounds/pa`, inside the mod) | [Provenance](station-board-voices.md), `scripts/announcements/build_boards.py` | Synthesised EN/FR/DE speech pieces from the same three open-licensed Piper voices, and original chimes. Preserve the SIWIS CC-BY-4.0 attribution. |
| Station chimes & spoken PA (`borderlink-announcements`) | [Pack documentation](../../resourcepacks/borderlink-announcements/README.md), [Provenance](../../resourcepacks/borderlink-announcements/PROVENANCE.md), `scripts/announcements/build_pack.py` | 7 original mathematically synthesised chimes (MIT) + 21 spoken EN/FR/DE clips generated from `voice-scripts.json` using open-licensed Piper voice models (`en_GB-cori-high` Public Domain, `fr_FR-siwis-medium` CC-BY-4.0, `de_DE-kerstin-medium` CC0-1.0). Preserve SIWIS CC-BY-4.0 attribution in `PROVENANCE.md`. CWP UK pack stays an external Modrinth download in `modpack/third-party.json`, never committed to git. |
| National totems | [Guide](../guides/national-totems.md), scripts/totems/build_pack.py | Original generated geometry, flags and pictogram; [Barlow SemiBold and PT Sans Bold](../../assets-src/fonts/README.md) (both OFL 1.1) rendered to PNG. No font binary in the optional pack. |
| Main-menu panorama | [Guide](../guides/menu-panorama.md), src/gametest/.../dev/PanoramaShowcase.java | In-game renders of an original scene; they contain Minecraft and MTR textures as drawn by the game (owner-requested in-game imagery, #138). Owner to confirm this is acceptable for public pack distribution. |
| Railway equipment objects | [Guide](../guides/railway-equipment.md), scripts/railway_objects/build_pack.py | Original generated geometry and textures; [Barlow SemiBold](../../assets-src/fonts/README.md) (OFL 1.1) rendered to PNG for sector letters. No font binary in the optional pack. |
| Railway construction templates | [Guide](../guides/railway-templates.md), scripts/railway_templates/build.py | Original generated block layouts (vanilla blocks plus `mtr:platform`); no textures, models or third-party schematics. |
| Station adverts (Tianjin PIDS) | [Guide](../guides/station-advertising.md), scripts/station_ads/build_pack.py | Original generated illustrations, fictional places and brand; [Barlow SemiBold](../../assets-src/fonts/README.md) (OFL 1.1) rendered to PNG. Uses Tianjin Metro's documented ad format; no addon files copied. |
| Local Train 3.0 modpack | modpack/third-party.json, modpack/extras.json, modpack/README.md | HOLD public modpack release. Hash-pinned downloads are not proof of redistribution permission or platform compliance; six extras have unknown licence metadata. Inspect actual archives for bundled third-party files; separate from standalone mod release. |
| Gradle wrapper | gradlew, gradlew.bat and wrapper JAR | Preserve upstream Apache notices and verify wrapper integrity. |
| Historical evidence | Screenshots, playtest logs, local-project references, older modpack revisions | Check for private server details, player identifiers, credentials and third-party material. The modpack README references an internal infrastructure repository. |

## Repository history and credentials

Default-branch keyword searches: password returned no matches; token returned two formatting/policy files; secret returned three files (working agreement, policy decision and test). These are not reliable secret scanning results: indexed search cannot prove absence of secrets, inspect every binary, or cover deleted content. Latest 100 commit subjects were inspected; older commits, tags, other refs and full historical patches were not exhaustively scanned.

Before announcing release, run from a trusted full clone:
```sh
git fetch --all --tags --prune
git log --all --name-only --format= | sort -u
gitleaks git --log-opts="--all" --redact .
git ls-files
./gradlew clean build
jar tf build/libs/borderlink-0.1.0.jar
```

Inspect all history path names and evidence binaries, any archives and their contents; review findings privately. If a real secret is found, rotate it before considering coordinated history rewriting. Do not put secret values in issues or logs. Do not rewrite history without maintainer approval.

## Release gates

- Confirm contributor permission for MIT, including the owner-supplied icon sheet if intended for release.
- Verify CC0 source files and provenance; package appropriate third-party notices.
- Verify final standalone JAR contains only intended assets and required notices.
- Complete all-ref secret/history scan and manual evidence/privacy review.
- Keep optional signage and local modpack out of public release artifacts pending their separate clearance.

No clean bill of health is asserted. The repository is already reported public by GitHub; the gates above concern further distribution and promotion.
