# British railway and station coverage (#85, 15 December 2026)

This is the asset-by-asset record for #85. For each category it names the item that covers it, with its registry or object ID and where it comes from. A generic bench or gate from another country's pack does not count as British coverage (owner decision, 14 December 2026).

## How the audit was done

Every block and item registry name and English name was read from the pinned jars of the modpack's railway mods. That covers MTR 4.0.5, JCM 2.3.0, London Underground Addon 2.2.4, British Transport Addon (BTA) 1.0.0-beta.3, MSD 1.4.5, metro_deco 1.2.2, MTR France 2.0.1, Renfe 4.0.2, Russian Metro 2.0.0, Tianjin Metro 1.1.2, UMD 0.8.0 and Saros Road Signs 4.17. The ~1,380 BTA blocks that #169 registers were included from that PR's recipe. The result was 2,882 IDs, which were searched by category. BorderLink's own MTR objects come from `resourcepacks/borderlink-railway`.

Three British items had no equivalent in any pinned mod. This change builds them: a platform canopy with a fretted valance, a British platform bench and a station help point. The pinned mods do have generic benches (`metro_deco:modern_bench`, `tjmetro:bench`) and help lines (`jsblock:helpline_*`, Hong Kong MTR style), but none of them are British.

### Status key

| Status | Meaning |
|---|---|
| **main** | Available on `main` today. |
| **this PR** | Added by this change. |
| **#169** | Needs open PR #169, which registers BTA's blocks that have blockstates but no block. |
| **#173** | Needs open PR #173 (British fare line). |
| **#171 / #175** | BorderLink's own packs are off by default on `main`, so `borderlink-railway` must be turned on in Options → Resource Packs. #171 and #175 turn them on by default. |

## Coverage by category

