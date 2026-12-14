# Immigration officer skin: provenance

`src/main/resources/assets/borderlink/textures/entity/immigration_officer.png` and its four alternate appearances `immigration_officer_1..4.png` (the same uniform with a different skin, hair and eye palette, chosen per booth by its administrator) (64x64 RGBA) are original work, drawn
pixel by pixel by `scripts/author/officer_skin.py` for this project and released under the repository's MIT licence.
No Mojang, third-party or scraped skin/texture was used or traced; the villager-style nose box and the player-skin
layout are only UV conventions. The palette (navy tunic, teal/gold accents) is chosen to match the booth desk.

The output is deterministic (fixed seed): regenerate with

```
pip3 install Pillow
python3 scripts/author/officer_skin.py
```

UV layout (classic 64x64, 4 px arms): head 0,0; hat 32,0; body 16,16; jacket 16,32; right leg 0,16; right pants 0,32;
right arm 40,16; right sleeve 40,32; left leg 16,48; left pants 0,48; left arm 32,48; left sleeve 48,48. The villager
nose is a 2x4x2 box unwrapped at 24,0 (top 26,0; bottom 28,0; right 24,2; front 26,2; left 28,2; back 30,2). All other
texels are transparent.

## Booth textures

`textures/block/booth_desk.png`, `booth_counter.png`, and `booth_cubicle.png` (desk, counter section, glazed screen, cabin walls, canopy; the cabin is painted on the e-gate booth's sheet, `booth.paint`) are likewise
original, procedurally drawn by `scripts/author/booth_desk.py`, `booth_counter.py`, `booth_cubicle.py` and the shared `booth_style.py` under the repository's MIT
licence; no third-party or Mojang art is used. Regenerate the sources with those modules (see `assets-src/README.md`), then run
`python3 scripts/fix_coplanar.py <name>.bbmodel` and `python3 scripts/export_assets.py`.

The airport-style design was prompted by a reference photograph of a real booth, used only as a visual guide to the general look (steel
frame, frosted lower glass, clear upper glass, black sign band with a yellow pictogram). Nothing was traced or copied: the pictogram and
the 5x7 pixel font in `booth_style.py` are drawn from scratch in code.
