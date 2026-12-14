# Security incidents, the passport blacklist and security equipment (issue #65)

A passport presented by someone other than its holder, a passport its issuer revoked, and a passport the checkpoint's own authority blacklisted
are **security incidents**. Every other refusal (expired, replaced, no visa, wrong lane ...) is an ordinary refusal and never raises an alarm.
All three are refused by the one policy engine, recorded once in the ledger, and (optionally) shown on local equipment. The passport is never
confiscated, nobody is trapped, and there is no crossing record or stamp.

## The three reasons

| Reason key | Meaning | Scope |
|---|---|---|
| `wrong_holder` | someone else's passport (or a copy of the item) | any checkpoint |
| `document_revoked` | the **issuer** permanently invalidated it (`PassportRegistry.revoke`) | global, irreversible |
| `document_blacklisted` | the **checkpoint's authority** blacklisted it | that authority's checkpoints only (entry and departure checks it runs), reversible, optional expiry |

If several apply the order is: no document, unknown document, **wrong holder, revoked, blacklisted**, replaced, expired, unknown issuer, wrong lane. The three
security reasons come first, so a blacklisted passport that has also expired is still a security incident.

**Open borders.** A country with no document requirement still lets anyone through with a missing, unknown, expired or replaced passport (anonymously, as before).
A passport that is deliberately presented and is wrong-holder, revoked or blacklisted is refused and alarms even there.

### The blacklist
`BlacklistedDocument` (authority country, passport id, serial, holder name, reason (<= 120 chars), created by/at, optional expiry, lifted by/at) lives in
`ImmigrationRegistry.blacklist()` and is persisted with the immigration data (older saves simply have none). Borealis can blacklist an Aurelia passport at Borealis
checkpoints without touching the issuer's record or any other country's policy; removing a blacklisting never undoes a revocation. Entries are kept after lifting or
expiry, so history stays readable. A duplicate in force for the same authority and passport is refused; the cap is 2000 entries. Person-level entry restrictions are separate and
never alarm.

Control (all go through `ImmigrationService`, which checks that the actor administers the country and writes the territory audit):

* `ImmApi` operations `blacklist` (`country`, `passport`, `days`, `reason`) and `unblacklist` (`id`); the country view carries a `blacklist` list.
* `/borderlink blacklist add <country> <passportUuid> <days|0> <reason>`, `remove <id>`, `list <country>` (operator level; the console acts as an operator).

In the game: country dashboard, *Immigration* screen, *Issued* tab, **Blacklist** panel: a list of this country's blacklistings (with reason, expiry or when it was lifted), a serial field, days (0 = until removed), a reason and *Blacklist* / *Remove* buttons. The server resolves the serial, checks that the actor administers the country and audits it.

## What happens at the lane

The incident is one **ledger event** (`BorderEvent`, outcome `REFUSED`, reason one of the three keys, with its stable event id, attempt id, authority, checkpoint, equipment id and time).
It is created through `BorderRecorder.record`, so it is accepted exactly once: a retry, a replay or a recovered attempt is rejected by the ledger and does nothing further. This includes a
refusal at the final check (revoked or blacklisted after the first scan, even while the officer is stamping): the gate records that refusal through the same call.

From that one event:

* **Staff notification**: administrators who opted into *Security incidents* in the BMS notification settings get one chat line with checkpoint, reason and passenger name,
  scope-checked live. It is independent of the physical outputs, of sound, cooldown and of whether any equipment exists; and it says an incident happened, not that anything rang.
* **Local output** (if `outputs_enabled`): for `alarm_seconds` (default 6) the lane's gate LEDs, bound lights and bound sounders run. The audible part obeys a cooldown of
  `alarm_cooldown_seconds` (default 10) counted from the start of the last audible alarm. A new incident inside the cooldown is still recorded, notified and **flashes**, it just does not sound again.
* **Admission pause** (`pause_admissions`, default on): while the output runs the lane admits nobody new. A valid passport scanned then is answered "Security check: please wait"
  and nothing starts; a refusal is still evaluated and recorded. A safe return and anyone already inside are never interrupted; emergency and maintenance take priority; nothing waits for anyone to acknowledge.
  With it off the lane keeps working and its gate LED shows the normal state while the door is open (red/green never contradict).
* The only text players see is the reason ("Passport belongs to someone else" ...), as an action-bar hint within 12 blocks. No names or document identifiers are ever put in a block, light, sound or public packet.

The transient output lives in `AlarmBoard` (one entry per lane, de-duplicated by event id in a bounded window of 256, so an A, B, A replay never rings A twice). A checkpoint's view is the **union** of its lanes: ending or
resetting one lane never clears another. It is empty after a restart; the incident itself is in the ledger.

## Equipment

Three placeable blocks (creative tab: `borderlink:security_ceiling_light`, `borderlink:security_sounder`, `borderlink:security_beacon`), all **unbound by default** and silent/white/dark until explicitly bound.

* **Security ceiling light**: a slim terminal luminaire (14 x 8 x 2 px) under a sturdy ceiling, rotates in 90 degree steps. Normally a neutral-white fixture; during an incident its whole diffuser turns red and flashes bright/dim at 1 Hz
  (`flash_hz` 0.5 to 2; `steady_red` for a steady red). Its light level is a fixed 12, so the lighting engine never works per flash; the red is an emissive surface drawn by the client, so it is bright with and without a shader pack.
  Any coloured light or bloom around it is the shader's doing: vanilla lighting does not colour the room. The flash phase is derived from the **server's activation time** of the incident window (synced once, with the on/off state; no per-tick traffic) and then counted on the client's animation clock, so every light, beacon and gate LED of the same incident flashes in step and a client that joins mid-incident is right at once.
