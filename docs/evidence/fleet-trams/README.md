# Nottingham Citadis 302 tram: real-client evidence (#79)

Minecraft 1.20.1, Forge 47.4.28, MTR 4.0.5, Java 17, Mesa llvmpipe, Core jump box, 16 December 2026. Only `borderlink-fleet` enabled. A dev-only fixture builds a depot siding and two MTR platform tracks, sets the five-car consist (Forwards, Intermediate, Centre, Intermediate, Backwards), deploys it and screenshots it.

| Check | Result |
|---|---|
| MTR client registry | `BorderLink fleet: 14` (10 from #206 plus the tram's 4); `declared ids checked: 14; missing: 0` |
| The tram in service, stopped at the platform | all five modules, in order, joined by bellows, the pantograph on the centre module, a white cap at each end: `tram-in-service-side.jpg`, `tram-in-service-above.jpg` |
| Cab module in the client | the raked nose, wraparound cab window, lit interior and side display, and the single-leaf cab door: `tram-cab-in-client.jpg` |
| Doors | MTR reported the doors opening at the platform stop (`doors opening` logged twice). The close-up is of the cab door in a moving frame; I did not capture a close-up of the intermediates' bi-parting doors open at a stop |
| Design preview | `tram-design-v3.jpg` |

Not checked in a client: tight curves (articulation gaps at the joints); riding inside; night lighting (#196).

One thing I could not explain: in two frames taken while the tram was still far out, only the first module was drawn, with the bellows end-face of that module visible where the next module would be. Once the tram was stopped, all five modules were present in every frame. I suspect MTR's occlusion culling on distant cars, but did not prove it.
