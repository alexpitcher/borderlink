# Signage typeface

`Barlow-SemiBold.ttf` — Barlow SemiBold, © 2017 The Barlow Project Authors (https://github.com/jpt/barlow), licensed under the SIL Open Font License 1.1 (`OFL-Barlow.txt`).

- Source: https://raw.githubusercontent.com/google/fonts/main/ofl/barlow/Barlow-SemiBold.ttf (fetched 2026-12-13), unmodified.
- SHA-256: `86577cb32f8abe3673db53ca0f4221e6856751a4f6730c867e00f720f8bb1fc5`
- Used at runtime through the vanilla font system (`assets/borderlink/font/signage.json`, type `ttf`) for the overhead checkpoint display, so every language in the game's Unicode range renders without a custom glyph atlas. The font file is bundled unmodified and is not sold on its own, as the OFL requires.
- Chosen for a clear, slightly condensed transport-signage character (it was designed around highway/railway-style lettering). Replaceable: change `signage.json` only.

## Cyrillic: PT Sans Bold

`PTSans-Bold.ttf`: PT Sans Bold, © 2010 ParaType Ltd., licensed under the SIL Open Font License 1.1 with Reserved Font Names "PT Sans" and "ParaType" (`OFL-PTSans.txt`).

- Source: https://raw.githubusercontent.com/google/fonts/main/ofl/ptsans/PT_Sans-Web-Bold.ttf (fetched 2026-12-14), unmodified, renamed only.
- SHA-256: `3128bd5ecf01816e59a23d54c57a7a6b14615b07db53ff277c77376010265b05` (OFL text: `2758cf7a872827f39661cf8cc24188113c030447aefb5ca7145993650076ca8c`).
- Used only at build time, to draw the Russian lettering of the Russia national totems (`scripts/totems/build_pack.py`); Barlow has no Cyrillic glyphs. Designed by ParaType for Russian public use. The font file itself is not shipped in any pack.
