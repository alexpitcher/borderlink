# BorderLink national station chimes (optional pack)

Optional resource pack, separate from the BorderLink mod. BorderLink works without it; its own `scan_ack/approved/refused/door_motor` sounds and the welcome policy are unchanged.

| Content | State |
|---|---|
| Seven original country chimes (FR D5-F5-A5 bell, GB G4-D5, DE E5-G5-E5, AT A4-C5-E5, BE F4-A4, IE D5-A4 pluck, LU G4-B4-E5) | **Included**, ~1.0 s, mono Ogg Vorbis 44.1 kHz, RMS -21 dBFS (equal level), peaks -7.6 to -10.6 dBFS |
| Spoken announcements (departure/arrival passport control, platform safety, welcome, international service) | **Not included.** No consented or licensed voice is available to the project. `voice-scripts.json` lists the clip catalogue; nothing is synthesised or imitated. |

The chimes are synthesised from sine partials by `scripts/announcements/build_pack.py` (the editable source). They are original and do not imitate any operator's jingle.

## Use

Enable it in Options → Resource Packs (the BorderLink modpack ships it and enables it by default; otherwise copy the folder into `resourcepacks/`). Sound events: `borderlink_announce:chime.fr|gb|de|at|be|ie|lu`, e.g. `/playsound borderlink_announce:chime.fr master @p`. MTR's announcer/PIDS sound fields take these IDs as well; **Untested:** I have not tried selecting these IDs in an MTR announcer/PIDS sound field or confirmed that MTR 4.0.5 plays an arbitrary resource-pack event there; treat them as static clips playable with `/playsound` (also not auditioned).

## Verified / not verified

- Verified: `python3 scripts/announcements/build_pack.py --check` (JSON valid, files are mono Vorbis, durations 0.6-1.1 s, peaks below -1 dBFS, levels within 1 dB); rebuild is byte-identical on the same ffmpeg.
- **Not verified:** listening in a real Minecraft client; MTR playback; how the chimes sound (they have not been auditioned by a person).

Licence: not chosen (maintainers).
