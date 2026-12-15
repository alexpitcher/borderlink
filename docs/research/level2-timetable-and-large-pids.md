# Proposal: Level 2 timetable integration and large native PIDS equipment

Status: **investigation and proposal only. Nothing is built, no test world was touched.** Pinned targets: MTR 4.0.5, JCM 2.3.0, Forge 1.20.1. Preview: `docs/evidence/design-proposals/level2-large-boards.png` (regenerate with `python3 scripts/pids/preview_level2.py`; a design mock drawn with the project font, not output of `board.js`). Builds on `docs/research/pids-and-signage-proposal.md` (Level 1, merged in #187).

Everything marked **[read]** was read from the jars with `javap` or from source. Everything marked **[unverified]** has not been run and is listed again as a spike in section 5. Nothing here claims a pass.

## 0. Summary and recommendation

1. **Cancellations are a small server-authoritative, persisted record set, not a copy of the timetable.** MTR stays the source of the timetable; BorderLink stores only "this service is cancelled" with enough identity to find it again, and expires it by itself. That meets persistence, reinstating, regeneration and consistency without retaining obsolete services.
2. **The operator surface is the existing Country Administration dashboard** (two new requests, one new pane), authorised by the same `TerritoryService.Actor` rules as gates and booths.
3. **The data reaches the existing JS renderer through JCM's shared script register** (`ANTEGlobalRegisterJS`, a public static map that BorderLink can write from Java), with JCM block custom messages as the fallback. Without BorderLink installed the board behaves exactly as Level 1. **[read]** for the classes; whether a PIDS script can read the register is **[unverified]** (spike 1).
4. **Large boards are MTR Decoration Objects (the `BlockEyeCandy` block) with a JCM script, not a new Java block.** Size is the model's quad size, so 10 x 4 or 3 x 6 blocks are just objects; mounting uses MTR's own Translate/Rotate screen. The row logic is shared by splitting `board.js` into a pure logic core plus drawing layers; only two drawing primitives need a second implementation.
5. The ten-rows-per-platform limit is MTR's. A server-side fetch with a larger count is possible **[read]** and is only needed for single platforms with a dense timetable; multi-platform boards already get ten per platform.

## 1. What the platform gives us

| Fact | Source |
|---|---|
| Server side: `ArrivalsCacheServer.requestArrivalsFromServer` builds `new ArrivalsRequest(platformIds, 10, <total>)` and calls `Init.sendMessageC2S("arrivals", server, world, request, consumer, ArrivalsResponse.class)`. The ten is a constant in the request, not a limit of the operation. BorderLink on the server can send the same request with a larger per-platform count. | **[read]** bytecode |
| Client side: `ArrivalsCacheClient.INSTANCE.requestArrivals(platformIds)` returns the cached `ArrivalResponse` list (the same cache JCM PIDS use). It is reachable from scripts (`org.mtr.*` is whitelisted). | **[read]** |
| `ArrivalResponse` has no cancelled state. Rows vanish at the expected departure. A regenerated depot renumbers `departureIndex` (probe: 5 of 26 future services moved or vanished). | `docs/evidence/pids-ledger/` |
| Script sandbox: `java.lang.System`, reflection, `Class`, `Process*` denied; `org.mtr.*` and `com.lx862.mtrscripting.mod.impl.mtr.*` allowed; **BorderLink classes are not reachable**. | **[read]** `MTRClassShutter` |
| `ANTEGlobalRegisterJS`: public static `put/get/remove` over one `Map<String,Object>`, exposed to MTR scripts as `GlobalRegister`. Its package is on the sandbox allow list. | **[read]** |
| JCM PIDS script gets only `width, height, rows, arrivals(), getCustomMessage(i), isRowHidden(i), isKeyBlock(), blockPos(), station(), getTargetPlatformIds()`; drawing through the PIDS-specific `Text`/`Rect`/`Texture` wrappers (`PIDSDrawCall`). | **[read]** |
| Eye-candy script context: `GraphicsTexture(w, h)` with a `java.awt.Graphics2D`, `drawModel`, a block wrapper with translate/rotate, `registerCustomConfig(...)`, `getCustomConfig(key)`. MTR's Decoration Object screen already offers Translate X/Y/Z, Rotate X/Y/Z and full brightness. | **[read]** + earlier in-game check of the screen |
| Stock PIDS canvases: PIDS 1A 186x60, projector 136x76, RV silhouettes 136x76. No tall or extra-wide block. | **[read]** |
| BorderLink side: world `SavedData` (`BorderLinkData`, atomic writes, schema-versioned), dashboard `Request`/`Reply`/`DashboardSnapshot` records with `DashboardService` testable without networking, `TerritoryService.Actor` authorisation, an audit log. MTR is already read on the client by `MtrReader` behind an optional-dependency check. | code read |

## 2. Level 2: the timetable service

### 2.1 What is persisted

Only exceptions, never the timetable:

```
Cancellation { dimension, platformId, routeId, scheduledEpochMs,
               destination (display snapshot), cancelledBy (uuid, name), cancelledAt,
               state: CANCELLED | ORPHANED }
```

Identity is **not** `departureIndex`. A service is `(platformId, routeId, scheduled time)` matched within +-5 s, the same identity the shipped ledger in `board.js` already uses; scheduled time is `arrival - deviation`, which the probe showed stable to 1 ms.

Stored in `BorderLinkData` beside the other registries, with the same schema-version and skip-bad-record loading. Cap (proposed 512 per world) so a script or admin cannot grow it without bound.

### 2.2 Lifecycle

| Event | Result |
|---|---|
| Operator cancels a listed service | record created, audited, pushed to clients |
| Service time passes | the record is kept for the display hold (proposed 15 min after the scheduled time, so the board can show "Cancelled" until the slot is clearly past), then deleted. MTR drops the row at departure; the cancelled row is therefore drawn from the record, not from MTR's list, after that moment |
| Operator reinstates | record deleted, audited; the row returns to its normal status in the same slot (it never left the ordering) |
| Depot regenerated | see 2.3 |
| Server restart / chunk reload | records reload from `SavedData`; clients get a full set on join |

### 2.3 Depot regeneration without retaining obsolete services

A low-frequency server check (every ~10 s, only while at least one record exists) fetches arrivals for the affected platforms and reconciles:

* a record whose slot falls **inside the fetched horizon** and has **no service within +-5 s on that platform and route** is `ORPHANED`;
* orphaned records are not sent to displays at once, are greyed in the dashboard as "no longer in the timetable", and are deleted after 10 minutes (or immediately by the operator);
* a record beyond the horizon is left alone (the timetable cannot disprove it yet).

Known limit, stated rather than hidden: a **frequency-based depot that is regenerated with the same pattern recreates the same slots**, so a cancellation of "15:10" will apply to the new 15:10. That is the intended reading ("the 15:10 is cancelled") and the dashboard shows it; it is not detectable as a different service.

### 2.4 Operator control (Country Administration dashboard)

* `Request.CancelService(platformId, routeId, scheduledEpochMs)` and `Request.ReinstateService(same)`; `Request.RefreshServices(platformIds)` for the pane. `Reply` carries the outcome like the existing ones.
* Authorisation: the actor must administer the country whose territory contains the platform (`TerritoryService.Actor.canAdminister`), or be a global administrator. Every operation re-checks, as the existing handlers do. Audit entry for both actions (visible only to that country's administrators, as today).
* The service list in the snapshot comes from the server fetch, never from what the client claims, so a client cannot cancel something that does not exist. Mock in the preview (bottom right): per-row Cancel / Reinstate, cancelled rows highlighted.
* Not offered: cancelling by free text, bulk cancel of a whole route (a possible follow-up, one confirmation).

### 2.5 Getting the set to every display consistently

One authoritative set on the server. Clients receive the dimension's active set (small: a handful of 24-byte keys) on join, on change and on dimension change, by one new message in the existing `BorderLinkNet` channel. Every display, of any kind, reads the same set, and the cancelled/uncancelled decision is a lookup (`key in set`), not state each block computes for itself. That removes the one source of per-block disagreement Level 1 still has (the departed hold and hysteresis start from each block's first sighting; these remain per block but derive from the clock and the same inputs).

**Channel into the renderer** (ranked):

1. **JCM global register.** A client-side optional class (`compat/jcm`, loaded only when JCM is present, same pattern as `MtrReader`) writes `GlobalRegister.put("borderlink.cancelled", "<platformId>:<routeId>:<schedSec>;...")`. `board.js` reads it with `Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS.get(...)` inside `try`, parses it once per change, and sets `cancelled` in `BL.collect`. Reading never throws into the render. **[unverified]**: that a PIDS script can reach that class through `Packages`, and class identity across the mod class loaders.
2. **Block custom messages** written by the server into JCM block entities. Uses a documented script API (`getCustomMessage`) so it should work, but it writes into another mod's block data and occupies the message lines. Fallback only.
3. Carrying flags inside MTR's own data: rejected (modifies another mod's data).

