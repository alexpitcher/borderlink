# Checkpoint cohesion pass: four adjacent chamber-layout lanes (real dev client)

`before_*` / `after_*` pairs of the same camera positions (dev-only `EquipmentShowcase` scene set `bank`: four adjacent lanes built with the
real `LaneAssembler`, readers inside the chamber, side panels placed by `BlockEntityGateReader.sealSides()`, pitch 2; software GL, 1280x720). Command: `BL_SCENES=bank BL_BANK_KIND=0 ... ./gradlew runClient -Pequipment` (see docs/guides/testing.md).

What changed (visual only, `scripts/design/slim_pass.py` on the Blockbench sources, then `scripts/export_assets.py`):
- Glass partition: **not changed** (it remains its own block; only the gates and reader are restyled). The `after_` frames were re-shot on current main; the `before_` frames predate it, so their partitions differ from main's.
- Gate housings (standard, compact, premium, wide): 40% shallower along the lane, front/back ribs removed, cap overhang trimmed to the post,
  indicator lenses follow.
- Reader: slimmer plinth, cabinet and deck; the head/screen and the deck-pad overlay are untouched.
Unchanged: gate logic, animations, leaves, all collision shapes except the reader's (trimmed 1.2 px/0.8 px to stay inside the visible hardware, as `EquipmentShapesTest` requires), passage widths.

Not done / honest limits: the reference screenshot mentioned in the request was not visible to me; I worked from the written list. Only the standard
door kind was re-shot in a bank (compact/premium/wide share the same transform but were not photographed assembled). The pane now sits at the
centre of its side cell, so a ~0.5-block gap remains between a door housing and the nearest glass wall; closing it needs a pane offset
(new block state and collision), which I did not do. The reader head is still a large wedge. No multiplayer check.