* **Combined security beacon**: a compact wall/ceiling unit with a red lens above a speaker grille. The lens is dark and the unit silent until the bound lane or checkpoint has an incident; then the lens flashes red (same phase and settings as the light) and the grille plays the alarm (same sample, beat, volume and clustering as the sounder). Same binding rules.
* **Security sounder**: a compact grille unit for walls and ceilings (the grille faces away from the surface you click). It plays the BorderLink two-tone alarm (650/900 Hz, about 0.95 s, one sample per second) from its own position;
  several sounders share the global beat and attenuate each other when clustered; `sounder_volume`, `sounder_range` (blocks) and the audio switch apply. Silence/expiry stops it promptly. Lights make no sound.

Binding (explicit, one target, no "nearest lane"): to **one gate lane** (its stable equipment id) or to **one checkpoint** (its id). A lane-bound device reacts only to its lane; a checkpoint-bound one deliberately reacts to any lane of that checkpoint.
The actor must administer the country whose **authority** runs the target (so a foreign-operated checkpoint is bound by its operator), a lane must be a registered gate in the same dimension, and the binding is re-validated every 2 seconds:
a missing gate or checkpoint leaves the device silent and shows "target missing". Copies get a fresh identity, removal forgets it, bindings persist, outputs never do.

**Screen** (the primary control): right-click any of the three devices with an empty hand. Anyone who administers something gets a screen showing what it is bound to and whether that works, buttons *Test*, *Silence*, *Reset* and *Unbind*, and paged lists of the gate lanes and checkpoints that player may bind it to (only those whose authority country they administer, lanes in the device's own dimension). The client only says which button was pressed; the server re-checks authority, distance (8 blocks), dimension and that the block is still there on every request, rate-limits them, and audits each action. Everyone else gets nothing.

Commands (operator level, supplementary; every action re-checks authority on the server and is audited):
`/borderlink security bind <devicePos> lane <readerPos> | checkpoint <id> | clear`, `status <pos>`, `test <pos>`, `silence <pos>`, `reset <pos>`.
Empty-hand right-click shows staff the binding and its status. *Test* runs one device for about four seconds and records **no** incident. *Silence* stops only the sound (the lights keep flashing until the window ends);
*reset* ends the transient output of that lane/checkpoint; neither touches the ledger, a passport decision or any acknowledgement held elsewhere.

**Redstone** (`redstone_output`, default off): a device emits 15 while its output runs, but never into a gate reader (its emergency input). Keep a device at least one block from a reader anyway.

**No sounder installed**: the lane still flashes and notifies; the reader stays silent unless `reader_fallback_sound` is on, in which case it plays the same custom cue itself, and never while a sounder serves the lane.

## Configuration (`[security]` in `borderlink-server.toml`)
`outputs_enabled` (true), `alarm_seconds` (6; 1-30), `alarm_cooldown_seconds` (10; 0-120), `flash_hz` (1.0; 0.5-2), `steady_red` (false), `pause_admissions` (true),
`sounder_volume` (1.0), `sounder_range` (24; 8-48), `reader_fallback_sound` (false), `redstone_output` (false). Incident recording and the staff notification do not depend on any of them.

## Integration contract for the operations centre (#78)

* **Single source:** the ledger. Query it with the existing `BorderLedger.query(Scope, EventQuery)` (history, with the live `Authorization.actor` / `Scope` check of the person you show it to).
* **Live follow:** `io.github.alexpitcher.borderlink.api.event.BorderEventRecordedEvent` on the Forge bus (server side). Posted from `BorderRecorder.record` **after** the ledger accepted and flushed the event, **once per event**
  (a rejected retry/replay posts nothing), independent of chat subscriptions, physical outputs, cooldown, proximity, chunk loading and alarm expiry. It carries the immutable `BorderEvent`. Listeners run on the server thread:
  be quick and never throw (exceptions are logged and swallowed).
* **Classify** with `SecurityAlarm.incidentKind(event)` (REFUSED and `wrong_holder` | `document_revoked` | `document_blacklisted`): no second set of rules.
* **Replay and retention:** the hook is not replayed after a restart; a consumer that needs history reads the ledger (bounded by the ledger's retention, `BorderRecorder.retention()`). Identities are stable: event id, attempt (transaction) id, equipment id, checkpoint id.
* **Do not** depend on `securityAlarmActive()`, `AlarmBoard`, LEDs, chat text or proximity, and never put the event's passenger/document fields in a public packet.
* **Acknowledgement** belongs to the operations centre. Remote acknowledgement or console mute never silences or clears a local alarm, and local silence/reset never acknowledges or erases anything.

## Not done / limitations
* The device screen is opened from the block, not from the BMS equipment list; there is no BMS pane listing every security device.
* The flash phase is server-derived per incident window, but each client counts it on its own animation clock, so two players can differ by the network latency.
* The alarm sample is original and synthesised (`scripts/author/sounds.py`); it has been analysed but must still be judged by ear in a client.
* A security device lists no passenger or document detail anywhere; the staff chat notification and the BMS ledger are the only places names appear, scope-checked.
