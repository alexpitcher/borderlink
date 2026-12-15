# Multilingual station announcements (#83)

BorderLink ships two active station-announcement resource packs by default:

1. **`borderlink-announcements-<version>.zip`** (`resourcepacks/borderlink-announcements`) — 7 original national chimes, 21 spoken **English (`en_GB`) / French (`fr_FR`) / German (`de_DE`)** international rail & border-control announcements, localised subtitles (`en_us`, `fr_fr`, `de_de`), and 6 **Joban Client Mod (JCM 2.3.0)** live station PA presets.
2. **`CWP Extension - Announcements.zip`** (Modrinth `tgA4e8Ho`, `Vo2DgCqC`, `pack_format` 15) — 6 UK route calling/terminating sound events under `mtr:*`, hash-pinned in `modpack/third-party.json` and downloaded directly from Modrinth CDN (`LicenseRef-All-Rights-Reserved`, never copied into git).

Both packs are enabled on fresh modpack installs (`overrides/options.txt`). On existing instances, `PackMigration` manages the shipped BorderLink pack via `config/borderlink-packs.json`, and `AnnouncementPackActivation` offers the external CWP pack once via `config/borderlink-announcements-packs.json`. If a player manually disables either pack in **Options → Resource Packs**, BorderLink preserves that opt-out on subsequent launches.

---

## Sound event catalogue

### 1. Spoken announcements (`borderlink_announce:voice.<lang>.<cue>`)
Every spoken clip opens with its national chime (`gb` `G4–D5`, `fr` `D5–F5–A5`, `de` `E5–G5–E5`), a `0.30 s` acoustic pause, and `300 Hz – 4.3 kHz` PA-filtered speech normalised to `-21.0 dBFS` RMS (peaks `< -2.5 dBFS`). Wording never invents destination names, delay minutes, or platform numbers.

| Cue (`<cue>`) | Locales (`<lang>`) | Intended trigger |
|---|---|---|
| `departure_passport_control` | `en`, `fr`, `de` | Concourse / pre-boarding gate area before international departures (`30–180 s` before live departure) |
| `arrival_passport_control` | `en`, `fr`, `de` | International arrival platforms — directs passengers to passport control **without** saying "welcome", preventing double-welcome with BorderLink `ENTRY` eGates and staffed booths |
| `platform_safety` | `en`, `fr`, `de` | Platform edge approach warning (`Stand back from the platform edge`) |
| `welcome` | `en`, `fr`, `de` | Domestic or open-border terminus `Train Announcer` blocks where no BorderLink `ENTRY` checkpoint follows |
| `international_service` | `en`, `fr`, `de` | General international-service boarding & travel-document reminder |
| `service_delayed` | `en`, `fr`, `de` | Live real-time delay `>= 2 min` (`deviation >= 120000 ms`) |
| `platform_changed` | `en`, `fr`, `de` | Verified real-time platform change on an active service |

### 2. Standalone national chimes (`borderlink_announce:chime.<cc>`)
`borderlink_announce:chime.fr`, `chime.gb`, `chime.de`, `chime.at`, `chime.be`, `chime.ie`, `chime.lu` (`~0.8–1.0 s`, mono Ogg Vorbis 44.1 kHz, `-21.0 dBFS` RMS).

### 3. CWP UK station announcements (`mtr:*`)
`mtr:ketting_calling`, `mtr:leicester_calling`, `mtr:london_calling`, `mtr:luton_calling`, `mtr:market_calling`, `mtr:nottingham_termin`.

---

## Native trigger workflows

### A. MTR 4.0.5 `Train Announcer` block (`mtr:train_announcer`)
Best for fixed trackside / platform triggers (train approaching platform, stopping at an international platform, or departing a terminus):
1. Place `mtr:train_announcer` under or beside the track sensor position and right-click it with MTR's **Brush** (`mtr:brush`).
2. In **Sound ID**, type `borderlink_announce:voice.` (or `mtr:` for CWP UK clips) and pick the desired cue from MTR's live dropdown.
3. Optional: filter to specific **Routes** (e.g. international high-speed routes only), check **Stopped Only** for arrival announcements (`voice.fr.arrival_passport_control`), and set **Delay** (seconds) so bilingual trackside blocks spaced along a platform play sequentially through MTR's built-in announcer queue.

### B. JCM 2.3.0 Live Station PA presets (`borderlink_pa_*`)
Best for automatic concourse / platform PA driven by real-time MTR predictions (requires **Scripting** enabled in JCM config):
1. Place any JCM scripted PIDS block (`PIDS 1A`, `LCD PIDS`, `RV PIDS`, or a compact platform PIDS acting as a PA controller), bind it to the station's international platforms, and select one of the six presets:
   - `BorderLink PA — UK International Departures (EN/FR)` (`borderlink_pa_dep_gbr`)
   - `BorderLink PA — UK International Arrivals (EN/FR)` (`borderlink_pa_arr_gbr`)
   - `BorderLink PA — France International Departures (FR/EN)` (`borderlink_pa_dep_fra`)
   - `BorderLink PA — France International Arrivals (FR/EN)` (`borderlink_pa_arr_fra`)
   - `BorderLink PA — Germany International Departures (DE/EN)` (`borderlink_pa_dep_deu`)
   - `BorderLink PA — Germany International Arrivals (DE/EN)` (`borderlink_pa_arr_deu`)
2. **Rules enforced by `assets/borderlink_announce/scripts/pa.js`:**
   - **Real data only:** Scheduled-only (`!realtime()`) and departed entries never emit audio; no fake cancellations or invented timings exist.
   - **No double welcome:** Arrival presets emit `arrival_passport_control`, leaving BorderLink's personal `ENTRY` welcome chime/toast exclusively to the passport control gate/booth clearance.
   - **Real-time delays:** `service_delayed` fires once when a live service within 15 minutes has `deviation >= 2 min`, re-arming only if delay grows by another `>= 5 min`.
   - **Verified platform changes:** `platform_changed` fires only if the identical live service run (`routeId:departureIndex`) changes non-empty `platformName()`, or if an operator enters `PA:PLATFORM_CHANGE:<ROUTENUMBER>` in a custom message line for an active service.
   - **Optional custom-message tags:** `PA:INTERNATIONAL` enables `international_service` (`3–6 min` before departure); `PA:SAFETY` enables `platform_safety` (`<= 45 s` before arrival).
   - **Sequential bilingual playback & station-wide cooldown:** Primary and secondary languages play sequentially using exact clip durations from `manifest.json` + `1.8 s` inter-language pause, with an `18 s` station-wide cooldown shared across blocks via `GlobalRegister` and a `pids.isKeyBlock()` guard against multi-block double playback.

---

## Regeneration & verification

Editable sources live in `resourcepacks/borderlink-announcements/voice-scripts.json`, `PROVENANCE.md`, `assets/borderlink_announce/scripts/pa.js`, and `scripts/announcements/build_pack.py`:

```sh
# Validate committed audio levels, durations, hashes, and JCM presets (run in CI)
python3 scripts/announcements/build_pack.py --check

# Run JCM station PA unit + layout bounds tests (run in CI)
node scripts/announcements/test_pa.js

# Validate reproducible resource-pack ZIP builds (run in CI)
python3 scripts/packs/build_zips.py --check

# Re-synthesise spoken audio after editing voice-scripts.json (requires piper-tts + open models listed in PROVENANCE.md)
python3 scripts/announcements/build_pack.py --piper /path/to/piper --models /path/to/models
```
