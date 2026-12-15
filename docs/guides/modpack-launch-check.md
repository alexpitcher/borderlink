# Launch-checking the modpack on a real Forge client

Static audits (`modpack/tools/audit_assets.py`) only read references inside jars. This procedure boots the actual pack and
reads what Minecraft and Forge report while it loads, which is the only way to see what really errors (#27).

It uses [portablemc](https://github.com/mindstorm38/portablemc) to start real Forge 1.20.1-47.4.28 with an offline user,
so it needs no Microsoft account and no launcher. It is not the dev `runClient`: that runs mods remapped to Mojang names and
breaks third-party mixins (the MTR France addon fails to load there). Run it on a machine you can spare a few GB and about ten
minutes on; macOS must not be used for Minecraft in this project, so the Windows jump box is the usual host.

## Steps (PowerShell, Windows)

```powershell
$Root = 'D:\lab\pmc'; mkdir $Root
pip install --target "$Root\lib" portablemc
Copy-Item modpack\tools\launch\*.ps1 $Root
Copy-Item modpack\BorderLink-0.1.0-alpha1.mrpack $Root\pack.mrpack

# 1. build the instance: downloads the pack's mods and resource packs (about 3 GB), applies overrides
powershell -File $Root\prep.ps1 -Mrpack $Root\pack.mrpack -Root $Root

# 2. title screen, twice (the second launch shows which first-run messages go away)
powershell -File $Root\run.ps1 -Tag 1 -Root $Root -Java C:\path\to\jdk17\bin\java.exe
powershell -File $Root\run.ps1 -Tag 2 -Root $Root -Java C:\path\to\jdk17\bin\java.exe

# 3. into a world, so tags and loot tables load (copy any 1.20.1 world into $Root\mc\saves first)
powershell -File $Root\run.ps1 -Tag 3 -World my_world -Root $Root -Java C:\path\to\jdk17\bin\java.exe

python3 modpack\tools\launch_log_summary.py $Root\latest2.log
python3 modpack\tools\launch_log_summary.py $Root\latest3.log
```

`prep.ps1` leaves out the shader mods (Embeddium, Oculus) and the Xaero map mods with their sync plugin (`-Skip`), because they
need a GPU or each other. A machine without a GPU needs Mesa's software GL; `run.ps1` sets `GALLIUM_DRIVER=llvmpipe` for that.

## Reading the result

`launch_log_summary.py` groups every WARN and ERROR line by owner and prints the data-reload errors. A finding is a line the game
printed, not proof that a player sees a fault: a missing model only matters if the block or item can be obtained. Results and
what they mean for #27 are in [`docs/audit/modpack-asset-audit-27.md`](../audit/modpack-asset-audit-27.md).

## Limits

- Title screen and one flat world only: nothing was placed, ridden or crafted, so runtime errors from using the content are not covered.
- Mods that need a GPU or a map mod were left out, so their own load messages are not covered.
- The world used must be 1.20.1; the pack's data-pack-style errors (tags, loot tables) appear when any world loads, not at the title screen.
