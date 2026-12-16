# Russia preset (14 December 2026, #106)

`borderlink:russia`: Russia, demonym Russian, code RUS, languages Russian then English, white-blue-red horizontal flag, the same
ordinary Passport Control defaults as every bundled preset (open entry, own nationals admitted, self-service passports). No
real-world entry rules. Russian text (`assets/borderlink/lang/ru_ru.json`) covers what a passenger sees: reader and kiosk screens,
denials, the overhead sign, the booth sign, the welcome line and the passport booklet's field names. Everything else (administration
screens, Border Management) falls back to English, as for any country language without a full file.

Real client on the Core jump box (Minecraft 1.20.1, Forge 47.4.28, Mesa llvmpipe), `EquipmentShowcase` with Russia added in a
disposable copy, the wide lane branded with the Russia look:

| Reader, Russian | Reader, English | Overhead sign (RU panel) | Flag poles |
|---|---|---|---|
| ![ru](reader_ru.png) | ![en](reader_en.png) | ![overhead](overhead_ru.png) | ![flags](flag_row.png) |

The reader alternates Russian and English. Cyrillic is drawn with Minecraft's own glyphs: the signage font (Barlow) has no Cyrillic,
so the font provider falls back, legibly but in a different style from Latin text. Not reviewed by a native speaker.

## Soviet Union (historical, `borderlink:soviet_union`)

The Soviet Union is a separate, independently selectable historical jurisdiction (code `SUN`), not Russia renamed. It uses Russian and English, and the same ordinary Passport Control defaults as every bundled preset, with no real-world entry rules.

Its flag uses a new `canton` flag pattern: a plain field with the emblem in the upper hoist. The emblem is a 16×16 mask defined once in `Flag.EMBLEM` and drawn by every flag renderer: cloth, screens, the dashboard and the passport item.

![flag raster: full size and at 48×24](sun_flag_raster.png)

Delivered since: the era-specific Soviet passport cover (#135, #210); the MPS-era station boards, Soviet totems and signs (#106, see `docs/guides/station-boards.md`, `docs/guides/national-totems.md` and `docs/guides/sign-objects.md`).
