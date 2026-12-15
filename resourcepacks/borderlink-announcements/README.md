# BorderLink multilingual station announcements (`borderlink-announcements`)

Default-enabled resource pack shipped with BorderLink and its modpack alongside Modrinth's `CWP Extension - Announcements.zip` (#83). BorderLink's core mod still works standalone if a player disables the pack; its own `scan_ack/approved/refused/door_motor` equipment sounds and personal `ENTRY` gate welcome policy remain independent.

| Content | State |
|---|---|
| Seven original national chimes (`fr`, `gb`, `de`, `at`, `be`, `ie`, `lu` — e.g. FR `D5-F5-A5` bell, GB `G4-D5`, DE `E5-G5-E5`, AT `A4-C5-E5`, BE `F4-A4`, IE `D5-A4` pluck, LU `G4-B4-E5`) | **Included**, ~0.8–1.0 s, mono Ogg Vorbis 44.1 kHz, matched `-21 dBFS` RMS |
| Twenty-one spoken station PA announcements (`en`, `fr`, `de` × 7 cues: `departure_passport_control`, `arrival_passport_control`, `platform_safety`, `welcome`, `international_service`, `service_delayed`, `platform_changed`) | **Included**, 5.0–12.5 s, national chime + `0.30 s` pause + PA-filtered (`300 Hz – 4.3 kHz`) neural speech at matched `-21 dBFS` RMS, peaks `< -2.5 dBFS`, localised subtitles (`en_us`, `fr_fr`, `de_de`) |
| Six JCM 2.3.0 live station PA presets (`borderlink_pa_dep_gbr|fra|deu`, `borderlink_pa_arr_gbr|fra|deu`) | **Included** (`assets/jsblock/joban_custom_resources.json` + `scripts/pa.js`), driven strictly by live MTR real-time arrival/departure data |

## Provenance & licensing

- **Chimes & PA scripts (`scripts/announcements/build_pack.py`, `pa.js`, `voice-scripts.json`):** Original contributor work under repository **MIT**.
- **Spoken voices (`PROVENANCE.md`):** Generated from `voice-scripts.json` with open-licensed Piper neural models trained on cleared human speech datasets:
  - English (`en_GB-cori-high`, LibriVox Cori Samuel): **Public Domain**
  - French (`fr_FR-siwis-medium`, SIWIS French Speech Synthesis Database): **CC-BY-4.0** (attribution in [`PROVENANCE.md`](PROVENANCE.md))
  - German (`de_DE-kerstin-medium`, OHF-Voice Kerstin): **CC0-1.0**
- **Modpack companion (`CWP Extension - Announcements.zip`):** Downloaded directly from Modrinth (`tgA4e8Ho`, `Vo2DgCqC`, `pack_format` 15) by `.mrpack` installers; never copied into this repository (`LicenseRef-All-Rights-Reserved`).

## Use

Enabled by default on both fresh modpack installs (`overrides/options.txt`) and existing instances (one-time upgrade via `config/borderlink-packs.json` for the shipped BorderLink pack and `config/borderlink-announcements-packs.json` for CWP; manual opt-outs in **Options → Resource Packs** are preserved).

1. **MTR 4.0.5 Train Announcer block (`mtr:train_announcer`):** Right-click with MTR's brush and pick any `borderlink_announce:voice.<en|fr|de>.<cue>`, `borderlink_announce:chime.<cc>`, or CWP `mtr:*` sound ID, with route filter, `stoppedOnly` / `movingOnly`, and delay.
2. **JCM 2.3.0 Live Station PA (`PIDS` block with JCM scripting enabled):** Choose `BorderLink PA — UK/France/Germany International Departures` or `Arrivals`. Announces real-time boarding passport control, arrival border-control direction (never `welcome`, avoiding double-welcome with BorderLink `ENTRY` eGates/booths), real-time delays `>= 2 min`, and verified platform switches, with sequential bilingual queuing and station-wide cooldown.

Full operator guide: [`docs/guides/station-announcements.md`](../../docs/guides/station-announcements.md).

## Verification

- `python3 scripts/announcements/build_pack.py --check` — validates all 28 Ogg Vorbis mono 44.1 kHz clips, durations, peaks (`< -1 dBFS`), RMS matching (`<= 1.5 dB` spread), SHA-256 uniqueness, and 6 JCM PA presets.
- `node scripts/announcements/test_pa.js` — verifies JCM PA layout bounds and real-time-only, delay, platform-change, sequential bilingual, key-block, and station-cooldown invariants.
- Live Forge 1.20.1 + MTR 4.0.5 client harness (`./gradlew runClient -Pannounce`): verifies `SoundManager` registration, `TrainAnnouncerScreen` sound picker, server-side `BlockTrainAnnouncer` persistence + route/speed filtering, and subtitle playback (`docs/evidence/station-announcements/`).