Rejected overall: inferring cancellation from absence (already rejected in Level 1), a BorderLink-only PIDS block for Level 2 (see 3.2).

### 2.6 Beyond ten rows

Optional: BorderLink's server fetch can request more than ten per platform, and the same message can carry those extra rows for single-platform, dense-timetable boards. Scoped as phase 3 below; it is only needed when one platform has more than ten services in the window the board shows.

## 3. Larger native PIDS equipment

### 3.1 Requirements

Extra-wide concourse departure and arrival boards; tall portrait boards; 10 to 20 services without stacking separate blocks; adjustable mounting and orientation in MTR's style.

### 3.2 Options

| Option | Size | Mounting | Reuse of `board.js` | Cost / risk |
|---|---|---|---|---|
| **A. Decoration Object + JCM script** (recommended) | any (quad size in the object model JSON) | MTR's Translate/Rotate X/Y/Z screen, same as every Decoration Object | high: logic shared, two drawing primitives re-implemented | data-only pack, no new Java block; custom config UI is limited to what `registerCustomConfig` offers **[unverified]** |
| B. New BorderLink Java block with a `BlockEntityRenderer` | any | our own placement rules | low: logic would have to be ported to Java, two implementations of the status rules | duplicates the ledger and classifier; couples PIDS to BorderLink |
| C. New JCM PIDS block / preset size | needs JCM changes | JCM's | n/a | another repository; not allowed |
| D. More stacking | 3 rows per block | per block | full | already shipped (9/12 rows); stays as the cheap option |

