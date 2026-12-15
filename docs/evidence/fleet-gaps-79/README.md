# #79 fleet gaps: second source search (15 Dec 2026)

#79 listed rolling stock with no matching MTR 4 pack: ICE 3neo/Velaro, CR400, Eurostar e320, HS2-style, Class 196/197 and
Citadis/Avenio. I searched again on Modrinth: project search for each type and maker, then read each candidate's vehicle
list from its `mtr_custom_resources.json`.

| Gap | Result | Source |
|---|---|---|
| **CR400** | **Pinned:** CR400AF and CR400BF, both in two versions, plus CR450AF/BF, CR300AF/BF and CR200J | [[MTR4] China High-speed Railway Trains (Pack 1)](https://modrinth.com/project/mtr4china-high-speed-railway-trains-1) 1.1, MIT, 80 vehicles |
| CRH3C (held for a licence decision) | **Pinned, with an MIT licence:** CRH3A/C plus CRH1, CRH2, CRH5 and CRH380 | [[MTR4] China High-speed Railway Trains (Pack 2)](https://modrinth.com/project/mtr4-china-high-speed-railway-trains-pack-2) 1.1, MIT, 44 vehicles. The all-rights-reserved CRH3C pack is no longer needed. |
| ICE 3 / Velaro | **Already in the pack:** the pinned DB Train Pack has an "ICE 3" (Velaro family). There is no ICE 3neo (BR 408) model in any MTR 4 pack I found. The DB Fahrzeuge Pack (BR 101/143/194/401/442/448/481/628/649, IC1, Dosto) has none either. | `mtrnte-db-train-pack` (pinned since #158) |
| Eurostar e320 | Still a gap. Only the 345 reskin exists (already pinned). | none found |
| HS2-style | Still a gap | none found |
| Class 196/197 (Civity) | Still a gap | none found |
| Citadis / Avenio trams | Still a gap. Tram packs found: World Tram Pack (pinned; Skoda, Stadler, Bombardier, PESA, Tatra and Russian trams), CAF Urbos 3, Retro Tram Pack, Tram Wien and a Siemens LRV pack. None is a Citadis or an Avenio. | none found |

Both China packs are recolours. Per their descriptions, they are based on Soodari's and dewon2301's models on Modrinth, and published
under MIT with that attribution. The launcher downloads them from Modrinth by pinned hash, and nothing is copied into this repository.

## In-game check on the Core jump box
Test environment: Forge 1.20.1-47.4.28 client and MTR 4.0.5, with both packs enabled. Pack 1 declares `pack_format` 22, so it
is listed in `incompatibleResourcePacks`, as `build_mrpack.py` already does for mismatched formats.

- **Vehicles:** MTR's client vehicle registry contained every one of the 124 vehicle ids the two packs declare: 0 missing, 502 train
  vehicles in total.
- **Running service:** the test built track through MTR's own `update_data`: a 110-block siding, a link and a 110-block
  platform. MTR then created the siding and platform. The test added a route, a depot and a four-car CR400AF consist on the siding,
  then ran MTR's `generate_by_depot_ids` and `instant_deploy_by_depot_ids`. One train was generated. `cr400af_on_track.png` shows it
  on the siding.

Not checked: the train running to the platform. A second run, meant to take cab-end views, hung at the screenshot step while
another client was using Core's display. That run's registry results matched the first. Each vehicle was not checked individually.
