# Recessed scanner in the chamber-side wall

Real singleplayer client frames (software GL, `EquipmentShowcase`, scene set `chamber`, `BL_VIEW=close|wide`). The player stands inside the closed chamber of bank lane 2
(`showcase:to_germany`, which accepts the Borealis passport the showcase issues), right-clicks (taps) the reader and watches the scan.

- `close_*`: passenger turned to the scanner. `c4` ready ("Present passport", red strips = barriers closed), `c5`-`c16` passport laid on the pad, "Look at the camera", amber strips on both barriers while checking.
- `wide_*`: passenger looking diagonally, scanner and closed exit barrier in one frame; `wide_c1_topdown` is the roof-off view of the bank.

Not captured: the exit barrier opening after verification (the capture window ended while the check was still running; software-GL frame timing). Not verified: mirrored (DOORS_LEFT=false) lane, multiplayer, human review.