### 3.3 How A reuses the renderer and the timetable logic

`board.js` already separates cleanly: `pids` is touched only for `width`, `height`, `arrivals()` and `getCustomMessage`, and every layout draws through **two functions**, `BL.text` and `BL.rect`. The proposal:

1. Split the generator output into **`core`** (ledger, `classify`, `collect`, paging, words/localisation, `fromWrapper`) and **`draw`** (layouts). `scripts/pids/build_pack.py` already assembles per-theme scripts, so each artefact is a concatenation; JCM's one-file-per-preset constraint is respected, and `test_board.js` keeps testing the same `core` under Node.
2. Add a thin **adapter** `canvas.js` implementing `BL.text`/`BL.rect` over `GraphicsTexture.graphics` (`java.awt.Graphics2D`), plus a source of rows: `ArrivalsCacheClient.INSTANCE.requestArrivals(platformIds)` returning `ArrivalResponse` objects, mapped to the same plain row object `BL.fromWrapper` produces today (the fields are the same names on the response class **[read]**).
3. New layouts are parameters, not code: the `drawWide` row-count rule gets a "rows per page" from height (10 on 10x4, 16 to 18 on 3x6), and a two-panel mode (Departures | Arrivals) calls the same function twice with different `mode`. Paging, the Delayed/Exp alternation and the cancelled row style are unchanged.
4. **Station and platform selection** (eye-candy objects have no platform picker): the object's custom config takes a station name and an optional platform filter, resolved through `MTRClientData`. **[unverified]** whether the config UI is enough; the fallback is to read the nearest station's platforms (what PIDS do when none are chosen).

Fonts: `BL.text` uses `fontMC` via the PIDS wrapper. The adapter needs a font from `Graphics2D`; whether MTR's script API exposes the Minecraft font or the bundled Barlow can be loaded is **[unverified]** (spike 2). The pack already ships Barlow.

### 3.4 Dimensions and legibility

Preview sizes use the PIDS 1A density (one block = 60 canvas px). 10 x 4 blocks (600 x 240) holds 10 rows per panel at 13 px per row, the size of the existing five-row 1A mode; 3 x 6 (180 x 360) holds 16 rows at 12.5 px. At a block per metre that is a ~7 cm glyph, read at about 8 to 10 m: right for a concourse, **not** claimed for a platform edge. Small boards are not made to look readable at unrealistic distances.

### 3.5 Visible-feature note

Because these are Decoration Objects, they are available from the same selection list as the sign objects, are movable with MTR's own offsets and rotations, and a server without BorderLink can still use them (the cancelled row simply never appears).

## 4. Phasing

| Phase | Scope | Needs |
|---|---|---|
| 1 | Pure server model: `ServiceCancellation` records, reconcile, expiry, NBT, unit tests (same style as `TicketBook`) | no MTR |
| 2 | MTR server fetch + dashboard requests/pane + audit + the client message | spike 3 (server fetch) |
| 3 | `board.js` reads the register; `core`/`draw` split; replay tests with cancelled rows | spike 1 |
| 4 | Large boards as Decoration Objects + adapter + presets + preview parity test | spikes 1, 2 |
| 5 | More than ten rows per platform | phase 2 |

Each phase is a separate focused PR with a preview before any asset is built, per the working agreement.

## 5. Spikes (all unverified today) and risks

1. Can a JCM PIDS script read `ANTEGlobalRegisterJS` via `Packages`, and does a value written from BorderLink's client class see the same static map? Test: one-line script plus a debug command; a real client run (not a test world build).
2. Can an eye-candy script draw the shared layouts with `Graphics2D`, with which font, and at what texture cost for 600 x 240 (upload cadence)? Texture memory and upload rate per board are the performance risk of large boards.
3. Does BorderLink's own `Init.sendMessageC2S("arrivals", ...)` from the server thread behave (threading, caching, large counts)? Version-fragile by nature, like `MtrReader`; isolated in the optional `compat` package and guarded by a version check.
4. The eye-candy custom config UI for station and platform selection.
5. Not testable without a running server: join/dimension-change sync, restart persistence, multiple clients. These need a dedicated-server run and stay as stated manual checks.

Compatibility: everything above is optional integration (`compat/`), keeps MTR/JCM out of the core dependency chain, and does not modify another repository.

## 6. Decisions needed from the owners

1. Display hold for a cancelled row after its scheduled time (proposed 15 min).
2. Who may cancel: administrators of the platform's country (proposed) or global operators only.
3. Is the "same pattern regenerated recreates the cancellation" behaviour (2.3) acceptable?
4. Approve option A (Decoration Objects) for the large boards, with sizes 10x4 and 3x6 as the first two, before any asset is built.
5. Whether bulk cancel (whole route for a time range) belongs in the first release.
