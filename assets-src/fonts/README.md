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
