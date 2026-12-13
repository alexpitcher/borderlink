# International Railway Expansion — station symbols v1.0

Original editable pictograms for Claude and Alex’s AI. Created for the station PIDS / signage workstream. **Asset handoff only**, not a drop-in Minecraft resource pack; no MTR/JCM code, logo, font or third-party artwork is included. No modifications to trains or BorderLink.

## Files
- `source-svg/`: editable 32-unit SVG artwork. Recolour the root `color` attribute.
- `png/white/32` and `/64`: transparent LCD symbols.
- `png/amber/32` and `/64`: British LED-style symbols.
- `png/dark/32` and `/64`: light-background signage.
- `png/status/32` and `/64`: selected semantic status colours (green/amber/red/blue/neutral).
- `manifest.json`: stable symbol IDs, descriptions, paths and colours.
- `preview.png`: contact sheet.

## Integration notes
Use the existing MTR/JCM supported signage and PIDS mechanisms. Copy the desired PNGs into the existing resource pack namespace and register or render them using the actual pinned version's documented API. Keep IDs stable and namespaced, e.g. `ire:icons/train`. Example path only: `assets/ire/textures/icons/train.png`. The exact registration and draw calls must be verified against MTR 4.0.5 / JCM 2.3.0. Do not replace native signs or add a Java dependency merely for these symbols. Keep SVG originals outside shipped assets if unnecessary. Transparent PNG, square aspect, nearest-neighbour sampling where supported. Try 32 px for compact signs and 64 px for larger displays; verify readability in game.

Use white for French/German/Austrian/Belgian/Luxembourg/Irish LCD boards, amber for British LED. Colour is never the sole indication of a service status: use localized text beside icons. An arrival estimate is not proof of boarding, cancellation or a platform change. Only show state-specific icons when backed by verified service data; otherwise show schedule/unknown status. Wayfinding signs can use static icons with bilingual labels independently of live data. No MTR or real railway operator logo included. No official compliance or accessibility-standard certification is claimed.

All pictograms are original simple geometry authored for this handoff; no copied third-party icon pack. Review visuals and licensing alongside the project before redistribution. Suggested asset terms: CC0-1.0 dedication to the extent permitted; see LICENSE.txt.
