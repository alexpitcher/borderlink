# Station adverts (optional, Tianjin Metro PIDS)

`resourcepacks/borderlink-station-ads/` adds six original station adverts to the **Passenger Information Display System (Tianjin)**
from the pinned Tianjin Metro addon (1.1.2, in the modpack with its Filters dependency). It uses the addon's own advertisement format
([upstream guide](https://github.com/ZiYueCommentary/Tianjin-Metro/wiki/Create-advertisements)): no new block, no Java, no change to the addon.

| Category | Adverts |
|---|---|
| **Travel information** (navy) | Passport ready?; Renew in minutes (self-service kiosks); Keep your luggage with you |
| **Aurelia and Borealis** (green) | Aurelia old town; Northbound Coffee (a fictional brand); Night trains to Borealis |

Aurelia and Borealis are BorderLink's fictional example countries. Nothing advertises a real business or place.

## Use

1. Enable `borderlink-station-ads` in Options → Resource Packs (the BorderLink modpack carries it and enables it by default). Tianjin Metro reads `assets/tjmetro/pids_tianjin_ads.json` from **every** resource pack and merges the categories,
   so the addon's own category stays available.
2. Place a **Passenger Information Display System (Tianjin)**, open it, and tick *Travel information* and/or *Aurelia and Borealis*.
3. Each advert shows its poster with a scrolling caption; when the caption has scrolled past, the next advert in the category appears.
   The addon advances the scroll while the board is being drawn, so a board nobody is looking at does not rotate.

## Design and source

`python3 scripts/station_ads/build_pack.py` draws every poster (512x281, the addon's 1.82 ratio) with Pillow and the repository's
Barlow font; `--check` regenerates and compares (CI), `--preview` writes a contact sheet. The poster carries only a large headline and a
brand strip: on a placed PIDS the image is about half a block across, so small print is unreadable and the caption carries the detail
(found on the Core client, then changed).

![posters](../evidence/station-ads/preview.png)

## Verified on the Core jump box (14 December 2026)

Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Tianjin Metro 1.1.2 and Filters 1.1.0 (the modpack's pinned jars, added to a disposable dev
client with `fg.deobf`), fresh world, pack enabled. The addon logged three categories (its own and ours, three adverts each). Two PIDS
were placed and set to one of our categories each; both show our posters with the scrolling captions, and the city board rotated through
all three of its adverts.

![rotation](../evidence/station-ads/core_tianjin_rotation.png)

Not checked: shaders, multiplayer distribution, the PIDS configuration screen itself (categories were set by a test fixture through the
block entity's own `setData`), French/German captions (English only).
