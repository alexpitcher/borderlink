# Administrator guide

Everything below is done in game, on the **Country Administration table** (craft/get it from the creative tab *BorderLink*; right-click opens the dashboard). Commands still exist for scripted setups and recovery; the dashboard is the primary path.

## Who may do what
| Who | May |
|---|---|
| Operators (permission level 2, or single-player owner with cheats) | everything: add/remove countries, edit any territory, appoint administrators |
| A country's **administrator** (appointed in *Edit country → Administrators*) | edit *that* country's details, its zones, and the settings of gates in or foreign-controlled for it; see the other countries read-only |
| Everyone else | can open the table and look, nothing is saved |

Permissions are checked on the server for every change; a client that sends a forbidden edit gets a refusal message and nothing changes. An administrator can only be appointed from the players currently online, by an operator.

## Quick start (three countries)
1. Right-click the table. **+ Add country** lists the bundled countries (France, Germany, United Kingdom, Ireland, Belgium, Luxembourg, Austria, plus anything a datapack or addon adds). **New custom country…** makes your own: name, code, colour, flag (stripes, cross, or crossed-stripes), languages in order of preference, passport rules and who may enter.
2. Select a country, drag on the map to **draw a zone** for it. Drag a zone's edge or corner to **resize**, drag its middle to **move**, *Remove zone* to delete. Overlaps between countries are refused with a reason.
3. Nothing is saved until you press **Save**. **Cancel** discards. If someone else changed the same thing while you were editing, the **Conflicts** button turns red and lists each clash: *Keep mine* or *Use theirs*. Save is blocked until every clash is resolved.
4. Place gates and kiosks anywhere inside a country. Kiosks belong to the country they stand in and issue **that country's** passport. A gate completely inside one country needs a direction: open **Equipment**, pick the gate, and choose *arrivals into / departures from* this country and the country travellers come from or go to. The gate then inherits its look, languages and border authority. **A new gate beside gates that are already set up needs no setting up:** when every set-up gate within 24 blocks in the same country agrees (same direction, same foreign country, same authority) the new gate takes it automatically (recorded in the audit log as "BorderLink (automatic)"). The lane rule (all passports / nationals / accessible) is never inherited. If those gates disagree, or none is set up, the gate waits for you as before.
   **Shortcut:** an administrator who right-clicks a gate's reader with an empty hand (while the gate is not set up yet) who administers the country the gate stands in (or an operator) gets that gate's setup screen directly; anyone else just taps the gate as before; `/borderlink gate setup <pos>` opens it for any gate. The gate still has to stand inside a country zone, and at least two countries must exist.
5. A gate that has not been directed stays safely disabled and shows the display of the country it stands in. Copying a gate (`/clone`, structure paste) gives the copy its own identity and the same disabled state — it never operates under the original's settings.

## Map layers
**Layers** switches each layer on or off independently: terrain, coordinate grid, country territory, gates and kiosks and — only when Minecraft Transit Railway 4.x is installed — MTR stations, MTR routes (in their own colours, following the real track) and MTR rails. Without MTR the same map works with those three entries absent. MTR sends its network to each client only for the area around the player; BorderLink draws exactly what MTR has sent, so distant lines appear as you travel there. See [ADR 0006](../adr/0006-mtr-map-integration.md).

## Languages, flags and passport cover design
A country's languages are shown on its readers and kiosks in the order you set (France: French then English; Germany: German then English; United Kingdom: English; Russia & Soviet Union: Russian then English). Terminal text ships in English, French, German and Russian; another language code falls back to English for any missing line until a resource pack supplies `<code>_<code>.json` terminal strings.

In **Edit country → Passport** (or under `"passport": { ... }` in a datapack preset JSON), a country's passport cloth cover and front-cover foil typography are decoupled from its map zone colour (`colour`):
- `cover_colour` (`#RRGGBB`, optional): cloth cover & booklet binding colour (defaults to `colour` when omitted or reset via *Use map colour*).
- `header` / `title` / `word` (optional strings): top overline (e.g. `UNION EUROPÉENNE`, `СОЮЗ СОВЕТСКИХ`), main issuer title (e.g. `RÉPUBLIQUE FRANÇAISE`, `СССР`), and foot document word (`PASSEPORT`, `ПАСПОРТ`).
- `emblem` (`flag`, `crest`, `soviet`, or `harp`) and `biometric` (`true`/`false` e-passport chip mark). Existing issued passports remain valid unchanged.

## Adding countries without code
Drop a JSON file at `data/<namespace>/borderlink/presets/<name>.json` in a datapack (same format as the files in `src/main/resources/data/borderlink/borderlink/presets/`); `/reload` and it appears in **+ Add country**. Addons can register presets and equipment types with `RegisterCountryPresetsEvent` / `RegisterEquipmentTypesEvent`.

## Why isn't my gate working?
Right-click a gate that is not working (as an administrator): instead of a bare "unavailable" you get a short report in chat, most serious first, each problem with the one thing to do about it. `/borderlink gate info <pos>` prints the same report for any gate. It says, for example, that the doors and reader do not form a complete lane (and why), that the gate stands outside every country, that it still needs a direction, that it is bound by hand to a checkpoint that does not exist, that it is out of service, or that it is not in a facility. A gate with nothing wrong ends with a line saying what it does ("Working: Borealis to Aurelia, run by Aurelia") and whether it is bound by the territory map or by hand. Players who are not administrators see only the public status on the gate.

## Operating
- Emergency: power the reader with redstone — both doors open until unpowered. `/borderlink gate reset <pos>` releases anyone inside through the entry.
- Breaking the reader opens both doors (fail-open).
- `/borderlink passport issue|revoke|info <player>`, `/borderlink crossings`, `/borderlink gate info <pos>`.
- **Opening hours:** `/borderlink gate schedule <pos> <open> <close>` (for example `08:00 20:00`; `20:00 06:00` runs past midnight), `/borderlink gate schedule <pos>` to show them and `... clear` to remove them. Times are the **game clock** (the Minecraft day starts at 06:00, noon is 12:00, midnight 00:00). Outside its hours the gate is out of service the same safe way an administrator's closure is (doors shut when it is empty; anyone already inside can leave, the entry opens for them), shows "Closed (outside opening hours)", and the passenger lane guide lists it as closed. An administrator's own closure or maintenance always takes precedence over the hours; the hours only close an otherwise open gate. Changes are written to the audit log, and survive restarts. The same can be done from the **Border Management** screen (**Checkpoints** tab): select a gate, type the open and close times (`HH:MM`) and press *Set hours* (or *Clear hours*); the selected gate's current hours are listed under it.
- `/borderlink example import` still adds the fictional Aurelia/Borealis example for scripted tests.

## Configuration (`<world>/serverconfig/borderlink-server.toml`)
Gate timings in ticks, crossing-record retention (count and age), default terminal languages for unassigned equipment.

## Data and recovery
- Stored in `<world>/data/borderlink.dat`, written atomically with a `.bak` of the last good version; a damaged file is restored from the backup (the damaged one is kept as `.corrupt-<time>`); a file from a **newer** schema stops the server from starting rather than being overwritten.
- Records hold only the player UUID, last-seen name, passport id/serial and crossing facts. No IPs, no real identity data.

## Known limits
See `docs/evidence/dashboard/README.md` for what was and was not verified. Visa/treaty rules, customs and BMS are separate work packages.
