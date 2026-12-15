# BorderLink fleet: original MTR 4 trains

`resourcepacks/borderlink-fleet/` adds original train models for MTR 4.0.5 where the modpack's community packs have nothing (#79, #80). The first is the **Eurostar e320 (British Rail Class 374)**. It needs MTR only: no BorderLink jar, no other pack.

| Vehicle id | In MTR's car list | Length | Notes |
|---|---|---|---|
| `borderlink_e320_cab` | Eurostar e320 (Forwards) | 25.76 m | Driving car, cab leading |
| `borderlink_e320_pantograph` | Eurostar e320 (Pantograph) | 24.14 m | Pantograph on the roof; a door at each end |
| `borderlink_e320_trailer` | Eurostar e320 (Trailer) | 24.14 m | One door each side |
| `borderlink_e320_cab_back` | Eurostar e320 (Backwards) | 25.76 m | Driving car, cab trailing |

## Use

1. Enable `borderlink-fleet` in **Options → Resource Packs** (the modpack carries it).
2. In a siding's **Edit vehicle** screen, add the cars in order: Forwards, Pantograph, Trailers, then Backwards. A real e320 is 16 cars, two half-sets of eight; any length works in MTR.

Doors are single-leaf plug doors that move out and then slide toward the nearer end of the car (the cab car's door slides toward the cab), using MTR's `PLUG_FAST` animation. MTR's legacy Class 802 sounds play for running and doors.

## How it is made

`python3 scripts/fleet/e320.py` builds the pack from source. `--preview` renders review images to `build/fleet-preview/`, and `--check` (run in CI) regenerates in a temporary folder and compares the result with the committed pack.

- **Shape and livery:** GB Trains' indicative Class 374 side drawing (**Drawing: GB Trains, gbtrains.uk, CC BY 4.0**), rasterised at 80 px per metre (`assets-src/fleet/e320/`, see `PROVENANCE.md`). The script measures each car's length, side outline, doors and bogie centres from it, and maps its colours onto the sides.
- **Modelled in the script:** the nose's plan taper and rounded tip, roof, wraparound windscreen, bogies, pantograph, door leaves and the branding decal.
- **Branding:** the circled star and the lowercase "eurostar" wordmark, drawn in Playfair Display SemiBold Italic (OFL; Eurostar's own typeface is proprietary). Eurostar's livery and marks are its trademarks, used at the owner's direction to depict the real train.
- Shared geometry, OBJ export and the preview renderer are in `scripts/fleet/trainlib.py`, ready for the next trains.

MTR conventions the export follows, measured from MTR 4.0.5's source and a working community pack: OBJ y has `modelYOffset` 1.0, with the rail head at y = -0.8; the Forwards car has its cab at +z; `door_L` parts are on +x with `doorXMultiplier` 1; `doorZMultiplier` is in sixteenths of a block; the texture uses `flipTextureV` true with standard OBJ texture coordinates.

## Not yet

- No interior: windows are opaque, as in most MTR packs. OBJ models cannot declare floors or doorways in MTR 4, so passengers ride as with other OBJ trains.
- No headlights, tail lights or number plates.
- The shape comes from an indicative side drawing, so roof and nose curvature are approximate.
