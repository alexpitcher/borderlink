# Placeable station boards

Fourteen wall-mounted boards that show live Minecraft Transit Railway trains and announce them. They are ordinary blocks: no JCM, no resource pack and no
RailwayLink are needed. Without MTR they can still be placed and say that there is no live information. The existing [JCM boards](station-boards.md) stay as they are.

![UK concourse board in game](../evidence/station-board-blocks/board_uk_concourse.png)

| Block | Shows | Size (wide x high) |
|---|---|---|
| UK Concourse Board | four trains with their stops, then further departures | 8 x 3 |
| UK LED Departure Board | station departures | 4 x 2 |
| Paris RER Platform Screen | one platform: next train with its stops, following trains | 4 x 2 |
| Paris Suburban Departure Board | station departures | 4 x 2 |
| Paris Metro LED Sign | one platform, next two trains | 3 x 1 |
| French Departure / Arrival Board | station departures / arrivals | 4 x 2 |
| French Platform Screen | one platform, one train with its stops | 3 x 2 |
| French Departure Totem | station departures | 2 x 4 |
| German Departure / Arrival Board | station departures / arrivals | 4 x 2 |
| German Platform Display, Berlin S-Bahn Display, Berlin U-Bahn LED Sign | one platform | 3 x 1 |

## Use

1. Take a board from the BorderLink tab (also in RailwayLink's tab when that mod is installed) and click a wall. The clicked block becomes the bottom centre; if
   something is in the way the board moves aside, and if it cannot fit it says how much room it needs. It never replaces blocks. Breaking any part removes the
   whole board and drops one item.
2. That is all. The board finds the nearest MTR platform within 160 blocks and that platform's station.
3. Right-click with an empty hand for its settings (players who may build there): which platform a platform board serves, announcements on or off, what may be
   announced (next train, train at the platform, delays, cancellations, no departures), volume, and how often an empty platform is announced.

## What it shows

- Times are MTR's own. "On time", "delayed" and "at the platform" are only claimed for a train MTR reports as running live; others show the timetable time.
- Stops are the remaining stops of that train's route after this platform. If a circular route calls at the platform several times, only the stops that are certain are
  listed. No operator, origin or number is shown that MTR does not supply.
- A departure cancelled in BorderLink stays listed as cancelled until its record expires, even when MTR no longer lists it.
- With RailwayLink installed, a departure it **confirms** as held stays listed as delayed, with its platform and timetable time and no expected time, because nobody knows it. Once
  released, MTR's live prediction takes over with the real delay. One it confirms as cancelled stays listed as cancelled. RailwayLink confirms when the train should have left
  its depot; between an operator's request and that moment it takes the train out of MTR's predictions and the boards show nothing for it.
  RailwayLink decides, the boards only listen. What they remember is not saved: after a server restart a train that is still held is missing until it is released.
- Long names are shortened to fit; long lists turn pages instead of getting smaller.

- Each country's boards use the freely licensed typeface closest to the real one, because the operators' own are not free to ship: Inter (UK), Nunito Sans (SNCF), Hind (Paris),
  Fira Sans (Germany). Sources and licences: `assets-src/fonts/README.md`.

## Announcements

Spoken in the board's language (English, French or German) from the board itself, heard within about 40 blocks, on the *Voice/Speech* volume slider. The same sentence appears as a
caption. Examples: "The next train to arrive at platform 4 will be the 14:36 service to Lyon." / "There are currently no departures from platform 5."
Boards of one station share a memory, so they do not repeat or talk over each other in one language.

Speech is joined from recordings. Platforms may be 0 to 40, a letter, or both ("4B"); for any other name only the chime and the caption are given. A destination
is spoken when its name is recorded, otherwise the sentence ends with the time and the caption has the name. To add names, edit `scripts/announcements/boards.json` and run
`scripts/announcements/build_boards.py`; a resource pack may also supply `assets/borderlink/sounds/pa/<en|fr|de>/place_<name>.ogg` (22050 Hz mono Ogg Vorbis).

## For developers

`core/board` holds the rules, painter and announcement logic without game types. Each board is painted into one picture, on one texture with mipmaps, on one
quad: there are no stacked layers to flicker and it shrinks cleanly at a distance. Painting is off the render thread, the texture is allocated once per board, uploaded only when the
picture changed, and released ten seconds after the board was last in view. All boards near each other share one MTR request every two seconds.

    ./gradlew test --tests '*core.board*'          # paints every board to build/station-boards/
    python3 scripts/author/station_boards.py       # blockstates, icons, loot, names from those pictures
    ./gradlew runClient -Pboards -PrailwaylinkJar=/path/to/railwaylink-<version>.jar   # also holds, releases and cancels real departures
    ./gradlew runClient -Pboards                   # real client, real MTR trains, screenshots in run/screenshots/board_*.png

RailwayLink is read through its published service events (API version 1, JSON schema 1), without naming its classes: `compat/RailwayLinkEvents`. An event names one departure by
dimension, siding and departure number. MTR's own arrivals answer does not include the siding, and two sidings can share a number, so the departure's platforms and times are read
once from that siding's timetable in MTR (`MtrTimetable.calls`) instead of being matched by likeness. The result is a small cache that expires by itself
(`core/board/ConfirmedServices`): at most 256 departures, a hold for an hour, a cancellation as long as BorderLink's own.
