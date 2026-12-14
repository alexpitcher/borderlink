# Station boards (optional JCM PIDS presets)

`resourcepacks/borderlink-pids` adds eight PIDS presets to **JCM 2.3.0** (MTR 4.0.5, Forge 1.20.1) that show live MTR departures:
`borderlink_board_fra`, `_gbr`, `_deu` (approved themes), `_aut`, `_bel`, `_irl`, `_lux` (proposed, awaiting review) and `_neutral`
(unknown country, high contrast). One shared renderer (`scripts/board.js`) chooses its layout from the block's own size:
wide concourse board (>= 2.5:1 and tall enough for five rows), portrait (taller than wide), otherwise a platform board.
No BorderLink dependency, no new block, no Java, no external API; JCM's and MTR's own presets stay available.

## Use
1. Install JCM 2.3.0 and MTR 4.0.5 and enable `borderlink-pids` in Options → Resource Packs (the BorderLink modpack ships it, off by default; otherwise copy `resourcepacks/borderlink-pids` or the built ZIP into `resourcepacks/`).
2. In JCM's config enable **scripting** (JCM does not load script presets otherwise; this is checked in `PIDSManager`).
3. Place a JCM PIDS block (PIDS 1A, LCD PIDS, RV PIDS, or the PIDS Projector for an 8x2-style wide board), open it, choose a `BorderLink ...` preset,
   select the station platforms with JCM's own platform selection. Choose the theme by hand (no coupling to BorderLink countries).

## What is shown, and the rules (all in `board.js`, tested)
- Only departures: terminating trains and departed ones are not listed. Empty feed = "No departure data", never "cancelled" (freshness cannot be established). Invalid times are omitted; valid rows are sorted by expected departure.
- Scheduled time = expected time minus deviation (MTR adds the deviation to its times; checked in `Siding`'s bytecode, not at runtime).
- Real-time and |deviation| <= 60 s = On time; late = "the planned time struck through with the expected time beside it (German-monitor style) and "+N min"; early = Early; schedule-only (no real-time) = Scheduled (never green); non-finite real-time deviation = Status unknown.
- Countdown never goes negative ("Due"). More services than rows page every 5 s (stable between flips).
- Colours/locale order follow the handoff table; the British board is monochrome amber (words carry the status). Route badges use the real route colour.

## Verification status (honest)
- `node scripts/pids/test_board.js` (CI): the script runs against a **mock** of JCM's Text/Rect/pids API; 160 theme x layout x scenario renders stay inside the board,
  status/paging/terminating logic asserted. `docs/evidence/station-boards/` are *simulated* previews drawn from those calls (not in-game).
- **Loaded by the real JCM 2.3.0 in a real client (14 December 2026, `docs/evidence/pack-load-check/`):** all eight `borderlink_board_*` presets are in JCM's custom PIDS list and none reported a script error. This check found and fixed a real defect: the pack's definition file sat in its own namespace (`assets/borderlink_pids/`), which JCM never reads (it reads only `jsblock:joban_custom_resources.json`), so before the fix none of the eight boards existed in the game at all.
- NOT done: no real trains/platforms and no board rendered in the world, so these are unverified in-game: the global names (`Text`, `Rect`, `TextUtil`, `pids`
  confirmed from the JCM 2.3.0 jar), text squeeze with JCM's font, units of `deviation` (ms assumed), 4:1 projector support, chunk boundaries/rejoin/multiple boards,
  stale-data labelling (JCM gives the script no staleness signal), calling points, delay trends, cancellation/platform change (no reliable source: omitted).
