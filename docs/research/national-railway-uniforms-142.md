# National railway uniforms and operator cosmetic identity: audit & options (#142)

**Status:** Research audit & visual concept preview — **no gameplay changes, no mandatory dependencies, no train livery modifications.** Evidence tags: **[code]** = inspected in `alexpitcher/borderlink` (`origin/main`); **[forge]** = Forge 1.20.1 (`47.4.28`) / vanilla 1.20.1 capabilities.

![National railway uniform concepts](../evidence/design-proposals/railway-uniforms-142.png)

---

## 1. Audit of current skin, entity & resource-pack support

### 1.1 Existing BorderLink NPCs (`ImmigrationOfficer`) **[code]**
- `ImmigrationOfficer` (`entity/ImmigrationOfficer.java`) + `RenderImmigrationOfficer` (`client/officer/RenderImmigrationOfficer.java`) already render a custom `OfficerModel` (`SCALE = 0.9375F`, villager-proportioned arms/coat) with **administrator-selectable appearance variants** (`DATA_APPEARANCE`, `0 .. BoothSettings.APPEARANCES - 1` -> `textures/entity/immigration_officer[_N].png`) configured per staffed booth desk (`BlockEntityBoothDesk`).
- **Key property:** Appearance is purely cosmetic synced `EntityData`; it grants zero authority (`GateMachine` decides clearance).
- **Direct reuse for station staff & `#89` PassengerLink:** Any future station attendant, dispatch officer, or `#89` simulated conductor/passenger entity can use the exact same `ResourceLocation` skin-table pattern (`assets/<namespace>/textures/entity/staff/<operator_or_country>_<role>_<variant>.png`), overridable or extensible by plain resource packs with zero new dependencies.

### 1.2 Player uniforms without erasing player identity **[forge]**
Players on creative/roleplay railway servers want recognisable staff attire (station master, train manager/chef de bord/Zugchef, border officer) **without replacing their Minecraft skin head, hair, or hands**:
- **Vanilla 1.20.1 Armor / Custom `ArmorItem` (`HumanoidArmorModel`):**
  - Equipping a custom **Cap (`EquipmentSlot.HEAD`)** and **Tunic/Jacket (`EquipmentSlot.CHEST`)** renders a 3D outer layer over the player's torso and crown while keeping the player's **face, hair overlay, skin tone, and hands 100% intact**.
  - Supports dyeable or NBT-keyed operator palettes (`color` + `emblem` tag, identical to how `PassportLook` tints `ItemPassport` **[code]**) so one `ItemRailwayCap` + `ItemRailwayJacket` pair can represent GBR, SNCF-style France, DB-style Germany, RZD-style Russia, or any custom `#130` RailwayLink operator without registering dozens of items.
- **Vanilla 1.20.1 Smithing `ArmorTrim`:** Data-driven, zero Java, but bound to metallic armour silhouettes (iron/diamond breastplates) — reads as medieval battle armour rather than civil railway attire. **Not recommended.**
- **Third-party cosmetic slot mods (Curios / Cosmetic Armor Reworked):** Would allow wearing diamond armour underneath a tunic, but adds a **new server+client mod dependency** for a purely visual feature on peaceful/creative transit servers. **Not recommended** (violates minimal-dependency rule).
- **Client-only skin-replacement mixins:** Overwrites the player's own skin texture and breaks when offline/skin-layers differ. **Rejected** (violates *"preserve player identity"*).

### 1.3 Station & operator visual branding **[code]**
- **Already supported via resource packs & MTR Custom Objects:**
  - `borderlink-mtr-signs` & `borderlink-sign-objects` (`#81`, `#182`): national palettes (`FR`, `GB`, `DE`, `AT`, `BE`, `IE`, `LU`, `RU`) on `mtr:railway_sign_*` and `mtrsteamloco:eye_candy`.
  - `borderlink-totems` (`#84`) & `borderlink-pids` (`#82`): matching national concourse totems and departure boards.
  - Country flags & colours (`core/model/Flag`, `PassportLook`): data-driven `HORIZONTAL`, `VERTICAL`, `CROSS`, `CANTON`, `UNION` patterns rendered dynamically on booths, consoles (`#78`), readers, and booklets.

