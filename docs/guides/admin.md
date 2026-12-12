# Administrator guide (prototype)

All commands need permission level 2. A GUI dashboard is planned; commands are the interim setup path.

## Quick start
1. `/borderlink example import` — adds the fictional countries Aurelia and Borealis and four lanes.
2. Build a lane facing the direction of travel: **door – chamber (1–6 free cells, 2 high) – door**, same facing and width. Place the **Gate Reader Pedestal** beside the first door. Sneak + empty-hand right-click flips which side the doors are on; `/borderlink gate width <pos> 2` makes an accessible lane (2 door blocks per side).
3. `/borderlink bind gate <readerPos> <checkpointId>` and `/borderlink bind kiosk <kioskPos> <countryId>`.
4. `/borderlink gate info <pos>` shows binding, phase and why a lane is invalid.

## Operating
- Emergency: power the reader with redstone — both doors open until unpowered. `/borderlink gate reset <pos>` releases anyone inside through the entry.
- Breaking the reader opens both doors (fail-open).
- `/borderlink passport issue|revoke|info <player>`, `/borderlink crossings`.

## Configuration (`<world>/serverconfig/borderlink-server.toml`)
Gate timings in ticks, crossing-record retention (count and age), terminal languages and order (default `fr_fr`, `en_us`; `de_de` available).

## Data and recovery
- Stored in `<world>/data/borderlink.dat`, written atomically with a `.bak` of the last good version; a damaged file is restored from the backup (the damaged one is kept as `.corrupt-<time>`); a file from a **newer** schema stops the server from starting rather than being overwritten.
- Records hold only the player UUID, last-seen name, passport id/serial and crossing facts. No IPs, no real identity data.

## Known limits
No GUI editor yet; definitions can be imported or replaced but not individually edited in game. Visa support, territory map and BMS are separate work packages.
