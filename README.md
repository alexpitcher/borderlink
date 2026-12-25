# BorderLink

**Automated passport control and fictional international borders for Minecraft.**

BorderLink brings international travel to Minecraft transport networks. Build countries, configure immigration rules and create self-service border crossings for railway stations, airports, ferry terminals and other transport hubs. Players can travel without another player acting as an immigration officer.

**Development status:** Early development (0.1.0). Features are evolving; back up your worlds before testing. This is not a stable release announcement.

## Features

- **Passports and kiosks:** In-game travel documents, right-click passport booklet with visas and travel stamps, self-service issuance, renewal and lost-document replacement.
- **Automated e-gates:** Two-door passenger lanes with document checks inside the chamber, approval or refusal, and safe return on rejection.
- **Staffed passport booths:** an airport-style booth you walk up to: a counter window, an enclosed officer's cabin under a lit canopy and an immigration officer who takes the passport, inspects it, stamps it and hands it back before the gate beside the booth opens, on the same checkpoint engine as the e-gates ([guide](docs/guides/staffed-booth.md)).
- **Country administration:** Configure fictional countries, territories and checkpoints through in-game administration tools.
- **Immigration policy:** Passport control, visa-free travel, visas, electronic travel authorizations (ETAs), nationality groups and international agreements.
- **Border Management System:** Search crossing records and passports, manage checkpoints, revoke documents and export scoped records to CSV.
- **[Border Operations Console](docs/guides/operations-console.md):** Sit at a three-display desk to follow crossings, acknowledge incidents and operate gates in the world. Sneak and right-click with an empty hand to configure it.
- **Optional railway integration:** Display the Minecraft Transit Railway network on the territory map when MTR is installed.

BorderLink is designed for multiplayer and creative-mode transport worlds. Decisions are server-authoritative; it is a roleplay system, not an anti-cheat or real-world identity verification product. It does not require external identity services or real personal documents.

## Compatibility

| Component | Target |
| --- | --- |
| Minecraft Java Edition | 1.20.1 |
| Mod loader | Forge 47.4.28 |
| Java | 17 |
| Minecraft Transit Railway | Optional, 4.0.5 for Forge 1.20.1 |
| Create | Optional compatibility target, 6.0.8 |

MTR is not required for core BorderLink functionality. Other Minecraft versions and loaders are not currently advertised as supported.

## Getting started

1. Install the matching Minecraft Forge version and Java 17.
2. Obtain a BorderLink jar from a published release, if available, or build it from source using the instructions below.
3. Put the jar in the Minecraft instance's `mods` directory. For multiplayer, install the matching jar on the dedicated server and participating clients.
4. In a test world, find BorderLink equipment in the creative inventory.
5. Use a Country Administration block to configure your countries and classify checkpoints. Set up passport kiosks and e-gates for passengers.
6. Use a Border Management Terminal to inspect crossing records and manage checkpoints.

Start with the default Passport Control policy before configuring more complex visa rules and agreements.

## Documentation

- [Design preview: see an asset before building it](docs/guides/design-preview.md)
- [Railway equipment: overhead line and platform sector markers (optional MTR objects)](docs/guides/railway-equipment.md)
- [Railway construction templates for Create and WorldEdit](docs/guides/railway-templates.md)
- [Main-menu panorama (modpack)](docs/guides/menu-panorama.md)
- [Russia preset and Russian passenger text](docs/evidence/russia/README.md)
- [Placeable station boards with announcements](docs/guides/placeable-station-boards.md)
- [Station adverts for Tianjin Metro PIDS (optional)](docs/guides/station-advertising.md)
- [Staffed passport control booths](docs/guides/staffed-booth.md) ([design](docs/adr/0013-staffed-passport-booth.md))
- [Immigration, visas and agreements](docs/guides/immigration.md)
- [Border Management System](docs/guides/border-management.md)
- [Border Operations Console: setup and controls](docs/guides/operations-console.md)
- [MTR integration design](docs/adr/0006-mtr-map-integration.md)
- [Border management design](docs/adr/0007-border-management-system.md)
- [Immigration policy design](docs/adr/0008-immigration-policy-agreements-authorizations.md)

For verification details and known testing limitations, see the [border management evidence](docs/evidence/bms/README.md) and [immigration evidence](docs/evidence/immigration/README.md).

## Building and testing

With JDK 17 installed, run from the repository root:

```sh
./gradlew build
./gradlew runGameTestServer
```

On Windows, use `gradlew.bat` instead of `./gradlew`. The built mod jar is placed in `build/libs/`.

To launch a development client, run `./gradlew runClient`. The build downloads the pinned MTR dependency for development and testing; it is not bundled into the distributed BorderLink jar.

## Contributing and reporting issues

Use the [issue tracker](https://github.com/alexpitcher/borderlink/issues) for bugs and feature proposals. Include the Minecraft, Forge and BorderLink versions, reproduction steps, relevant logs and screenshots where applicable. Remove private information from logs before posting.

See [AGENTS.md](AGENTS.md) for development and review conventions. Contributions should use original or appropriately licensed assets and include evidence of testing.

## Licensing and acknowledgements

BorderLink is licensed under the [MIT License](LICENSE). Third-party materials retain their respective licences.

The optional integration uses [Minecraft Transit Railway](https://modrinth.com/mod/minecraft-transit-railway), released under the MIT licence by its authors. BorderLink does not redistribute MTR and is not an official MTR project.
