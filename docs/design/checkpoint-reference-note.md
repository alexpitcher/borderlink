# Checkpoint design references (issue #9, final design pass)

## How this was researched — and what could not be
The sandbox has web **search** (text results) but **no image browsing**: the manufacturer and government hosts (idemia.com, gov.uk, …) are blocked by the session's network policy and no tool here can view photographs. So **no photograph or product image was inspected**. The notes below come from search-result text and page summaries only; where a design principle is my own judgement (not something a source states) it is labelled **[judgement]**. Nothing here copies proprietary artwork, logos or textures, and no reference image is bundled.

## Sources consulted (text only)
- IDEMIA BORDERGUARD™ Lane (previously TraveLane ABC, Essential/Advanced/Premium variants), brochures: <https://www.idemia.com/wp-content/uploads/2025/10/borderguard-lane-brochure-102025.pdf>, <https://idemia.com/travelane>
- IDEMIA MFACE walk-through face capture (desktop / standalone / OEM kit): <https://na.idemia.com/wp-content/uploads/2024/09/MFace-Pro_Brochure_2024-04.pdf>
- Vision-Box ABC eGate ("one-step or two-step workflows, mantrap or single door"; "Intuitive Ergonomic Slim" i-match in a 2012 ICAO deck): <https://www.icao.int:443/Meetings/mrtd-brazil2012/Documents/VisionBox_Session-3.pdf>, <https://aeroexpo.online/prod/vision-box/product-172289-6618.html>
- Gunnebo ImmSec / ImmSec S (dual-gate interlock, 10 mm frameless toughened glass, slim footprint, readers for MRTD/RFID passports, overhead cameras on the HS model): <https://www.gunneboentrancecontrol.com/en_in/products/gates/airport-gates/immsec-hs/>, <https://www.gunneboentrancecontrol.com/wp-content/uploads/2024/01/Gunnebo-ImmSec-S-Master.pdf>
- dormakaba Automated Customs Control / Argus Air Interlock (sensor barrier, document reader outside, biometric device inside): <https://int.dormakaba.com/ca-en/offering/products/entrance-systems/speed-gates/automated-customs-control--ka_500100>
- UK Border Force ePassport gates and PARAFE at Paris Gare du Nord / St Pancras (usage, process; no design detail): <https://www.gov.uk/government/news/first-uk-epassport-gates-opened-in-paris>, <https://www.eurostar.com/uk-en/travel-info/your-trip/entry-exit-system>, <https://www.immigration.interieur.gouv.fr/en/limmigration-en-france/circulation-aux-frontieres/fast-track-crossing-at-external-borders-parafe>
- Heathrow ePassport gates: <https://www.gov.uk/government/news/new-egates-at-heathrow-airport-signal-future-of-expedited-travel> (only the search snippet was available; no manufacturer or lane-indicator details were found).

## MTR itself as a reference (owner clarification, read after the first version of this note)
Inspected locally in the dev dependency `mtr-4.0.5.jar` (models only, nothing copied or bundled): `pids_4_top` is a flat full-block panel 16 wide × 16 tall × **1.1 deep**; `railway_sign_middle` is 16 × 12 × **2 deep** and the `railway_sign_N` family tiles panels across **several blocks**; the `route_sign_*` and `pids_*` pieces are slabs on thin poles. So MTR's contemporary displays are very thin, wide, and sized by the block grid rather than by a monitor shell. Consequence for BorderLink: the overhead sign is now **32 × 11.6 units (two blocks wide), 1.8 deep**, matching MTR's flat-slab depth and its multi-block signage scale; the reader/kiosk heads are 2 deep. I did not view MTR in-game screenshots (no image access).

Comparison recorded (screens): MTR's own displays are minimal — one large pictogram or word per face. The reader and kiosk screens now follow the same restraint: one dominant pictogram, one large instruction at a time, small header. No MTR asset, texture or code is used; MTR stays an optional integration.

## What the text sources say
- Gates are **glass and slim**: frameless toughened glazing, "slim and ergonomic", single or multi-lane, interlock/mantrap or single door.
- The **document check and the biometric check are separate stations** (reader outside, camera inside, or a combined one-step lane); the camera is mounted **overhead/high** on the gate or interlock, not in the passenger's way.
- Product naming and marketing stress **flow**: lanes you can read at a glance, walk-through capture, "no moving parts" on the capture unit.
- Nothing retrievable described overhead lane indicators, display inclination or thickness.

## Design principles taken for BorderLink  **[judgement, consistent with the above]**
1. **One restrained material family**: dark graphite + brushed steel + clear glass; colour only where it carries meaning (status, one national hairline). → reader, kiosk, gate housings, partition.
2. **Slim, tablet-like displays** on a short stem, narrow bezel, camera in the bezel; the interaction surface (document pad) is a **flush** dark plane in the pedestal top, not a raised box. → reader and kiosk remodel.
3. **Lane status is read from far away**: a wide flat overhead panel, a bold symbol *and* one large word (never colour alone), language alternation instead of several tiny translations. → overhead sign two blocks wide (32 × 11.6 units), Barlow SemiBold.
4. **Few, quiet details**: no vents, screws, labels or ornamental panel lines on the visible faces; seams as hairlines. → texture clean-ups.
5. **Pedestrian scale**: the pedestal column is about a 6-unit-wide, 14-unit-high pillar so the reader sits at hand height with an angled display; the flagstaff reaches nearly two blocks so cloth is above head height.

## Limits
These principles are a defensible reading of text descriptions, not a comparison against photographs. A reviewer with image access should check silhouettes against the products above before treating the look as final.
