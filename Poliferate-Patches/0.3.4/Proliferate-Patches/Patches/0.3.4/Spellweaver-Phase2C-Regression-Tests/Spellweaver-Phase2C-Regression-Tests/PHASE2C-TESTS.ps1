param([ValidateSet('DRY-RUN','APPLY','VERIFY','TEST','ROLLBACK')][string]$Mode='DRY-RUN',[string]$Workspace='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main')
$ErrorActionPreference='Stop'
$target=Join-Path $Workspace 'engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java'
$backup=Join-Path $Workspace '.spellweaver-backups\phase2c-tests\BasicBlockTests.java'
$snippet=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'PHASE2C-TESTS.txt') -Raw
$marker='public void deathtouchTrampleAssignsOneDamageToSingleBlocker()'
try {
 if ($Mode -eq 'ROLLBACK') {
  if (!(Test-Path -LiteralPath $backup)) { throw 'Backup missing. No changes made.' }
  if (!(Test-Path -LiteralPath $target) -or !([IO.File]::ReadAllText($target).Contains($marker))) { throw 'Current source differs from patch; refusing rollback.' }
  Copy-Item -LiteralPath $backup -Destination $target -Force
  Write-Host 'ROLLBACK OK'; exit 0
 }
 if (!(Test-Path -LiteralPath $target)) { throw "Missing source: $target" }
 $source=[IO.File]::ReadAllText($target)
 if ($Mode -eq 'VERIFY') { if (!$source.Contains($marker)) {throw 'Tests not applied'}; Write-Host 'VERIFY OK';exit 0 }
 if ($Mode -eq 'TEST') {
  if (!$source.Contains($marker)) {throw 'Run APPLY first'}
  Push-Location (Join-Path $Workspace 'engine\forge')
  try { & mvn -pl forge-gui-desktop -am test '-Dtest=BasicBlockTests' '-Dsurefire.failIfNoSpecifiedTests=false'; if ($LASTEXITCODE -ne 0) {throw "Maven failed: $LASTEXITCODE"} } finally {Pop-Location}
  exit 0
 }
 if ($source.Contains($marker)) {Write-Host 'ALREADY APPLIED';exit 0}
 if (!$source.TrimEnd().EndsWith('}')) {throw 'Unexpected test file layout'}
 if ($Mode -eq 'DRY-RUN') {Write-Host 'DRY-RUN OK: tests can be appended; no changes made';exit 0}
 if (Test-Path -LiteralPath $backup) {throw 'Backup exists; refusing overwrite'}
 New-Item -ItemType Directory -Path (Split-Path $backup) -Force | Out-Null
 Copy-Item -LiteralPath $target -Destination $backup
 $last=$source.LastIndexOf('}')
 $new=$source.Substring(0,$last)+$snippet+"`r`n}"+$source.Substring($last+1)
 [IO.File]::WriteAllText($target,$new,(New-Object System.Text.UTF8Encoding($false)))
 Write-Host 'APPLY OK: 2 experimental regression tests inserted. Run TEST to compile and execute.'
} catch {Write-Error $_;exit 2}

