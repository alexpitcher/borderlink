# Soviet Union (SUN) station boards, totems and signs (#106)

Delivered for the historical Soviet Union (`SUN`), selectable independently of Russia (`RUS`), whose boards, signs and totems are unchanged. The passport cover is in #135 / #210.

![Owner-approved preview: SUN (left) against RUS (right)](../evidence/design-proposals/soviet-mps-assets-106.png)

The preview above was approved before building. What shipped follows it, with two changes: the concourse board shows four rows (not five) at 186 x 60 so the text stays legible, and the pictograms and flags are drawn from the repository's own sources.

## Period chosen

Late Soviet, about the 1970s to 1991: the Ministry of Railways (МПС СССР) era, with the RZD-era (2013) layout kept entirely separate.

## What the sources support, and what they do not

This is the honest evidence record. Several things the owner asked to be checked were **not** found documented, and the design says so rather than inventing a source.

| Question | Evidence found | Reading |
|---|---|---|
| Were electromechanical **split-flap** boards (*перекидное табло*) the normal way to show train departures in large stations of this era? | [ru.wikipedia, Перекидное табло](https://ru.wikipedia.org/wiki/Перекидное_табло): used "often at stations to show arriving and departing trains", reflected-light, lit by a lamp in the dark; makers named are Solari (Italy) and Pragotron (Czechoslovakia). [metal-archive.ru](https://metal-archive.ru/stati/8913-perekidnoe-tablo.html) repeats the same text. | Supported **in general**. |
| Is a split-flap board documented in a **specific dated Soviet station**? | None located and inspected in this work. The search returned printed timetables and station photographs that do not show a board clearly. | **Not documented.** The split-flap look is a judgement about the period format, not a copy of one station's board. If an archival photograph shows a different technology at a station, the layout should follow that photograph. |
| Illuminated / backlit track and direction indicators | VNIITE's early-1970s project for Soviet stations ([sazikov.livejournal.com/37273](https://sazikov.livejournal.com/37273.html), authors N. Belyaeva, N. Glubokova, V. Dolzhenkov, O. Filenkov; lit indicators by L. Popkova) names *указатели*, *табло*, *схемы* and *светящиеся указатели* as the station's visual information, and reports that Moscow stations used inconsistent colours and typefaces. | Supported that **lit indicators existed** in the period. The opal-glass «ПУТЬ» lantern is a plausible rendering, not a copy. |
| Column wording | Printed MPS timetables: *Расписание движения пассажирских поездов*, ed. B. A. Taulin, МПС СССР, 1980–81 ([rusneb.ru](https://rusneb.ru/catalog/000199_000009_010471900/)); the 1976 Jelgava–Meitene timetable ([Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Jelgava_-_Meitene_1976.jpg)); the 1987 service timetable index ([kupsilla.ru](https://www.kupsilla.ru/rail2.htm)). | Supports the terminology (train, destination, departs/arrives, track, remarks). Whether a station board used exactly these headings is not shown. |
| Colour scheme | None documented. | The dark housing, crimson header and gold rule are a design choice that matches the passport cover (#135) and the totems; they are **not** claimed as period-accurate. |

Not done: native-speaker review of the Russian wording; a documented photograph of one Soviet station board to match against.

## Implementation

- **Boards (`resourcepacks/borderlink-pids`):** `layout: "mps"` in `board.js`, with a `SUN` theme and the usual departures, arrivals and concourse presets. Live MTR/JCM data only: the remarks cell is empty when MTR gives no basis, there is no train category, and the origin column appears only when every visible row has a provable origin.
- **Totems (`resourcepacks/borderlink-totems`):** `su_welcome` and `su_border`, a dark crimson panel with a gold keyline and the game's own Soviet flag. The flag's emblem mask is read from `Flag.java` by the generators, so it is defined once.
- **Sign objects (`resourcepacks/borderlink-sign-objects`):** a ninth palette `su` across every family: 74 more objects, 666 in total.
- **MTR signs (`resourcepacks/borderlink-mtr-signs`):** `soviet_passports`, `welcome_ussr` and `soviet_border` in the four language orders, 702 entries in total.
