# Block texture atlas and client start-up (issue #28)

Measured from the files of the maintainer's real Windows instance and its launch logs of 13 Dec 2026. The maintainer's own game was not launched, closed, changed or driven (the one test launch below used throwaway copies, after they closed it): the jars and
resource packs were opened read-only, and the logs and one live GPU reading were read while the game was running. No server was touched. The default pack is **not
changed** by this PR (reasons at the end); it adds the measuring tool, the numbers, and a repeatable procedure for the one thing that still needs a launch.

## What the logged line means

`Created: 16384x16384x4 minecraft:textures/atlas/blocks.png-atlas` is width x height x **mipmap level** (`options.txt` has `mipmapLevels:4`; the particles atlas logs `x0`). It is not bytes per pixel.
The 1 GiB figure in the earlier audit still holds because RGBA8 is 4 bytes per pixel, but by arithmetic: 16384 x 16384 x 4 B = 1.00 GiB for the base level, **1.33 GiB with its 4 mip levels**. That is a
calculation, not a VRAM measurement. A 16384x8192 atlas would be 0.50 GiB, 0.67 GiB with mips.

## Method (reproducible: `modpack/tools/atlas_budget.py`)

Minecraft 1.20.1 builds the blocks atlas from every `atlases/blocks.json` in the resource stack: vanilla's lists `block/`, `item/` and a few singles, and Create adds its own. The stack is the vanilla jar, the
mod jars, then the resource packs in `options.txt` order; the highest entry that has a texture wins. Every winning sprite's size is read from its PNG header (or its animation frame size), rounded up to a multiple of
16 (the stitcher's rule for mip level 4). A port of the game's `Stitcher` then packs them, plus the 16x16 missing-texture sprite the game adds to every atlas.

```
python3 -I modpack/tools/atlas_budget.py --instance "<prism instance>/minecraft" --sweep --validate-log "<instance>/logs/latest.log" --drop-over 1024
```
The full output of the run quoted below is [`docs/evidence/atlas-budget-13dec.txt`](../evidence/atlas-budget-13dec.txt). It reads files only and writes nothing unless `--json` is given.

**How far to trust the stitcher port.** `--validate-log` re-stitches every atlas the tool can build from the instance and compares with what the game itself logged: **10 of 10 reproduced exactly** (signs 256x256,
shield patterns 512x512, banner patterns 512x512, decorated pot 128x64, shulker boxes 512x256, beds 512x256, particles 512x256, paintings 256x256, mob effects 256x128, and the blocks atlas 16384x16384).
The beds atlas caught a real mistake in my first port (16 bed sprites fill 256x256 exactly, so the extra missing-texture sprite is what makes the game's atlas 512x256), so the check does bite. The blocks atlas is a weak
check on its own, because the area alone forces 16384x16384; the other nine are the real test. Three logged atlases are not modelled (chest and armor trims have no `atlases/*.json` in the resource stack, and JEI's is a mod atlas).
**Predictions for a changed mod set are predictions**; the one tested by a launch (London Underground Addon removed) is confirmed below.

## What fills the atlas

5,506 sprites, 160.5 million px after mip rounding: **59.8% of 16384x16384, 119.6% of 16384x8192**. So the atlas cannot be smaller than 16384x16384 with this mod set, and removing anything must free at least
26 million px just to allow the next size down. The resource packs contribute nothing: **all 34 train packs (1.1 GB) add 0 sprites** (they replace MTR vehicle textures, which are not in this atlas), so the pack
dedupe (#25) does not touch it.

| Source | Sprites | Area (px) | Share |
|---|---:|---:|---:|
| MTR France Addon 2.0.1 | 259 | 39,768,832 | 24.8% |
| MTR London Underground Addon 2.2.4 | 103 | 36,962,560 | 23.0% |
| Ultra Metro Decorations 0.8.0-BETA | 35 | 32,536,832 | 20.3% |
| MTR Russian Metro Addon | 34 | 11,762,688 | 7.3% |
| MSD (Station Decoration) | 73 | 11,038,208 | 6.9% |
| MTR Renfe Addon | 219 | 9,940,224 | 6.2% |
| JCM | 166 | 8,005,120 | 5.0% |
| MTR | 415 | 4,313,856 | 2.7% |
| Tianjin Metro | 196 | 3,137,280 | 2.0% |
| Create | 1,153 | 1,052,672 | 0.7% |
| TrafficCraft | 1,049 | 792,320 | 0.5% |
| BorderLink | 11 | 512,000 | 0.3% |
| Saro's Road Signs | 185 | 177,152 | 0.1% |
| vanilla and the rest | | under 0.5% | |

Three mods are **68%** of the area. The earlier audit's guess that TrafficCraft and Saro's drive the atlas is **wrong**: they have the most sprites but are tiny (0.5% and 0.1%). It is not how many textures, it is a few very large ones:
sprites over 512 px per side are 89 of 5,506 sprites and **66% of the area**; the largest are Ultra Metro Decorations' two 3008x2992 images (`block/dc`, `block/09457214`), London Underground's `stairs/steps_dirty` 4288x1664 and
`steps_front` 4288x1072, and MTR France's three 2048x2048 machine textures (vending machine, curved-platform sign, ticket machine). The directory source puts **every** PNG under `textures/block` and `textures/item` in the
atlas, whether or not a model uses it.

## What removing things would do (simulated, not launched)

Leave-one-out (the stitcher's packing wastes a lot of space, so area freed does not map to atlas size):

| Removed on its own | Area freed | Atlas |
|---|---:|---|
| none (as shipped) | | 16384x16384 |
| MTR London Underground Addon | 23.0% | **16384x8192** |
| MTR France Addon | 24.8% | 16384x16384 (no change) |
| Ultra Metro Decorations | 20.3% | 16384x16384 (no change) |
| Russian Metro, MSD, Renfe, JCM, MTR, Tianjin, Create and the rest | 7.3% or less each | 16384x16384 (no change) |
| France + London Underground | 47.8% | 16384x8192 (62% full) |
| Russian Metro + Ultra Metro Decorations | 27.6% | 16384x8192 (87% full) |

By sprite size instead of by mod (`--drop-over N`, leaving out sprites whose larger side exceeds N): over 2048 px (4 sprites, 18.5%) no change; over 1536 px (9 sprites, 27.6%) **16384x8192**; over 1024 px (23 sprites, 41%) 16384x8192;
over 512 px (89 sprites, 66%) 8192x8192. That is how concentrated it is, not a recommendation: those sprites are real content that those blocks use.

Memory consequence if confirmed: 16384x8192 halves the raw atlas, from 1.33 GiB to about 0.67 GiB with mips.

## Start-up (from the logs; no change was tested)

Resource reload, which includes stitching, is about 21 s of a 42 to 63 s start:

| Run | Resource reload begins | Blocks atlas created | Reload ends | "Game took" | reload to atlas | atlas to end |
|---|---|---|---|---:|---:|---:|
| A 17:07 (first launch) | 17:08:17 | 17:08:24 | 17:08:38 | 62.773 s | 7.5 s | 13.5 s |
| C 17:30 | 17:30:29 | 17:30:37 | 17:30:51 | 45.316 s | 8.3 s | 13.9 s |
| D 17:45 | 17:45:45 | 17:45:52 | 17:46:07 | 43.395 s | 7.1 s | 14.4 s |
| E 18:36 | 18:36:52 | 18:36:59 | 18:37:13 | 42.126 s | 7.0 s | 14.1 s |

The atlas is built about 7 to 8 s into the reload and the remaining 14 s are the rest of the reload (models, other atlases, mod listeners). So the atlas is not the whole 20 s, and how much a smaller atlas would save
is **unknown**. The initial server lag in the issue (`Running 2028ms or 40 ticks behind`, run A) occurs about 6 s after joining a new world, and run C logged 3753 ms; neither can be tied to the atlas from these logs.
Live GPU reading, shaders and HDR on, game paused: `javaw` held 4,143 MiB of dedicated GPU memory in total, one moment, not a peak (see the #29 write-up); the atlas is a third of that by arithmetic.

## Hardware limits: stated, not tested

- The atlas size limit is what the GPU reports as its maximum texture size. This RTX 5080 reports 32768, so the game's limit was never close. Re-running the simulation with a **16384** limit (the figure commonly reported by Apple Silicon and other
  integrated GPUs; not checked on this project) still gives 16384x16384, i.e. it fits with 40% of the area spare. With a limit of **8192** the stitcher cannot fit this set (the game throws `StitcherException`). The old README note that
  CityMod was excluded after an atlas overflow is consistent with a smaller-limit GPU, but that run is not reproduced here.
- **Mac and 8 GB machines: untested.** Nothing here shows frame rate, load time or heap on them. The live `javaw` here had an 8 GB heap in use (working set 8,054 MiB) on a 32 GB machine; no 8 GB run exists.

## Recommendation and why the default pack is unchanged

- **Make the London Underground Addon the first optional candidate**: it alone is predicted to halve the atlas. It is also the pack's TfL content, so removing it by default is the owner's product decision, not a tuning one. No installed
  mod declares a dependency on it in its `mods.toml` (checked for it, France, UMD and Russian Metro), so it can be left out without breaking a load; resource-pack contents referencing it were not checked.
- France (24.8% of the area) and UMD (20.3%) alone are predicted to change nothing, while London Underground (23.0%) alone does: what matters is which sprites go, not only how much area. Removing France with London Underground, or UMD with Russian Metro, also reaches 16384x8192.
- A fix at the source, if the mod authors want it: the 23 sprites over 1024 px (names such as `dc`, `image_3`, `download_4`, `steps_dirty`) are far larger than block textures. I did not check what they are used for, so whether they could be smaller or kept out of `textures/block` is for the authors to say.
  I did not modify or redistribute any mod asset.
- **Not done, on purpose:** changing `pack.json`. The atlas halving is confirmed, but the saving in seconds and FPS is not shown, and the content is the owner's.

## Confirmed by launching (13 Dec, 19:03 to 19:10)

After the maintainer closed the game, two throwaway copies of the instance were made (no saves, windowed) and each launched to the main menu, then stopped and deleted. The only difference was the London Underground Addon jar.

| | Blocks atlas logged | "Game took" | Resource reload | reload to atlas | atlas to end |
|---|---|---:|---:|---:|---:|
| Baseline, first launch | `16384x16384x4` | 61.078 s | not recorded | not recorded | not recorded |
| Without the addon, first launch | **`16384x8192x4`** | 58.654 s | not recorded | not recorded | not recorded |
| Baseline, second launch | `16384x16384x4` | 46.359 s | 22.0 s | 7.0 s | 15.0 s |
| Without the addon, second launch | **`16384x8192x4`** | 44.851 s | 23.0 s | 7.6 s | 15.4 s |

- **The prediction held**: removing the London Underground Addon alone halved the atlas to 16384x8192, as the stitcher port said, and the baseline matched the instance's own log.
- **No clear start-up gain**: 1.5 to 2.4 s on "Game took" is within what two single launches can show, the resource reload was not shorter (22.0 s against 23.0 s), and the atlas stage took the same ~7 s. Do not read a start-up benefit into this. The benefit the evidence supports is GPU memory, by arithmetic (about 0.67 GiB less with mips); it was **not** measured in the game.
- One extra pair of launches overlapped by mistake (my script read a stale log) and was discarded; a second set that also sampled GPU memory at the main menu was stopped before it finished. Neither is used. So each row above is a single launch, not an average.
- Only the main menu was reached: frame rate, in-world behaviour, busy-station TPS and the real VRAM figure were **not** measured, and nothing was tried on a Mac or an 8 GB machine.
- The addon's blocks would be missing in any world that used them, so this is a measurement, not a proposal to ship without it.

## Not measured

Frame rate; VRAM per atlas or per mod (only the one process reading above); heap use over time; busy-station TPS; the load-time effect of any removal; any Mac, 8 GB or Linux machine; any atlas other than those in the log.

## Addendum, 15 December: the atlas stopped fitting a 16384 limit, and the fix

**What happened.** After the BTA completion (#169) a real client on the Core box (software GL, maximum texture size 16384, the figure Apple Silicon and many integrated GPUs report) failed its first resource reload with `StitcherException: Unable to fit: ultra_metro_decorations:block/09457214 - size: 3000x2985`. Minecraft then reloaded with only `vanilla, mod_resources, borderlink_bta_completion`, so every resource pack was dropped. The earlier section's "fits with 40% of the area spare" was true before BTA was in the pack. The RTX 5080 reports 32768, so it is not affected.

**Measured, not guessed.** `modpack/tools/atlas_completion_standin.py` builds a stand-in for the completion pack (which is generated at run time, so a file audit cannot see it): 218 PNGs and 5,079 models. With it, `atlas_budget.py` on the shipped instance gives 6,044 sprites, 265.8 million px, **99.0% of 16384x16384, and the stitcher port says it does not fit at a 16384 limit**: the same verdict as the real launch. BTA beta.3 alone is 311 sprites, 70.2 million px (26%).

**Fix, first version (#184): a static list.** `modpack/tools/atlas_trim.py` reads every model, particle file and atlas single in every source for the textures they name. The directory source puts every PNG under `textures/block` into the atlas whether or not anything uses it; 1,229 sprites (12.4% of the area) are named by nothing. Filtering the 90 of them with a side of 256 px or more (30.2 million px) leaves 235.6 million px, **87.8%, and the stitcher port fits at 16384x16384**. That list was tied to these exact jars, and the pack will keep growing, so it was replaced.

**Fix, current: a runtime budget.** `client/atlas/AtlasBudgetPack` (logic in `core/atlas/AtlasBudget`) is an always-on built-in pack that does the same measurement at every resource reload, from the packs actually being loaded, so it keeps working as content is added. It reads the sprite sizes (animated ones at their frame size), the textures named by models, particle files and atlas singles, and the GPU's maximum texture size. While the atlas is at or under 88% of that size squared (it stitched at 87.2% in a real launch and 87.8% in the simulation, and failed at 99.0%) it serves nothing and changes nothing (a GPU with a 32768 limit never gets a filter). Over it, it serves an `atlases/blocks.json` that leaves out the largest sprites nothing names, just enough to get under, and never a sprite something names. If that is not enough it logs the ten largest sprites in use, but only when it is more than 5 points over the target, which is the list to act on. `-Dborderlink.atlas.budget=0.88` sets the share; 0 turns it off. It logs one line per reload (`BorderLink atlas budget: ...`).

**What a filter does and does not do.** It only keeps a sprite out of the block atlas. The PNG stays in its jar, and anything that loads it as a standalone texture still works. It would show as a missing texture only where code asks the *block atlas* for that sprite by name, which a scan of models cannot see. A bigger pack can still outgrow a 16384 GPU with sprites that are all in use; then the budget line warns and names them.

**Verified on a real client (Core box, software GL, 16384 limit, the shipped pack with the BTA legacy jar, 95 packs).** One reload, no StitcherException, and the log line: `BorderLink atlas budget: 5933 sprites filled 99.0% of 16384x16384; left out 73 unreferenced sprites of 128 px or more (29610752 px) -> 88.0% (26011 ms)`. The 99.0% matches the offline estimate above exactly, so the measurement and the real game agree. Without the BTA legacy jar the same instance measured 86.5%, left out one sprite and stitched. Cost: the measurement took 26 s on this slow machine when it had to scan every model (about 8 s when little needed trimming); when the atlas is already within budget it only reads PNG headers. Raw lines in `docs/evidence/atlas-fit-28/`.
