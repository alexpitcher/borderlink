# Builds a real Forge 1.20.1 client instance from the BorderLink modpack, without a launcher account.
#
#   powershell -File prep.ps1 -Mrpack C:\path\BorderLink-0.1.0-alpha1.mrpack [-Root C:\lab\pmc] [-Skip 'regex of files to leave out']
#
# Downloads every file in the pack's modrinth.index.json (except shader packs and the mods matching -Skip), then applies the
# pack's overrides and client-overrides, exactly as an importing launcher would. See docs/guides/modpack-launch-check.md.
param(
  [Parameter(Mandatory = $true)][string]$Mrpack,
  [string]$Root = $PSScriptRoot,
  [string]$Skip = 'embeddium|oculus|xaero|mapsyncer'
)
$mc = Join-Path $Root 'mc'
$pack = Join-Path $Root 'pack'
if (Test-Path $mc) { Remove-Item -Recurse -Force $mc }
if (Test-Path $pack) { Remove-Item -Recurse -Force $pack }
New-Item -ItemType Directory -Force $mc | Out-Null
Copy-Item $Mrpack (Join-Path $Root 'pack.zip') -Force
Expand-Archive (Join-Path $Root 'pack.zip') $pack -Force
$index = Get-Content (Join-Path $pack 'modrinth.index.json') -Raw | ConvertFrom-Json
$wc = New-Object System.Net.WebClient
$n = 0
foreach ($f in $index.files) {
  if ($f.path -like 'shaderpacks/*') { continue }
  if ($f.path -match $Skip) { continue }
  $dest = Join-Path $mc $f.path
  New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
  $wc.DownloadFile($f.downloads[0], $dest)
  $n++
}
Copy-Item (Join-Path $pack 'overrides\*') $mc -Recurse -Force
Copy-Item (Join-Path $pack 'client-overrides\*') $mc -Recurse -Force
# skip the first-run accessibility screen and keep the run silent
Add-Content (Join-Path $mc 'options.txt') 'onboardAccessibility:false'
Add-Content (Join-Path $mc 'options.txt') 'soundCategory_master:0.0'
"downloaded $n files; mods: " + (Get-ChildItem (Join-Path $mc 'mods')).Count + '; resourcepacks: ' + (Get-ChildItem (Join-Path $mc 'resourcepacks')).Count
