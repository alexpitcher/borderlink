# AI-generated icon sheet (`sheet.png`)

- What: one 1254x1254 sheet of station / border pictograms (passports with national flags, gates, arrows, train, platform sign, globe, clock, flags).
- Origin: generated with ChatGPT by the project owner (Ollie) and supplied to the implementation agent in a chat session on 2026-12-13 as "your new icons".
  The generating prompt was not provided.
- Rights: **not established.** AI-generated output; the maintainers have not stated a licence for it, and the repository has not chosen a licence.
  Whether it may be redistributed (including inside the MTR sign pack) is a maintainer decision. It is committed unmodified as the editable source.
- Use: `scripts/mtr_signs/build_pack.py` cuts the icons out by position (see `ICON_CELLS`) and removes the navy background.
  The flags are small stylised drawings, not authoritative flag artwork.
- The older CC0 pictograms in `assets-src/symbols` remain for the in-game screens; only `passport_scan` is still taken from there for the MTR signs (the sheet has no scan icon).
