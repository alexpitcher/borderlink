# Overhead sign: passport category and lane number (real dev-client frames)

Captured with the dev-only showcase (`BL_SCENES=cat ... ./gradlew runClient -Pequipment`, software GL, 1280x720). Every sign here is a real
`BlockEntityCheckpointDisplay` linked to a real lane; the checkpoint, its governing country, its eligibility and the lane number are real
server-side configuration (`showcase:to_<country>` checkpoints, `/borderlink gate label`). Nothing is forced on the client. The lanes use the
original (reader beside the entrance) layout of the showcase; the sign reads the lane, not the reader's position (see GameTests for the
chamber layout).

- `sign-crops-all-countries.png`: crops, in order: FR, GB, DE, AT, BE, IE, LU wide-lane signs (3 columns), the GB single-door sign (2 columns), a closed lane (category steps aside, lane number stays), and a duplicated lane number (withheld).
- `c1_france_wide_3m.png`, `c2_united_kingdom_wide_6m.png`, `c3_gb_single_6m.png`, `c5_gb_wide_closed.png`, `c6_duplicate_number_withheld.png`: full frames.

Not captured: 10 m frames, all cardinal rotations, the chamber-reader layout with a sign, other door styles, multiplayer.

## Scope notes (review of PR #35)

- The category is the checkpoint's **configured** passport-lane filter, shown as wayfinding. It is not an enforcement claim: an open border can still admit a traveller whose document check fails (including a wrong lane); immigration logic is unchanged here.
- The lane-number duplicate check is **local and best effort**: loaded readers of the same checkpoint within 96 blocks (12 vertically). It does not prove uniqueness, ignores unloaded/farther readers, and a copied reader keeps its label. Durable ownership and a GUI belong to issue #10.
- Titles are set at 1.0 scale or larger; if "<Country> passports" is too long, the short code ("GBR passports") is used, then the plain state label. A second language is dropped before the primary shrinks; a state word too small to read is not drawn (the pictogram carries the state).

### Re-shot after review (real dev client, software GL, 1280x720)
`c1_united_kingdom_wide_3m`, `c2_united_kingdom_wide_6m`, `c2_united_kingdom_wide_10m`, `c2_france_wide_6m`, `c3_gb_single_3m/6m/10m` (standard single-door lane).

**Honest result:** the wide lane's category ("United Kingdom passports", lane number) reads at 3 m and is just legible at 6 m; at 10 m only the shape and green tile are legible. The standard single-door sign (2 columns, ~2 blocks wide) is **still not legible at 6 m** at this resolution: the physical text height is ~1.2 px there. I did not shrink the housing or invent a larger unrelated layout; the plan now never sets a title below 1.0 scale, drops the second language before shrinking, and falls back to the short code or the plain state label. Whether a larger category line on 2-column signs is wanted is a design decision for Ollie. Not verified: chamber layout with sign, all cardinal rotations, multiplayer.
