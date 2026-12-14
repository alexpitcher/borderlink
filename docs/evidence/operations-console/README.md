# Border Operations Console: integrated client run

These PNGs are unedited Minecraft framebuffer captures, not design renders. Reproduce with
`./gradlew runClient -Pconsole` on a **fresh** `bl_console` save as described in the [testing guide](../../guides/testing.md).
The run used Java 17, Forge 1.20.1-47.4.28 and Mesa software rendering on Windows Server. No shader pack was loaded.

| Capture | What happened |
|---|---|
| [Setup](console_01b_settings.png) | An installed desk detected the Aurelia arrivals checkpoint. The script changed the left display through the menu, verified the saved selection on the server, and restored it. |
| [Seated incident](console_03_alarm.png) | A synthetic passenger presented someone else's issued passport to the real Gate 05 reader. The live register, six-lane diagram, incident display and ACK lamp reacted to the same refusal. |
| [Focus](console_05_focus.png) | The script aimed at the angled right surface and entered cursor mode without dismounting. The surrounding world and adjacent screen remain visible. |
| [Closed](console_09_closed.png) | After operating mute and ACK on the desk, the script clicked Close and confirmed on the right display. The server checked that Gate 05 was closed. |
| [Maintenance](console_11_maintenance.png) | The script reopened Gate 05, confirmed the change to maintenance, and verified both BMS states. |
| [Safe reset](console_12_reset_confirm.png) | After reopening, the script requested and confirmed safe reset, checked the audit entry, left focus and dismounted. |

The harness supplies aim and pointer coordinates, not mouse hardware events. It drives the same hit tests, packets
and services as the console. This is not a second-client, human ergonomics or shader test. The host could not open an
OpenAL device, so audible feedback was not verified. The scene uses fictional data only.
