# Station boards (optional JCM PIDS presets)

`resourcepacks/borderlink-pids` adds 40 PIDS presets (ten departure boards, ten matching **arrivals** boards, and the same twenty again as **concourse** presets, see below) to **JCM 2.3.0** (MTR 4.0.5, Forge 1.20.1) that show MTR arrivals and departures:
`borderlink_board_fra`, `_gbr`, `_deu` (approved themes), `_aut`, `_bel`, `_irl`, `_lux`, `_rus` (proposed, awaiting review; Russia is Russian first, then English), `_sun` (the historical Soviet Union, below) and `_neutral`
(unknown country, high contrast). One shared renderer (`scripts/board.js`) chooses its layout from the block's own size:
wide concourse board (>= 2.5:1 and tall enough for five rows), portrait (taller than wide), otherwise a platform board.
No BorderLink dependency, no new block, no Java, no external API; JCM's and MTR's own presets stay available.

## Use
1. Install JCM 2.3.0 and MTR 4.0.5 and enable `borderlink-pids` in Options → Resource Packs (the BorderLink modpack ships it and enables it; otherwise copy `resourcepacks/borderlink-pids` or the built ZIP into `resourcepacks/`).
2. In JCM's config enable **scripting** (JCM does not load script presets otherwise; this is checked in `PIDSManager`).
3. Place a JCM PIDS block (PIDS 1A, LCD PIDS, RV PIDS, or the PIDS Projector for an 8x2-style wide board), open it, choose a `BorderLink ...` preset,
   select the station platforms with JCM's own platform selection. Choose the theme by hand (no coupling to BorderLink countries).

