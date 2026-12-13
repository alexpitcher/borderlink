# Scanner placement review (before any further design change)

Requested: a top-down geometry preview and a real first-person screenshot from inside the closed chamber, of the booth as currently pushed on #54.

- `topdown_geometry_current.png`: drawn by `scripts/design/topdown_preview.py` from the shipped block models (travel east, one assembly). Yellow = the scanner screen's plane and facing.
- `ingame_topdown_roof_removed.png`: the same lane from the real dev client, camera straight above (perspective, roof removed for the shot).
- `firstperson_chamber_forward.png`, `firstperson_chamber_scanner_side.png`: the real player standing in the chamber (x=12.3, eye height) with the entry and exit barriers closed; `firstperson_after_tap_refused_no_passport.png` after a tap (see limits).

Finding: the current scanner is in the exit-barrier row beside the exit pier, its screen faces the lane at the barrier line, hidden behind the pier and seen edge-on from where the passenger stands. It does not face into the chamber, so the placement is wrong.
Limits: the tap in the showcase refused (red cross; the showcase player has no usable passport), so the scan animation was NOT captured; the in-game top-down is perspective, not orthographic.
Dev scenes: `BL_SCENES=chamber` in `EquipmentShowcase`.
