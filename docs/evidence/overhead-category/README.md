# Overhead sign: passport category and lane number (real dev-client frames)

Captured with the dev-only showcase (`BL_SCENES=cat ... ./gradlew runClient -Pequipment`, software GL, 1280x720). Every sign here is a real
`BlockEntityCheckpointDisplay` linked to a real lane; the checkpoint, its governing country, its eligibility and the lane number are real
server-side configuration (`showcase:to_<country>` checkpoints, `/borderlink gate label`). Nothing is forced on the client. The lanes use the
original (reader beside the entrance) layout of the showcase; the sign reads the lane, not the reader's position (see GameTests for the
chamber layout).

- `sign-crops-all-countries.png`: crops, in order: FR, GB, DE, AT, BE, IE, LU wide-lane signs (3 columns), the GB single-door sign (2 columns), a closed lane (category steps aside, lane number stays), and a duplicated lane number (withheld).
- `c1_france_wide_3m.png`, `c2_united_kingdom_wide_6m.png`, `c3_gb_single_6m.png`, `c5_gb_wide_closed.png`, `c6_duplicate_number_withheld.png`: full frames.

Not captured: 10 m frames, all cardinal rotations, the chamber-reader layout with a sign, other door styles, multiplayer.
