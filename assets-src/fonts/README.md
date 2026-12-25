# Signage typeface

`Barlow-SemiBold.ttf` — Barlow SemiBold, © 2017 The Barlow Project Authors (https://github.com/jpt/barlow), licensed under the SIL Open Font License 1.1 (`OFL-Barlow.txt`).

- Source: https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-SemiBold.ttf (fetched 2026-12-13), unmodified.
- SHA-256: `86577cb32f8abe3673db53ca0f4221e6856751a4f6730c867e00f720f8bb1fc5`
- Used at runtime through the vanilla font system (`assets/borderlink/font/signage.json`, type `ttf`) for the overhead checkpoint display, so every language in the game's Unicode range renders without a custom glyph atlas. The font file is bundled unmodified and is not sold on its own, as the OFL requires.
- Also used at build time for the operator wordmarks on the Class 196 and 197 (`scripts/fleet/civity.py`).
- Chosen for a clear, slightly condensed transport-signage character (it was designed around highway/railway-style lettering). Replaceable: change `signage.json` only.

## Cyrillic: PT Sans Bold

`PTSans-Bold.ttf`: PT Sans Bold, © 2010 ParaType Ltd., licensed under the SIL Open Font License 1.1 with Reserved Font Names "PT Sans" and "ParaType" (`OFL-PTSans.txt`).

- Source: https://raw.githubusercontent.com/google/fonts/main/ofl/ptsans/PT_Sans-Web-Bold.ttf (fetched 2026-12-14), unmodified, renamed only.
- SHA-256: `3128bd5ecf01816e59a23d54c57a7a6b14615b07db53ff277c77376010265b05` (OFL text: `2758cf7a872827f39661cf8cc24188113c030447aefb5ca7145993650076ca8c`).
- Used only at build time, to draw the Russian lettering of the Russia national totems (`scripts/totems/build_pack.py`); Barlow has no Cyrillic glyphs. Designed by ParaType for Russian public use. Since Stage 4b the PIDS pack (`resourcepacks/borderlink-pids/assets/borderlink_pids/fonts/ptsans-bold.ttf`, with `OFL-PTSans.txt` beside it) also ships it unmodified, for the Russian text of the large boards; Barlow SemiBold ships there the same way (`barlow-semibold.ttf`, `OFL-Barlow.txt`).

## Eurostar wordmark: Playfair Display Italic

`PlayfairDisplay-Italic.ttf`: Playfair Display Italic (variable weight), © 2017 The Playfair Display Project Authors (https://github.com/clauseggers/Playfair-Display), licensed under the SIL Open Font License 1.1 with Reserved Font Name "Playfair Display" (`OFL-PlayfairDisplay.txt`).

- Source: https://raw.githubusercontent.com/google/fonts/main/ofl/playfairdisplay/PlayfairDisplay-Italic%5Bwght%5D.ttf (fetched 2026-12-15), unmodified, renamed only.
- SHA-256: `a5e26dc5e2e77fb2803a0bf02fd4f81ee136ec8dea863ccdb0c59a263b21378b` (OFL text: `566be814f8e96e93dfa16101331557eb6b5467e9e03f627c0910fe93ca12300e`).
- Used only at build time, at its SemiBold Italic instance, to draw the lowercase "eurostar" wordmark on the e320 (`scripts/fleet/e320.py`). Eurostar's own typeface is proprietary; this is the closest openly licensed high-contrast italic. The font file is not shipped in any pack.

## Station boards

The real operators' typefaces are commercial or proprietary, so each country's placeable boards use the closest openly licensed one. All are SIL Open Font License 1.1, unmodified, renamed
only, taken from the `@expo-google-fonts` npm packages (fetched 2026-12-25), shipped as `assets/borderlink/font/board_*.ttf` with their licences in the jar's `META-INF`.

| File | Shipped as | Typeface | Source package | SHA-256 | Used for |
|---|---|---|---|---|---|
| `Inter-SemiBold.ttf` (`OFL-Inter.txt`) | `board_uk.ttf` | Inter SemiBold, © 2020 The Inter Project Authors (https://github.com/rsms/inter) | `@expo-google-fonts/inter` 0.4.3 | `f30e9d2574c3bec5144347ff965f9841c8f06857f0b7383000f8c9489a161841` | the British boards. British railway signs use Rail Alphabet, which is not openly licensed; both are Helvetica-like grotesques |
| `NunitoSans-Bold.ttf` (`OFL-NunitoSans.txt`) | `board_sncf.ttf` | Nunito Sans Bold, © 2016 The Nunito Sans Project Authors (https://github.com/Fonthausen/NunitoSans) | `@expo-google-fonts/nunito-sans` 0.4.2 | `484d8229d8aed92ff490771790563645426eac9a10de9904e3b0a5262421fa8a` | the French national boards, in place of the commercial Avenir |
| `Hind-SemiBold.ttf` (`OFL-Hind.txt`) | `board_paris.ttf` | Hind SemiBold, © 2014 Indian Type Foundry (info@indiantypefoundry.com) | `@expo-google-fonts/hind` 0.4.1 | `58a5724bbb2c295be58abb62d795a7dc5236fb926d111e144531391d0928640e` | the Paris boards, in place of the proprietary Parisine |
| `FiraSans-SemiBold.ttf` (`OFL-FiraSans.txt`) | `board_de.ttf` | Fira Sans SemiBold, © 2012-2015 The Mozilla Foundation and Telefonica S.A. | `@expo-google-fonts/fira-sans` 0.4.1 | `1352f54dafec54419303fd4e55bc4d2aad4379f5105122f78034ddb48499e1d1` | the German and Berlin boards, in place of the proprietary DB Type |