---

## 2. Cosmetic vs permission invariant (hard rule)

| Surface | Grants permission? | Actual authority source |
|---|---|---|
| Wearing a railway cap / jacket (`ItemRailwayCap` / `ItemRailwayJacket`) | **Never** | `#130` RailwayLink operator role / `#131` station authority / `Authorization.actor(ServerPlayer)` |
| NPC uniform skin (`ImmigrationOfficer` / station staff) | **Never** | Owning block entity (`BlockEntityBoothDesk`) + `BorderLinkData` |
| Resource-pack operator emblem / livery override | **Never** (client-only pixels) | Server `Definitions` & `TerritoryRegistry` |

Anyone in creative mode (or a souvenir shop) may wear a cap or jacket for roleplay/screenshots; server actions (`ConsoleService`, `BmsService`, `PrefabService`, future `#130` dispatch) continue to check `Authorization.actor(ServerPlayer)` exclusively.

---

## 3. Delivery options matrix

| Option | Mechanism | Dependencies | Pros | Limits |
|---|---|---|---|---|
| **1. Booth & NPC national uniform skins (Resource-pack + desk selector)** | Extend `BoothSettings` / NPC skin lookup with national/operator uniform sheets (`gbr`, `fra`, `deu`, `rus`, `neutral`), customizable via resource packs | **None** | Zero new items; immediate national identity for staffed booths and `#89` simulated staff | Applies to NPCs only, not human players |
| **2. Data-driven `railway_cap` + `railway_tunic` wearables (`HEAD` + `CHEST`)** | Two lightweight `ArmorItem`s using a slim 2-layer `HumanoidModel` (`cap` + `open_lapel_jacket`), tinted + badged from `#130` operator / `Country` colours (`PassportLook` pattern) | **None** | Preserves player head/face/hands; works for both players and `HumanoidMob` / `#89` agents; unlimited custom `#130` operators from 1 model | Uses vanilla `HEAD`/`CHEST` slots (acceptable on creative/peaceful transit servers) |
| **3. Resource-pack override documentation (`assets/borderlink/textures/entity/...`)** | Document UV template so server packs can supply custom operator insignias/uniforms without Java changes | **None** | Zero code maintenance; server owners can add fictional operator logos freely | Static per resource pack unless paired with Option 1 or 2 |

**Artwork & IP rule:** All shipped uniform textures and lapel pins must be **original geometric pixel art** inspired by national railway tailoring (navy/anthracite tunics, carmine/red/gold piping, generic winged-wheel or national flag pins — as shown in the preview above), **never** trademarked operator logos (no real SNCF, DB Kekse, RZD, or National Rail double-arrow marks unless covered by an explicit cleared licence such as GBR's crest decision in `#80`).

---

## 4. Recommendation & open decisions for Alex

**Recommended path:** Combine **Option 1 + Option 2** as a small, dependency-free slice once `#130` (operator registry) is ready (or keyed to BorderLink `Country` presets immediately):
1. **National uniform presets for `ImmigrationOfficer`** (selectable alongside face appearance in the booth desk setup).
2. **Two purely cosmetic wearables (`railway_cap`, `railway_jacket`)** rendered over the player's own skin (`HEAD` + `CHEST`), tinted from `Country` / `#130` operator palette with original geometric collar/lapel trim.

### Decisions needed before any implementation
1. **Scope:** Do you want **both** player wearables (`railway_cap` + `railway_jacket`) and NPC national uniform variants, or NPC-only?
2. **Palette source:** Key uniforms to **BorderLink `Country` presets now**, or wait and key them to **`#130` RailwayLink operators** (so multiple operators in one country have distinct uniforms)?
3. **Visual direction:** Does the tailored tunic + peaked cap direction in `railway-uniforms-142.png` (GBR navy/crimson, FR anthracite/carmine, DE navy/red, RU steel-blue/gold, player head preserved) match what you want?
