# Launches the instance built by prep.ps1 with portablemc (offline user, real Forge 1.20.1-47.4.28), waits until the title screen
# (or the joined world, with -World) has finished loading, copies latest.log next to the instance and stops only this game's JVM.
#
#   $env:PYTHONPATH = "$Root\lib"      # pip install --target "$Root\lib" portablemc
#   powershell -File run.ps1 -Tag 1                      # title screen
#   powershell -File run.ps1 -Tag 3 -World my_world      # world in <Root>\mc\saves (tags and loot tables load too)
#
# Output: <Root>\latest<Tag>.log, crash<Tag>.txt if the game crashed, run<Tag>.done when finished.
param(
  [string]$Tag = '1',
  [string]$World = '',
  [string]$Root = $PSScriptRoot,
  [string]$Java = 'java',
  [int]$MaxMinutes = 15
)
$mc = Join-Path $Root 'mc'
$log = Join-Path $mc 'logs\latest.log'
Remove-Item $log -ErrorAction SilentlyContinue
$env:PYTHONPATH = Join-Path $Root 'lib'
$env:GALLIUM_DRIVER = 'llvmpipe'   # software GL for a machine without a GPU; ignored elsewhere
$env:MESA_GL_VERSION_OVERRIDE = '4.3'
$env:MESA_GLSL_VERSION_OVERRIDE = '430'
$argl = @('-m', 'portablemc', 'start', 'forge::1.20.1-47.4.28', '--main-dir', (Join-Path $Root 'main'), '--mc-dir', $mc,
          '-u', 'Dev', '--jvm', $Java, '--jvm-arg=-Xmx6G')
if ($World) { $argl += @('--join-world', $World) }
$p = Start-Process -FilePath python -ArgumentList $argl -RedirectStandardOutput (Join-Path $Root "pmc$Tag.out") `
  -RedirectStandardError (Join-Path $Root "pmc$Tag.err") -PassThru -WindowStyle Hidden
# done when the log has been quiet for 60 s after the resource reload (and, with -World, after "Dev joined the game"); a load failure ends it at once
$start = Get-Date; $last = -1; $quiet = 0
while (((Get-Date) - $start).TotalMinutes -lt $MaxMinutes) {
  Start-Sleep 10
  if (Test-Path $log) {
    $size = (Get-Item $log).Length
    $text = Get-Content $log -Raw -ErrorAction SilentlyContinue
    $loaded = ($text -match 'Reloading ResourceManager') -and ($text -match 'Created: \d+x\d+x\d+ minecraft:textures/atlas/blocks')
    if ($World) { $loaded = $loaded -and ($text -match 'Dev joined the game') }
    if ($size -eq $last -and $loaded) { $quiet += 10 } else { $quiet = 0 }
    $last = $size
    if ($quiet -ge 60) { break }
    if ($text -match 'Error during pre-loading phase|Mod Loading has failed') { break }
  }
  if ($p.HasExited) { break }
}
Copy-Item $log (Join-Path $Root "latest$Tag.log") -Force
Get-ChildItem (Join-Path $mc 'crash-reports') -ErrorAction SilentlyContinue | Sort-Object LastWriteTime | Select-Object -Last 1 |
  ForEach-Object { Copy-Item $_.FullName (Join-Path $Root "crash$Tag.txt") -Force }
# stop only this game's JVM: its command line names our game directory
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like "*$Root*" } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
Start-Sleep 3
'done' | Set-Content (Join-Path $Root "run$Tag.done")
