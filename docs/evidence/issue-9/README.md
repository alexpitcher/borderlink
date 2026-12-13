# Issue #9 evidence: real-client screenshots

Produced by `./gradlew runClient -Pequipment` (dev-only `EquipmentShowcase`) under Xvfb with Mesa software rendering, Forge 1.20.1-47.4.28.
1280x720 JPEG copies of the PNGs the client wrote. They come from software rendering at low frame rates, so animation frames are indicative
(door duration slowed to 4 s for the `e11`-`e14` sequence, which drives the real state machine with a real tap).

- `e01`-`e07`: wide accessible gate, player-scale and oblique views, housing detail, scan-deck light, reader.
- `e10`-`e14`: real traversal: closed, opening early/mid/late, open (bi-fold leaves into the outer housings, no pier).
- `e05`, `e06`, `e15`-`e19`: overhead display, real states (lane open, in use) and the other public states **forced onto the client block entity** (closed, fault, emergency, unlinked) as a rendering gallery; the real server states are covered by GameTests.
- `e20`-`e22`: compact and premium gates, all three styles.
- `e30`-`e33`: queue barriers, floor markings, glass partition, decorative reader.
- `e4_brand_*`: national branding for FR, GB, DE, AT, BE, IE, LU: door accent stripe, reader flag/colour edge. The `Look` is forced onto the client block entities (presentation); the data path (reader to doors/overhead) is covered by GameTests and code.
- `e60`-`e62`: freestanding and wall flags (territory-driven: each flag stands in its own country's region).
- `e70`: night.

Not verified: a second client, a dedicated server run, MTR/Create coexistence in the client, sound audibility (the headless client has no audio device: "Error starting SoundSystem").