## What is shown, and the rules (all in `board.js`, tested)
- Only departures: terminating trains and departed ones are not listed. Empty feed = "No departure data", never "cancelled" (freshness cannot be established). Invalid times are omitted; valid rows are sorted by expected departure.
- Scheduled time = expected time minus deviation (MTR adds the deviation to its times; checked in `Siding`'s bytecode, not at runtime).
- **Scheduled time vs expected time (ledger, Level 1).** The time column is always the *scheduled* time (MTR `arrival - deviation`), frozen the first time a service is seen and never moved while its expected time changes. Rows are ordered by scheduled time, then platform, route and a per-service id, so a delay never reorders the table. Real-time and deviation below the delay threshold = On time (the threshold is **15 s by default**, `DELAY_MS`; a delay is entered at the threshold and left below 75 % of it, so a flickering deviation does not toggle the row); confirmed late = "Delayed +20 s" (seconds under a minute, then minutes) **alternating every 4 s with "Exp HH:MM:SS"** (seconds shown while the delay is under 2 minutes, so a small delay is visible); Early keeps its own 60 s threshold; early = Early; schedule-only = Scheduled (never green), and "Awaiting live information" within 3 min of departure with no live data; non-finite real-time deviation = Status unknown. A live service under 60 s from arrival shows Approaching; at the platform: Boarding/Departing (departures) or At platform (arrivals).
- **Small platform displays** count down towards MTR's *live prediction* (the scheduled time stays fixed in the time column and rows never move); a delayed service shows Delayed, alternating with the expected time. With the optional **seconds countdown** (below) the last minute counts in seconds.
- **Departed (optional, 15 s).** Shown only when the departure is positively established: the service was live, was within 6 s of its departure when last seen, the clock has reached it, the feed is demonstrably alive (other rows still arrive) and it is not a terminating service. A row that merely disappears (empty feed, chunk unload, depot regeneration) is removed, never reported as departed. `--no-departed-hold` in `scripts/pids/build_pack.py` turns it off; the hold length is `departedHold` in the theme.
- **Cancelled** is shown only when the data carries an explicit cancelled flag, which MTR 4.0.5 does not provide, so this pack never infers it. Level 2 (a Country Administration dashboard action) is proposed in `docs/research/pids-and-signage-proposal.md` and is not implemented.
- **Stacked displays.** Put blocks one above the other and give each its position in its *first custom message*: `1/3`, `2/3`, `3/3` (up to 6). Slice 1 carries the clock; the others show a quieter title with the slice number and repeat the column headings, so every slice has identical row heights and the rows read as one table. The page, row range, From/Towards phase and status alternation all come from the clock, so every slice flips together. Three 1A blocks = 9 rows, four = 12. A block with no custom message is a normal single board.
- Countdown never goes negative ("Due"). More services than rows page every 5 s (stable between flips).
- Colours/locale order follow the handoff table; the British board is monochrome amber (words carry the status). Route badges use the real route colour.

## Verification status (honest)
- `node scripts/pids/test_board.js` (CI): the script runs against a **mock** of JCM's Text/Rect/pids API; 320 theme x layout x scenario renders stay inside the board,
  status/paging/terminating logic asserted. `docs/evidence/station-boards/` are *simulated* previews drawn from those calls (not in-game).
- **Loaded by the real JCM 2.3.0 in a real client (14 December 2026, `docs/evidence/pack-load-check/`):** all eight `borderlink_board_*` presets are in JCM's custom PIDS list and none reported a script error. This check found and fixed a real defect: the pack's definition file sat in its own namespace (`assets/borderlink_pids/`), which JCM never reads (it reads only `jsblock:joban_custom_resources.json`), so before the fix none of the eight boards existed in the game at all.
- NOT done: no real trains/platforms and no board rendered in the world, so these are unverified in-game: the global names (`Text`, `Rect`, `TextUtil`, `pids`
  confirmed from the JCM 2.3.0 jar), text squeeze with JCM's font, units of `deviation` (ms assumed), 4:1 projector support, chunk boundaries/rejoin/multiple boards,
  stale-data labelling (JCM gives the script no staleness signal), calling points, delay trends, cancellation/platform change (no reliable source: omitted).

## Automatic by default; settings; freshness (Stage 4a)
Everything on the boards follows MTR's live simulation with no administrator action: new scheduled services appear, a held train's revised prediction reaches every board (each board reads the same MTR data), Delayed and the expected time appear and clear by themselves. The dashboard is an optional override for cancellations only.

Settings (BorderLink server config `displays.*`, published to the pack through the JCM register key `borderlink.config`; **without BorderLink the pack uses the same defaults**, standalone):
| Setting | Default | Meaning |
|---|---|---|
| `delay_threshold_seconds` | 15 | Delayed once MTR's prediction is this much later than scheduled (1 to 600) |
| `seconds_countdown` | off | Wide boards: "Approaching 45 s" for the last minute; small boards: "45 s" instead of "1 min" |
| `stale_after_seconds` | 10 | If MTR's live data has not been refreshed for this long, boards stop claiming live status (0 = off) |

Row identity: a service keeps its row and its first-seen scheduled time while MTR's prediction or even its scheduled time moves (up to 20 s, once seen when MTR goes from schedule-only to live). The tolerance is never more than half the gap to the neighbouring service of the same route and platform, and an entry that finds its record already taken this frame becomes its own row, so two services are not merged. The server uses the same rule for cancellations (`ServiceKey.toleranceFor`). Limit that cannot be removed: a *missing* service cannot be told from a neighbour that drifted when the neighbour is within the tolerance.

Freshness: the API gives no "last updated" for arrivals. MTR's client arrivals cache sets its server-clock offset (`ArrivalsCacheClient.getMillisOffset()`, readable from scripts) from every answer, so the pack treats an offset that has not changed for `stale_after_seconds` as "no answers arriving" and then shows "Awaiting live info" instead of live statuses (never Cancelled or Departed). It is a heuristic. See the evidence note for what the real client showed.

## Arrivals boards (`borderlink_arrivals_<theme>`, added 14 December 2026)
Same eight themes, same shared renderer (`board.js`, switched by `BL_THEME.mode = "arrivals"`); the departure presets are unchanged. Layouts follow the block size exactly as for departures.
- Lists services **reaching this station**, including **terminating** ones (their destination cell reads "Terminates here" / "Terminus" / "Endet hier" instead of repeating the station). Departed trains are dropped.
- The time is the **scheduled arrival** (MTR arrival minus deviation); the time column is the scheduled arrival and a delay shows "Delayed +N min" alternating with "Exp HH:MM", as on departures; schedule-only data is "Scheduled", never "On time".
- Only a train whose `arrived()` flag is explicitly set and which has not departed shows "At platform" / "En gare" / "Am Gleis".
- **Origin ("From") column - only when provable.** `ArrivalResponse` carries no origin. The board derives it from the route's own platform list (`ArrivalWrapper.route().getPlatforms()`, first stop) and shows a From column **only if every visible row has one**: non-circular route, at least two stops, this stop is not the first, first stop is a different station. Otherwise the column is omitted. The destination is never shown as an origin. Caveat: this is the route's first stop, not the previous stop; whether JCM's script sandbox lets the script call `route()` was not proven at runtime (a failure leaves the column omitted).
- Tested: `node scripts/pids/test_board.js` (mock of JCM's API; includes arrivals logic, origin rules, terminating, delays, the 16 themes x 4 layouts x 5 scenarios). **Not tested with real running services or in game yet** - see `docs/research/signage-pids-feature-audit.md` and the procedure below.

## In-game results (15 December 2026, real client, MTR 4.0.5, JCM 2.3.0, Mesa llvmpipe, 720p, shaders off)
Harness: `./gradlew runClient -Ptransit -Pjcm -Pquick -Pfull` on the existing three-station test railway (no extra world building). Evidence: `docs/evidence/transit-boards/final-pass/`.
The harness fills the JCM block's data in code (it does not click through JCM's config screen), so the **preset picker in JCM's own GUI has not been exercised by a person**.

| Check | Result |
|---|---|
| Terminating wording, live | **Seen.** London arrivals (GBR amber) show "Terminates here" on rows MTR flags `terminating=true`, and "At platform" for the train in the platform. |
| Terminating on a German board ("Endet hier") | **Not seen live.** MTR flagged no terminating arrival at Berlin in the window (the Channel Line train there turns back onto the Return Line). Wording is covered by unit renders only. |
| Origin ("From") live | **Seen**, derived from the route's first stop; on a 186 px board two city names plus a status do not fit legibly, so the wide column now alternates every 4 s between "From <origin>" and "Towards <destination>". |
| Delays live | **Not seen.** MTR reported 0-1 s deviation on the healthy line (a jam earlier produced 20-60 s but was not photographed on a board). A separate 6.7-minute `-Pdelay` watch also reported no deviation above 1 s. JCM `ArrivalWrapper.deviation()` returns MTR's milliseconds unchanged; the 124–136 s logged rows are replayed as +2 min in `test_board.js`. See `docs/evidence/transit-boards/delay-watch/`. |
| PIDS 1A (186x60) | Wide layout, three rows, ~9 px text: readable at 3-5 m at 720p, not at 10 m+. By design a concourse board is read close; no attempt was made to make it readable at long range. |
| Projector (136x76) | Gets the small **platform** layout by itself. It can also show the **concourse** layout: use the new `BorderLink Concourse ...` presets (`borderlink_concourse_<theme>`, `borderlink_concourse_arrivals_<theme>`), which force the wide layout on any landscape block. Seen live on the projector at 3 m. |
| Portrait layout | **Unit renders only.** No stock JCM block tested (1A, projector, RV sil 1 and 2) is taller than wide. The concourse presets leave tall blocks on the portrait layout; there is nothing to test it on until a tall PIDS block is available. |
| Shader packs | **Outstanding / not tested.** Impractical in the software-GL test client; needs a person with the modpack's shader (Complementary Reimagined via Embeddium/Oculus). |

## Installing
See [install-signs-boards.md](install-signs-boards.md) for building the zips, client and server installation and in-game placement of boards, signs, totems and chimes. To reproduce the in-game test: `./gradlew runClient -Ptransit -Pjcm`.

## Russian boards: RZD layout (#106)

`borderlink_board_rus` and `borderlink_arrivals_rus` use their own layout in `board.js` (`layout: "rzd"`). It follows the RZD unified wayfinding guide (2013), section 5.3, pp. 114–118.

- **Concourse board** (wide PIDS): a blue-grey frieze with the white «i» disc, the Russian title over the English one, and a black clock. Below it is a red band of column headings in Russian, with English beneath, then alternating white and light-grey rows.
- **Platform board:** the same frieze with «Путь N / Track», and yellow-green LED rows on black. The number appears only when every train shown uses that track.
- **Columns:** train, destination, time, track and delay. Trains are in timetable order.
- **Only data MTR supplies:** there is no train category or origin column. The delay cell is blank when MTR has no real-time data, so the board never shows a guessed value.
- **Portrait boards** keep the shared layout in the RZD colours.

| Guide (top) and simulated layouts | Live on Core |
|---|---|
| ![reference](../evidence/russia/rzd_reference_vs_simulated.png) | ![live](../evidence/russia/rzd_live_boards.png) |

**Live-service check (Core jump box, 14 December 2026).** Environment: Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, JCM 2.3.0, and the 81-717 pack.

A fixture built MTR's own three-station line through `update_data`:
- a route;
- a depot with a two-car 81-717 formation on a siding, generated and deployed;
- five vehicles running.

The LCD and RV boards at Paris Nord, bound to its platform, showed the live departures and arrivals («Channel Line · Berlin Hbf · 22:44»), with the track number in the header. The delay column stayed blank because the depot ran on its timetable without real-time data.

![platform board, final layout](../evidence/russia/rzd_live_platform_board.png) ![train at the platform](../evidence/russia/rzd_live_train.png)

## Soviet Union boards: МПС СССР split-flap layout (#106)

`borderlink_board_sun`, `borderlink_arrivals_sun` and the matching `borderlink_concourse_*_sun` presets use their own layout in `board.js` (`layout: "mps"`), separate from the modern Russian RZD boards, which are unchanged. The period is the late Soviet station of the Ministry of Railways (МПС СССР), about the 1970s to 1991. Sources and what each one shows: [docs/research/soviet-mps-boards-106.md](../research/soviet-mps-boards-106.md).

- **Concourse board:** a charcoal housing with a recessed flap window in every cell and the seam between the two flaps, painted ivory Cyrillic, a crimson header with a gold rule and a framed «МПС СССР» badge, and a clock in its own flap window. Columns: № ПОЕЗДА, СТАНЦИЯ НАЗНАЧЕНИЯ, ОТПРАВЛ. (ПРИБЫТИЕ on the arrivals board), ПУТЬ, ПРИМЕЧАНИЕ, each with the English word beneath.
- **Platform board:** the same cells and header, with a backlit opal-glass «ПУТЬ» lantern at the left when every train shown uses one track.
- **Only data MTR supplies:** the remarks cell reads ПОСАДКА, ОПОЗД. +N МИН, ПО РАСПИСАНИЮ and so on only when MTR's live data establishes it; a schedule-only train has an empty remarks cell, never a guess. There is no train category and no invented origin: the arrivals board shows СТАНЦИЯ ОТПРАВЛЕНИЯ only when every visible row has a provable origin (as on the other arrivals boards), otherwise СТАНЦИЯ НАЗНАЧЕНИЯ.
- **Display technology is documented, not assumed:** the references show electromechanical split-flap boards in large halls and backlit track lanterns; the layout draws those and no LED, which would be anachronistic here. Whether any given station used the Pragotron or an in-house make is not claimed.
- Portrait blocks keep the shared layout in the Soviet colours.

![SUN boards drawn from the real script at real block sizes](../evidence/soviet-union/sun_boards_simulated.png)

**Checked in a real client (16 December 2026, Core jump box, Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, JCM 2.3.0, Mesa llvmpipe, 720p):** `./gradlew runClient -Ptransit -Pjcm -Pfull -Psun` (dev-only; the `-Psun` mode of `TransitShowcase`) places the SUN boards beside a RUS one on the existing three-station test railway and reads MTR's live arrivals. All three SUN presets loaded and drew with no script error in the log. The projector shows the concourse preset with live rows (Berlin Central, London Central), scheduled times, track 1, and the remarks cell lit for a boarding train and empty where MTR gave nothing. Cyrillic is drawn with Minecraft's own glyphs (JCM's `fontMC`); at 720p and 3 m the small English line and the narrow remarks column are hard to read, as with the other boards (a concourse board is read close).

![live SUN boards beside RUS](../evidence/soviet-union/sun_boards_live.png)

Not checked: a person choosing the presets in JCM's own GUI (the harness fills the block's data in code); the platform layout on a real platform block of another size; native-speaker review of the Russian wording; delays on a late service (the test railway ran on time).

## Cancelled services (Level 2, needs the BorderLink mod; the pack works without it)

Administrators can mark one service's **passenger information** as cancelled in the Country Administration dashboard (*Railway services*, see `railway-services.md`). This never stops the MTR train; it only changes what these boards say.

How it reaches the boards: the server keeps the cancellations and sends the complete set to every client whenever it changes (and to each player who joins). The client mod writes it as JSON text into JCM's global register under `borderlink.cancelled`; `board.js` reads that key (inside `try/catch`) in `BL.collect`. Boards cannot call BorderLink classes (JCM's script sandbox), so the register is the only shared surface.

