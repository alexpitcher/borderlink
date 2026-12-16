# BorderLink fleet: original MTR 4 trains

`resourcepacks/borderlink-fleet/` adds original train models for MTR 4.0.5 where the modpack's community packs have nothing (#79, #80): the **Eurostar e320 (British Rail Class 374)**, the **West Midlands Railway Class 196** the **Transport for Wales Class 197** (CAF Civity diesel units) the **Nottingham Express Transit Citadis 302** tram and the **HS2 Class 895** (Hitachi-Alstom). It needs MTR only: no BorderLink jar, no other pack.

## Eurostar e320

| Vehicle id | In MTR's car list | Length | Notes |
|---|---|---|---|
| `borderlink_e320_cab` | Eurostar e320 (Forwards) | 25.76 m | Driving car, cab leading |
| `borderlink_e320_pantograph` | Eurostar e320 (Pantograph) | 24.14 m | Pantograph on the roof; a door at each end |
| `borderlink_e320_trailer` | Eurostar e320 (Trailer) | 24.14 m | One door each side |
| `borderlink_e320_cab_back` | Eurostar e320 (Backwards) | 25.76 m | Driving car, cab trailing |

## Class 196 and Class 197

| Vehicle id | In MTR's car list | Length |
|---|---|---|
| `borderlink_class196_cab`, `borderlink_class197_cab` | ... Class 196/197 (Forwards) | 23.40 m |
| `borderlink_class196_intermediate`, `borderlink_class197_intermediate` | ... (Intermediate) | 22.43 m |
| `borderlink_class196_cab_back`, `borderlink_class197_cab_back` | ... (Backwards) | 23.40 m |

The real units run as 2, 3 or 4 cars: Forwards, any number of Intermediates, Backwards. Doors are bi-parting: two leaves per doorway, each sliding 0.79 m apart. The cab has a protruding gangway frame and door (black on the 196, red on the 197), two windscreens with destination displays, headlight clusters, a coupler, step boards under every door and air-conditioning pods on the roof.

## Nottingham Citadis 302 tram

| Vehicle id | In MTR's car list | Length |
|---|---|---|
| `borderlink_net_citadis_cab` | Nottingham Express Transit Citadis 302 (Forwards) | 6.95 m |
| `borderlink_net_citadis_intermediate` | ... (Intermediate) | 5.74 m |
| `borderlink_net_citadis_centre` | ... (Centre, pantograph) | 4.25 m |
| `borderlink_net_citadis_cab_back` | ... (Backwards) | 6.95 m |

The real tram has five modules, so add five cars: **Forwards, Intermediate, Centre, Intermediate, Backwards**. MTR has no true articulation: each module is its own car, the cab and centre modules ride on their own bogies and the intermediates hang between neighbours. Very tight curves may show small gaps at the joints. The cab has a single-leaf door; the intermediates have bi-parting doors. Side textures are 200 px per metre and the glazing shows a lit interior.

## Use

1. Enable `borderlink-fleet` in **Options → Resource Packs** (the modpack carries it).
2. In a siding's **Edit vehicle** screen, add the cars in order: Forwards, the middle cars, then Backwards. A real e320 is 16 cars, two half-sets of eight (Forwards, Pantograph, Trailers, Backwards); any length works in MTR.

Doors are single-leaf plug doors that move out and then slide toward the nearer end of the car (the cab car's door slides toward the cab), using MTR's `PLUG_FAST` animation. MTR's legacy Class 802 sounds play for running and doors.

## HS2 Class 895

HS2's trains are not built yet, so this is an original model of the Hitachi-Alstom design from its official render. Add seven cars: **Forwards, Pantograph, Intermediate, Intermediate, Intermediate, Pantograph, Backwards** (the car count and lengths are estimates; the real set is about 200 m and 360 km/h). Cab cars are 29 m, the others 27.7 m, 2.8 m wide. Each car has two plug doors per side with the same slide as the other trains.

## How it is made

`python3 scripts/fleet/build.py` builds the whole pack from source; `--check` (run in CI) regenerates it in a temporary folder and compares the result, pixel for pixel, with the committed pack. Design previews: `python3 scripts/fleet/e320.py --preview` and `python3 scripts/fleet/civity.py --preview --cls 196` (or `197`), written to `build/fleet-preview/`.

- **Shape and livery:** GB Trains' indicative Class 374 side drawing (**Drawing: GB Trains, gbtrains.uk, CC BY 4.0**), rasterised at 80 px per metre (`assets-src/fleet/e320/`, see `PROVENANCE.md`). The script measures each car's length, side outline, doors and bogie centres from it, and maps its colours onto the sides.
- **Modelled in the script:** the nose's plan taper and rounded tip, roof, wraparound windscreen, bogies, pantograph, door leaves and the branding decal.
- **Branding:** the circled star and the lowercase "eurostar" wordmark, drawn in Playfair Display SemiBold Italic (OFL; Eurostar's own typeface is proprietary). Eurostar's livery and marks are its trademarks, used at the owner's direction to depict the real train.
- **Class 196 and 197:** GB Trains' Class 196 and 197 side drawings (**Drawing: GB Trains, gbtrains.uk, CC BY 4.0**, `assets-src/fleet/civity/`). Their SVGs are structured, so car extents, each doorway and its two leaves, and every wheel are read from the SVG itself; the livery comes from the 80 px per metre raster. The cab front was checked against photographs of 196005 and 197006 on Wikimedia Commons, used as reference only. The wordmarks ("West Midlands Railway"; "Trafnidiaeth Cymru / Transport for Wales") are set in Barlow, not copied from operator artwork.
- **Tram (`tram.py`):** GB Trains' Citadis 302 drawing (`assets-src/fleet/tram/`), read like the Civity SVGs; the raked nose (with separate head-on and side textures), interiors painted into the glazing, roof fairings, pantograph, trim and decals are modelled, checked against a Wikimedia Commons photo of NET 229 (reference only).
- **HS2 (`hs2.py`):** no drawing exists, so the nose profile was fitted automatically to the silhouette of Hitachi Rail's render (**Design reference: Hitachi Rail render, CC BY 3.0**) and its livery regions (canopy, swoosh, belly, headlight) were traced over it and projected onto the nose (`assets-src/fleet/hs2/`). Body, glazing with lit interiors, doors, bogies and pantographs are modelled.
- **Gangway bellows** are modelled on each car end, sized to meet the next car's across the coupling gap. MTR's own gangway connectors are switched off (`hasGangway` false): in testing they stretched from the leading cab across the track when the train ran in reverse, and OBJ trains cannot define the floors players walk through on anyway.
- Shared geometry, OBJ export, bellows and the preview renderer are in `scripts/fleet/trainlib.py`; each train's generator returns its MTR vehicles and `build.py` writes them into one `mtr_custom_resources.json`.

MTR conventions the export follows, measured from MTR 4.0.5's source and a working community pack: OBJ y has `modelYOffset` 1.0, with the rail head at y = -0.8; the Forwards car has its cab at +z; `door_L` parts are on +x with `doorXMultiplier` 1; `doorZMultiplier` is in sixteenths of a block; the texture uses `flipTextureV` true with standard OBJ texture coordinates.

## Not yet

- No interior: windows are opaque, as in most MTR packs. OBJ models cannot declare floors or doorways in MTR 4, so passengers ride as with other OBJ trains.
- No working headlights or tail lights yet: the lamps are painted and unlit (#196). No number plates.
- The shape comes from an indicative side drawing, so roof and nose curvature are approximate.
