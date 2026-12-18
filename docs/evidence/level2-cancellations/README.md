# Stage 3 evidence: cancellations from the dashboard to the passenger displays

Real Minecraft client (Forge 47.4.28, MTR 4.0.5, JCM 2.3.0, software GL via Xvfb, 1280x720, GUI scale 2), driven by the dev harness
`-Ptransit -Pjcm -Pcancelflow` (`TransitShowcase.cancelFlow`). The harness opens the real Railway Services screen through the dashboard button, filters,
confirms the dialogue, cancels two real MTR services at Paris Nord platform 1, reinstates one, waits for MTR to drop the other (it departed), then
reinstates that too. Result: `CANCELFLOW finished; fails=0` (see `cancelflow-log-excerpt.txt`).

Command: `LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=4.3 MESA_GLSL_VERSION_OVERRIDE=430 xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Ptransit -Pjcm -Pcancelflow`

| File | What it shows |
|---|---|
| `cx_ui_0_dashboard.png` | Dashboard with the Railway Services button |
| `cx_ui_1_list.png`, `cx_ui_2_filter.png` | Service list and station filter |
| `cx_ui_3_dialogue.png` | Confirmation dialogue ("the MTR train is NOT stopped") |
| `cx_ui_4_cancelled_and_recent.png` | Two cancelled rows, acknowledgement, Recent changes |
| `cx_ui_5_reinstated_2.png` | One reinstated |
| `cx_ui_6_after_departure.png`, `cx_ui_7_all_changes.png` | After MTR dropped the cancelled service (shown as a held ghost row); all reinstated |
| `boards-N_*.png` | Six boards (FR dep/arr, DE dep/arr, GB dep, RU dep) x four pages at each stage 0-4 |

Observed: all boards update from the dashboard action with no manual step; scheduled times do not change; Cancelled/Supprimé/Fällt aus/Отменён
appear per theme (small, wide and RZD layouts); the departed cancelled service stays listed for the hold; reinstating restores live statuses.

## Not verified
Dedicated server and multi-client; other GUI scales and shaders; native review of de/fr/ru/at/nl wording; a live "Delayed" row after cancellation;
multiple sidings, real-time depot, chunk reload. The dev world is reused between runs (not deleted), so earlier records and audit entries were allowed to expire.
This cancels passenger information only. It never stops or changes the MTR train.
