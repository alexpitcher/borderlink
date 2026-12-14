# Security alarm equipment: real-client evidence (#65, PR #77)

Captured from a real Forge 1.20.1 client (Windows, RTX 5080, vanilla rendering, **shaders off**) on the merged tree of PR #77,
driven by the dev-only `SecurityShowcase` (`./gradlew runClient -Psecurity`). The scene is the current staffed booth
(`LEGACY` entry layout, officer at the desk) with a ceiling over the approach carrying four lights, a sounder and a combined beacon
bound to the booth's lane, plus one **unbound** light for contrast. A revoked passport is presented at the desk.

| File | Shows |
|---|---|
| `01_idle_ceiling_lights_white` | Idle: bound lights white, unbound light white, sounder and beacon dark |
| `02_idle_light_closeup` | Idle close-up of the ceiling light, sounder and beacon |
| `04_sounder_closeup` | The sounder |
| `05b_device_screen` | The device screen opened by right-clicking a light (bind to a lane or checkpoint, Test / Silence / Reset / Unbind) |
| `06`, `07` | Alarm, bright and dim phase: the four bound lights red, the unbound one stays white, the booth sign shows the refusal |
| `08`, `09` | Light close-ups, bright and dim phase |
| `10b_alarm_beacon_bright` | The combined beacon red |
| `11_alarm_gate_led_on` | The gate pillar LEDs red |
| `13_after_alarm_white_again` | Alarm over: everything back to idle |

## What was and was not verified

Verified here: the three devices render and are emissive, red/white state follows the server incident, the unbound light is unaffected,
the device screen opens and lists lanes and checkpoints, the gate LED goes red, state clears by itself.

**Not verified** (do not read this folder as proof of these): the audio heard by ear (the sound file was only analysed), the
alarm with shaders on, multiplayer from a second client, a video with audio, the blacklist panel as a screenshot, and
persistence across a real restart (covered by unit round trips only). For capture only the showcase lengthens the alarm to 30 s so every angle can be photographed.
