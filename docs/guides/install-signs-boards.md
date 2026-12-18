# Installing and placing BorderLink signs, boards, totems and chimes

Everything here is an optional **client resource pack**. None of it needs the BorderLink mod, and a placed sign or totem does not create a crossing.
Needs: Minecraft 1.20.1, Forge 47.4.x, **MTR 4.0.5**; boards also need **JCM 2.3.0** with *scripting* enabled in JCM's config.

## 1. Get the packs

```sh
python3 scripts/packs/build_zips.py          # -> build/resourcepacks/*.zip and SHA256SUMS
python3 scripts/packs/build_zips.py --check  # validates all packs, proves the build is reproducible
```

| Zip | What it adds |
|---|---|
| `borderlink-mtr-signs-0.1.0.zip` | 560 border / passport / platform sign entries (incl. compact and square pictogram cells) for MTR's sign block |
| `borderlink-pids-0.1.0.zip` | 36 JCM PIDS presets: departures, arrivals and "concourse" versions, 9 national themes each |
| `borderlink-sign-objects-0.1.0.zip` | 666 static wayfinding signs (suspended 6/8/10, wall panels, vertical blades, modular rows/tiles, 8 countries), MTR decoration objects |
| `borderlink-totems-0.1.0.zip` | 18 three-block entrance totems (welcome and border, 9 countries incl. the historical Soviet Union), MTR decoration objects |
| `borderlink-announcements-0.1.0.zip` | 7 national chimes (no spoken announcements) |

Last checked: `build_zips.py --check` validates all eight repository packs and the build is byte-reproducible. The other four (`menu`, `railway`, `station-ads`, `bta-fixes`) are unrelated to this guide.

## 2. Install

- **Each player (client):** copy the zips into `.minecraft/resourcepacks/` (or the launcher instance's `resourcepacks/`), open *Options → Resource Packs*, enable them and put them **above MTR's own pack**. The BorderLink modpack already contains them.
- **Server:** a dedicated server does not load resource packs; the signs, boards, totems and chimes are drawn on each client. To make every player use them, host the zip at an HTTPS URL you control and set `resource-pack=<url>` and `resource-pack-sha1=<sha1 of that zip>` in `server.properties` (one pack per URL; merge them into one zip if you want to force several). No server mod is needed for any of these four packs; MTR and JCM must be on the server and the clients.

## 3. Place them in-game

**Border signs** (`borderlink-mtr-signs`)
1. Take an MTR **railway sign** block from MTR's creative tab (e.g. *Railway Sign 6 (even)*) and place it.
2. Hold MTR's **brush** and right-click the front of the board: the sign screen opens; the BorderLink signs are in the list with their icons (search "borderlink" or page through).
3. Click a slot, pick a sign. Pick `_fr`, `_uk`, `_de`, `_ru` for the language order and `_flipped` at the **right-hand end** of a board (it needs empty slots to its left). Use a longer board for long texts.

**Arrivals and departures boards** (`borderlink-pids`, JCM)
1. Place a JCM PIDS block: **PIDS 1A** for a wide board (its screens face east and west, so view it from the side), **PID Projector** for a platform board.
2. Open the block, choose a preset and select the platform(s) it serves with JCM's own platform picker:
   - `BorderLink <country>` = departures; `BorderLink Arrivals <country>` = arrivals (shows "Terminates here" for terminating trains).
   - `BorderLink Concourse <country>` / `Concourse Arrivals <country>` = the large concourse layout forced on any landscape block (use these on the projector; they are not needed on the 1A, which already gets it).
3. Pick the country theme by hand (France, UK, Germany, Austria, Belgium, Ireland, Luxembourg, Russia, neutral).

**Totems** (`borderlink-totems`): place MTR's **Decoration Object**, open its object selector and choose e.g. *France welcome totem* or *Germany border totem*. Default transforms stand on the floor, three blocks high.

**Chimes** (`borderlink-announcements`): sound events `borderlink_announce:chime.fr|gb|de|at|be|ie|lu`, e.g. `/playsound borderlink_announce:chime.fr master @p`. Selecting them in an MTR announcer field is **untested**.

## 4. What has and has not been seen working

Seen working in a real 1.20.1 client with MTR 4.0.5 and JCM 2.3.0 (software GL, shaders off): the sign pack through MTR's brush screen; all board presets rendering live MTR arrivals and departures; the totems placed as decoration objects. Evidence: `docs/evidence/transit-boards/`, `docs/evidence/signs/`, `docs/evidence/totems/`.

**Not done by a person:** choosing a BorderLink preset in JCM's own PIDS config screen (the test harness sets the block's data in code), native-speaker review of the German and French, hearing the chimes, shader packs (outstanding, see `docs/guides/station-boards.md`), and a dedicated server serving the pack by URL.
