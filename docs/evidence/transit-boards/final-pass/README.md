# Final functional pass (15 December 2026)

Real client, Forge 1.20.1, MTR 4.0.5, JCM 2.3.0, Mesa llvmpipe, 1280x720, shaders off. `./gradlew runClient -Ptransit -Pjcm -Pquick -Pfull` (the existing test railway). The harness writes the block data in code; JCM's own preset picker was not clicked by a person.

| File | What it shows |
|---|---|
| `c_london_terminating_gbr_3m.png` | London arrivals, GBR theme: **"Terminates here"** rows and **"At platform"** (live MTR data). |
| `c_berlin_terminating_deu_3m.png` | Berlin arrivals, DEU theme: live row; no terminating arrival was flagged by MTR there, so "Endet hier" was **not** seen live. |
| `c_paris_arrivals_fra_3m.png`, `_4m.png`, `paris-arrivals-from-towards-phases.png` | Paris arrivals (FRA), 1A: the wide column alternating origin and destination every 4 s (shots 5 s apart land in different phases). |
| `c_paris_arrivals_fra_3m_towards_phase_previous_run.png` | The destination phase (earlier identical run). |
| `c_paris_departures_fra_3m.png` | Departures board, unchanged behaviour. |
| `p_concourse_arrivals_fra_3m.png`, `p_concourse_departures_fra_3m.png` | The **projector** (136x76) with the new concourse presets: wide layout. |
| `p_platform_arrivals_fra_3m.png` | The projector with the ordinary arrivals preset: small platform layout. |

Not seen: a delayed row on a board, Berlin "Endet hier", portrait layout (no tall stock block), shaders.
