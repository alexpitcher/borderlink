# Fleet originals: real-client evidence (#79)

Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Java 17, Mesa llvmpipe, Core jump box, 15 December 2026. Only `borderlink-fleet` enabled (plus vanilla and mod resources). A dev-only fixture builds a depot siding and two MTR platform tracks (platform edge `mtr:platform`), sets a 4-car consist on the siding, generates and deploys it, and screenshots it at the depot and in service.

| Check | Result |
|---|---|
| MTR client registry | `BorderLink fleet: 10`; `declared ids checked: 10; missing: 0` |
| e320 at the depot (Forwards, Pantograph, Trailer, Backwards) | livery, both noses, branding on each side, wheels on the rail: `e320-consist-depot.jpg`, `e320-cab.jpg`, `e320-side-branding.jpg` |
| e320 in service, both directions, 60 frames | no stray geometry (`e320-in-service-bellows.jpg`). Before the fix, MTR's gangway connector drew a dark slab from the leading cab across the track in reverse (found by giving the connector a magenta texture); bellows are now modelled and the connector is off |
| Class 196 in service (Forwards, 2 Intermediates, Backwards) | doors open at each platform stop (`doors opening` logged three times); `class196-doors-sequence.jpg` is 12 frames 0.4 s apart: both leaves part to the full opening, close, and the train departs |
| Bellows between Class 196 cars | `class196-bellows.jpg` |
| Design preview (the owner approved v2) | `civity-design-v2.jpg` |

Door direction: the first door run showed bi-parting leaves closing onto each other; MTR loads OBJ models turned about y, so `doorZMultiplier` is negated in `trainlib.model_properties`, fixed and re-verified above.

Not checked in a client: the Class 197 (same generator and code path as the 196; covered by the registry check and `build.py --check`), the e320's door animation, riding inside, night lighting (#196).