| Category | British item | ID | Source | Status |
|---|---|---|---|---|
| **Catenary** (surface) | Overhead line mast with cantilever | `borderlink_ohle_mast` (MTR object) | borderlink-railway (#118) | main, #171 / #175 |
| | Contact and messenger wire, 8 and 16 blocks | `borderlink_ohle_span_8`, `borderlink_ohle_span_16` | borderlink-railway (#118) | main, #171 / #175 |
| **Catenary** (tube) | Tunnel wires, tube tunnel blocks | `londonunderground:tunnel_wires`, `londonunderground:tunnel_a2_nowires`, … | London Underground Addon | main |
| | "Danger overhead wires" lineside plate | `jta:black_danger_overhead_wires` (+ rusty, steel, wall) | BTA via BorderLink | #169 |
| **Shelters and canopies** | Platform canopy with valance, 4-block section | `borderlink_platform_canopy` (MTR object) | borderlink-railway | **this PR**, #171 / #175 |
| | Bus shelters, left/right, long, with advert | `jta:black_bus_shelter_left_long_red`, `jta:gray_bus_shelter_right_with_advert`, … | BTA via BorderLink | #169 |
| | Underground entrance roof | `jta:underground_entrance_roof` | BTA via BorderLink | #169 |
| **Track and platform edge** | Track | MTR rail, `default_3d` style (flat-bottom rail on concrete sleepers) | MTR | main |
| | UK platform edge, yellow line and white edge | `mtr:platform_uk_1` | MTR | main |
| | British Rail platform, platform end | `jta:british_rail_platform`, `jta:british_rail_platform_alt`, `jta:british_platform_end`, `britishdeco:british_platform` | BTA | main (`_alt` blockstate completed by #169) |
| | LU platform, island, mind-the-gap | `londonunderground:platform_tfl_1`, `londonunderground:platform_tfl_island`, `londonunderground:platform_tfl_gap` | London Underground Addon | main |
| **Signal signs** | AWS magnet | `jta:aws` | BTA | main |
| | Car-stop boards: 2, 3, 4, 5, 6, 6/7, 6/8, 9/12, S, sleeper, NSE 4 | `jta:black_4_car_stop`, `jta:rusty_9_12_car_stop`, … | BTA via BorderLink | #169 |
| | Permissible speed 30/40/50 | `jta:black_permissible_speed_30`, … | BTA via BorderLink | #169 |
| | Level crossing | `jta:black_level_crossing` | BTA via BorderLink | #169 |
| | Tube tunnel signal | `londonunderground:tunnel_a2_signal`, `londonunderground:tunnel_block_2_signal` | London Underground Addon | main |
| **Platform furniture** | Platform bench, two seats, perforated steel | `borderlink_platform_bench` (MTR object) | borderlink-railway | **this PR**, #171 / #175 |
| | Station help point (information and emergency) | `borderlink_help_point` (MTR object) | borderlink-railway | **this PR**, #171 / #175 |
| | British bins | `jta:british_trash_bin`, `jta:british_trash_bin_alt` | BTA | main |
| | Planters, more bins | `jta:british_planter`, `jta:british_planter_end`, `jta:blue_trash_bin`, `jta:manchester_trash_bin` | BTA via BorderLink | #169 |
| | LU and BTP posters | `jta:poster_mindtheclosingdoors`, `jta:poster_left_bag_unattended`, … | BTA | main |
| | CCTV signs | `jta:black_cctv_in_operation`, `jta:black_24_hour_cctv_in_operation` | BTA via BorderLink | #169 |
| | Ticket gates, validators, ticket machines | Underground and National Rail styles | BorderLink (#152) | #173 |
| **Clocks** | National Rail platform clocks | `jta:national_rail_3_clock`, `jta:national_rail_10_clock` (+ `_white`) | BTA | main |
| | Network SouthEast roof clocks | `jta:blue_nse_roof_clock`, `jta:red_nse_roof_clock`, `jta:steel_nse_roof_clock`, `jta:yellow_nse_roof_clock` | BTA | main |
| | Metrolink clock | `jta:metrolink_3_clock` | BTA | main |
| | Underground clock | `londonunderground:clock` | London Underground Addon | main |
| | Station clock and pole | `mtr:clock`, `mtr:clock_pole` | MTR | main |
| **Sector markers** | Hanging platform sector signs A–F | `borderlink_sector_a` … `borderlink_sector_f` (MTR objects) | borderlink-railway (#118) | main, #171 / #175 |
| | Car-stop boards (train-length stopping points) | see Signal signs | BTA via BorderLink | #169 |
| **Wayfinding** | Underground, Elizabeth line, Overground, DLR and Metropolitan roundels (1x1, 2x2) | `londonunderground:block_roundel_1`, `londonunderground:block_roundel_2_big`, … | London Underground Addon | main |
| | Pole roundels | `londonunderground:roundel_pole`, `_dlr`, `_liz`, `_overground` | London Underground Addon | main |
| | Station name panels | `londonunderground:block_roundel_station`, `_type_b`, `_type_c`, `_top` | London Underground Addon | main |
| | Platform roundels with "way out" (Underground, Overground, Elizabeth, DLR, trams, buses, …) | `jta:roundel.generated.underground.underground_roundel_platform_way_out_left`, … | BTA | main |
| | Exit sign, platform direction signs | `londonunderground:exit_sign`, `londonunderground:platform_sign_northbound_charingcross` | London Underground Addon | main |
| | British Rail and Merseyrail station signs | `jta:uk_british_rail_sign_simple`, `jta:merseyrail_sign` | BTA | main |

**No known British gaps remain open** in these categories once #169, #171 or #175, and #173 merge. Without #169, the car-stop and speed boards, bus shelters, planters and CCTV signs are absent. Those are BTA blockstates that BTA beta.3 never registers.

## The three new objects

They are MTR 4.0.5 Decoration Objects, generated by `scripts/railway_objects/build_pack.py` like the overhead line and sector signs. The guide is [railway-equipment.md](../../guides/railway-equipment.md). They have no Java, no new block IDs and no block-atlas use. Each object brings its own 128x128 texture, and save data stores only the object ID in MTR's Decoration Object block. Existing objects keep their IDs. Their textures gained four new colour cells but are otherwise unchanged.

| Design preview (offline, `--preview`) | |
|---|---|
| ![platform preview](preview_platform.png) | ![bench and help point](preview_close.png) |

## Verified in a real client on the Core jump box

Test setup: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Mesa llvmpipe, a fresh flat world, and the `borderlink-railway` folder pack enabled in `options.txt`. The run used `./gradlew runClient -Prailway` (`src/gametest/.../dev/RailwayShowcase.java`). It builds a raised platform with MTR's UK platform edge, a real MTR track (`update_data`), five canopy sections, two benches and a help point. All of them are placed as `mtrsteamloco:eye_candy`, MTR 4.0.5's Decoration Object block. The run then asks MTR's `CustomResourceLoader` for each object by ID ([log extract](core_client_log.txt)):

```
[MinecraftTransitRailway/]: Loaded 13 objects
[Railway] object borderlink_platform_canopy loaded by MTR: name='British platform canopy with valance, 4 blocks'
[Railway] object borderlink_platform_bench loaded by MTR: name='British platform bench, 2 seats'
[Railway] object borderlink_help_point loaded by MTR: name='Station help point'
```

(13 = the pack's 12 objects + MTR's one built-in object.)

| Overview | Along the platform |
|---|---|
| ![overview](core_overview.png) | ![along](core_along_platform.png) |
| **From the track** | **Bench and help point** |
| ![track side](core_track_side.png) | ![furniture](core_furniture.png) |

![under the canopy](core_canopy_underside.png)

The first client run found two faults, which are fixed in this change:

- The valance stood above the sloped roof at the platform edge. The valance height is now derived from the roof pitch.
- The help point stood against a column.

### Not checked

- A train under the canopy (MTR vehicle clearance), and a train under the wire.
- The packaged ZIP in a Prism instance of the rebuilt mrpack. Only the folder pack was tested, but `build_zips.py --check` and `build_mrpack.py --check` both pass.
- Shaders, and a dedicated server. MTR objects are client-side rendering. The server stores only the block entity's object ID.
- Every #169 and #173 item listed above. They were checked in those PRs, not here.
