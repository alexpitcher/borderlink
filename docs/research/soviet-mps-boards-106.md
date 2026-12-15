# Soviet MPS (`МПС СССР`, 1970s–1991) railway boards & USSR (`SUN`) national assets (#106)

Pre-build archival research and visual design specification for the remaining historical **Soviet Union (`SUN`)** deliverables in **#106** (the historical USSR crimson passport cover with gold state emblem and Cyrillic `СССР / ПАСПОРТ` cover lettering landed in **PR #210**).

![Side-by-side preview: SUN (MPS USSR) vs RUS (RZD)](../evidence/design-proposals/soviet-mps-assets-106.png)

## 1. Dated archival references (late Soviet period, 1970s–1991)

1. **Concourse electromechanical split-flap boards (*перекидные электромеханические табло*):**
   - **Moscow Kursky terminal (*Курский вокзал*, 1985–1986)** — *Журнал «Городское хозяйство Москвы»*, 1986 №11 (`https://pastvu.com/p/2571293`): suspended concourse timetable/information displays over the main hall using recessed dark split-flap modules with light painted Cyrillic lettering.
   - **Pragotron (Czechoslovakia) / Solari di Udine (Italy) / Informelektro (USSR) station split-flap installations (1970s–1980s)** — documented in Russian transport-engineering survey `https://metal-archive.ru/stati/8913-perekidnoe-tablo.html`: matte dark charcoal-black housing (`#151719`), recessed dark grey-black split flaps (`#212428` with horizontal centre split seam) and high-contrast reflective cream/ivory painted lettering (`#F3ECD8`) illuminated externally rather than self-luminous LEDs.
2. **Platform & concourse backlit opal-glass indicators (*световые указатели отправления поездов*):**
   - **Moscow Leningradsky terminal (*Ленинградский вокзал*, 1991, photo by Yu. Syuganov)** — `https://pastvu.com/p/2555464`.
   - **Saratov railway station (1972, photo by V. P. Chereshnev, State Museum Catalogue #52358046)** — `https://pastvu.com/p/2537205`: dark painted steel casing with warm backlit opal-glass track box (`ПУТЬ` + numeral) paired with dark schedule cells.
3. **Official USSR Ministry of Railways (*Министерство путей сообщения СССР — МПС СССР*) passenger timetable nomenclature:**
   - **1976 Jelgava–Meitene Soviet station timetable** — Wikimedia Commons `https://commons.wikimedia.org/wiki/File:Jelgava_-_Meitene_1976.jpg`.
   - **1980–1981 *Расписание движения пассажирских поездов / МПС СССР. Глав. пассажирское упр.*** (ed. B. A. Taulin, Moscow, 1980) — Russian State Library `https://rusneb.ru/catalog/000199_000009_010471900/`.
   - **1987 MPS USSR service timetable (*Служебное расписание движения пассажирских поездов с 31 мая 1987 г.*)** — `https://www.kupsilla.ru/rail2.htm`.
   - Period column headings: `МПС СССР`, `ОТПРАВЛЕНИЕ ПОЕЗДОВ` / `ПРИБЫТИЕ ПОЕЗДОВ`, `№ ПОЕЗДА`, `СТАНЦИЯ НАЗНАЧЕНИЯ` / `СТАНЦИЯ ОТПРАВЛЕНИЯ`, `ОТПРАВЛ.` / `ПРИБЫТИЕ`, `ПУТЬ`, `ПРИМЕЧАНИЕ` (`ПО РАСПИС.`, `ПОСАДКА`, `ОПОЗД. +N М`).

## 2. Proposed implementation scope (awaiting preview sign-off)

- **`resourcepacks/borderlink-pids` (`layout: "mps"` in `board.js` + `SUN` presets in `scripts/pids/build_pack.py`):**
  - Adds `borderlink_board_sun`, `borderlink_arrivals_sun`, `borderlink_concourse_sun`, and `borderlink_concourse_arrivals_sun` while leaving all modern `RUS` (`layout: "rzd"`) presets untouched.
  - **Concourse (`drawMpsWide`):** charcoal split-flap cabinet (`#151719`), Soviet crimson header frieze (`#8A1B18`) with gold keyline and framed `МПС СССР` badge (`#D9A938`), split-flap 24-hour clock, slate column header bar (`#25282D`), and per-cell recessed split-flap windows (`#212428` with mid-split seam `#0F1113`) in warm ivory (`#F3ECD8`) and amber (`#F2BE4B`). Uses strictly live MTR/JCM `ArrivalWrapper` fields (no fabricated categories, origins, or delays).
  - **Platform (`drawMpsPlatform`):** warm backlit opal-glass `ПУТЬ` lantern box (`#EFE1B6` with dark stencil numeral when all listed services share one platform) + 2–3 split-flap rows.
- **`resourcepacks/borderlink-totems` (`scripts/totems/build_pack.py`):**
  - Adds `borderlink_totem_su_welcome` and `borderlink_totem_su_border` (`#5A1519` crimson-oxide panel, `#E6B83A` gold trim, `Flag.EMBLEM` USSR canton flag, `Добро пожаловать в СССР` / `Пограничный контроль СССР`).
- **`resourcepacks/borderlink-sign-objects` & `resourcepacks/borderlink-mtr-signs`:**
  - Adds `su` static wayfinding gantries, blades, directory rows, tiles, and 4×2/6×3 welcome wall panels (`#5A1519` + `#E6B83A` gold bar), plus MTR sign entries (`welcome_ussr`, `ussr_border`, `soviet_passports`).
