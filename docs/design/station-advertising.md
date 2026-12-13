# Station advertising

Use the existing Tianjin Metro addon to support custom station advertisements rather than inventing another block renderer. Upstream instructions: https://github.com/ZiYueCommentary/Tianjin-Metro/wiki/Create-advertisements . The wiki could not be retrieved during this pass; confirm the exact resource-pack schema against the pinned addon before implementation.

## Deliverable
Create an optional, separately installable resource pack containing original fictional commercial, tourism and railway posters, with editable source artwork and reproducible packaging. Use the upstream-supported advertisement selection workflow; no modified third-party JARs. Verify exact namespaces, file paths, dimensions and metadata against the pinned addon. Start with a small representative set; preserve existing pack assets and avoid enormous textures given #28.

## Acceptance
Test selection and rendering in a disposable station with shaders off and on, alongside MTR and BorderLink signage (#29). Record screenshots, pack versions and unsupported configurations. Confirm resource reload, multiplayer client distribution, and no mandatory server changes. Include authoring instructions and licensing/provenance. No live-world changes. Do not claim compatibility or a working resource pack until tested.

Status: implementation specification only; upstream format and in-game rendering not verified.