- **Exact 64-bit ids.** MTR ids are 64-bit. The register carries them as decimal strings and the board compares strings. Rhino hands a Java `long` to a script as a double (verified against JCM's bundled Rhino: digits above 2^53 are lost), so `BL.exactIds` reads the exact ids from the arrival's own JSON (`Utilities.getJsonObjectFromData(w.arrivalResponse)`, `org.mtr.*` is open to PIDS scripts), only while something is cancelled, memoised per entry. If that cannot be read the match degrades to comparing the rounded values (the previous behaviour, which can only confuse ids that round to the same double). Not yet confirmed inside a running client; the unit tests cover neighbouring ids that round alike.
- The set sent to clients holds up to the book's capacity (512), so every accepted cancellation reaches the boards.
- A listed service that matches (platform, route, scheduled time within 20 s, nearest wins) is drawn **Cancelled** in the theme's languages (Fr "Supprimé", De "Fällt aus", Ru "Отменён", En "Cancelled"). Its scheduled time does not move; it has no expected time. Arrivals and departures boards use the same key (`arrival - deviation`), so both show it.
- MTR drops a row at its expected departure. A cancelled row is then kept by the ledger (or, on a board that loaded afterwards, drawn from the display data stored with the cancellation: destination, route, colour, platform) until the configured hold ends (`timetable.cancelled_hold_minutes`, default 15 after the scheduled time). It is never called *Departed*.
- Each entry carries its own end time, so a lost connection can neither extend nor shorten the hold; an unreadable or missing register leaves exactly the Level 1 behaviour. Leaving the world clears it.
- Reinstating removes the entry: the row returns to its live status (delayed / on time / ...) computed from MTR's data, or disappears if MTR already dropped it. No phantom row.
- A board only draws a stored cancelled service when it already shows that platform (it has seen it listed); a terminating service is not drawn on a departures board.
- Small and portrait layouts show the localised word instead of a countdown (never "Due"); the portrait board features the first service that is still running and lists a cancelled one below it.


## Large boards (Decoration Objects, Stage 4b)

Optional objects in the same pack (`borderlink-pids`, shown by JCM's Decoration Object block). One object per theme × size × mode: sizes **6×2, 8×3, 10×4** (landscape) and **2×4, 3×6** (portrait), modes **Departures, Arrivals, Combined**, themes FRA GBR DEU AUT BEL IRL LUX RUS SUN NEUTRAL (150 objects, generated by `scripts/pids/build_pack.py`). Pick "BorderLink FRA 10x4 Combined" and so on in the object list.

- **Automatic.** The object finds its station itself: the nearest platform within 160 blocks of where it stands names the station, and every platform of that station is listed. Nothing needs to be configured, and the administration dashboard is never involved. Stations with the same name are distinguished by identity; an override selects the nearest station matching the name.
- **Housing (per object configuration):** `mount` = `wall` (default; back plates), `hanging` (rods to ceiling plates), `post` (legs with base plates, `legs` = 0–8 blocks) or `none` (bare screen); `frame` = true/false (bezel with a lighter rim and a casing). Changing any of them on a placed object takes effect without reloading.
- **Status.** A train can be Delayed and Boarding / At platform / Departing at the same time: the delay (amber) is shown above the stage, in every language and on the RZD/MPS layouts.
- **Optional overrides** (the object's configuration): `station` (a station name: the full MTR name or any one language part, e.g. `Paris Nord` or `Paris Nord|Paris North`). The client only knows platforms MTR has loaded around the player, so an override can only name a station that is loaded when the board is seen, `platforms` (comma-separated platform names) and `route` (a name or number filter). Empty means automatic.
- **Arrival destination.** The large board reads MTR's raw arrivals response, which does not provide an origin; its column is labelled Destination (a terminating train says it terminates), never From. A train's platform status is a clock-based prediction, only used for live data.
- **Same logic as the small boards.** Scheduled times, Delayed + expected time, cancellations, the 15 s threshold, the seconds countdown, the freshness rule and the register all come from `board.js`; `large.js` only chooses services, lays them out and draws them with `java.awt` into a texture.
- **Rows per page.** Single list: 4, 7, 9 (6×2, 8×3, 10×4), 4 and 9 (2×4, 3×6, two or three lines per row). Combined: 4, 5, 7 per list on landscape (6×2 alternates departures and arrivals pages in one column), 2 and 5 per list stacked on portrait. Pages turn every few seconds.
- **Text is never stretched.** It is sized from the row height, shrunk to fit, then cut with an ellipsis.
- **Cost.** The texture is redrawn and uploaded only when what it shows changes (the minute, a status, a page), read at most once a second.
- **Limit.** MTR's client keeps ten services per platform, so a board lists up to ten per platform (more across the platforms of a station).
- **SUN and RUS** use the shared large layout with their palettes; the split-flap and RZD small-board layouts are not reproduced at this size.


### Large boards: verification status
Real client (MTR 4.0.5, JCM 2.3.0, Forge 47.4.28, software GL under Xvfb, so not a GPU capture):
- **Seen working:** all five sizes and ten themes draw live rows from MTR's arrivals cache and find their own station with no configuration; Cyrillic text uses the bundled PT Sans; the wall, hanging, post and bare housings render (`docs/evidence/level2-stage4c-large-refined/ingame/`, 12 close-ups).
- **Checked in the running game:** automatic station; a `station` override naming a station 220 blocks away (outside the 160 block automatic range); a `platforms` override (`1`, and `99` which shows nothing); a `route` override (a non-existent route shows no rows, a real route keeps its rows); editing `platforms` and `mount` on a placed object takes effect live. These are scripted checks in a dev harness and were run once, not in CI.
- **Preview renders only (not in-game):** Delayed + Boarding together (`.../preview/`), because the live world cannot be made to run late on demand.
- **Not verified:** performance with many large boards, a dedicated server with several clients, shaders, native-speaker review of translations.
- Rhino note: pass colours to `java.awt.Color` as one int (`new Color(rgb)`); three JS numbers select the float constructor and throw. `java.lang.System.nanoTime()` is not callable from these scripts; use `Date.now()`.

### Relation to RailwayLink
These boards only read what MTR predicts. RailwayLink applies cancellations and holds inside MTR's own arrival lookup, so a cancelled departure is simply absent from the rows. MTR keeps showing the original time of a *held* departure, so a held train looks on time until a board also reads RailwayLink's CONFIRMED `DEPARTURE_HELD` events. That adapter is not part of this change.

### Reproducing the close-ups
`./gradlew runClient -Ptransit -Pjcm -Pdesign` (1920×1080) builds the twelve looks next to the dev railway and saves `ds_NN_*.png` in `run/screenshots/`. `python3 scripts/pids/preview_large.py <theme> <size> <mode> out.png [delay]` paints a preview from the real layout code.
