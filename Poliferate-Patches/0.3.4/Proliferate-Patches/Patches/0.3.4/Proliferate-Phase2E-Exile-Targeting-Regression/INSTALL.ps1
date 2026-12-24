param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$target=Join-Path $forge 'forge-gui-desktop\src\test\java\forge\ai\Phase2DThreatClassifierTest.java'
$source=Join-Path $PSScriptRoot 'Phase2DThreatClassifierTest.java'
$backup=Join-Path $PSScriptRoot 'backup'
$marker=Join-Path $backup 'applied.marker'
if($Mode -eq 'TEST') {
 if(!(Test-Path $forge)){throw 'Forge source checkout not found'}
 Push-Location $forge
 try {
  & mvn -pl forge-gui-desktop -am '-Dtest=Phase2DThreatClassifierTest,AiIllegalTargetCastTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
  if($LASTEXITCODE -ne 0){throw "Maven failed: $LASTEXITCODE"}
 } finally {Pop-Location}
 exit 0
}
if($Mode -eq 'ROLLBACK') {
 if(!(Test-Path $marker)){throw 'No rollback state for THIS package'}
 if(!(Test-Path (Join-Path $backup 'original.java'))){throw 'Original test backup missing'}
 Copy-Item (Join-Path $backup 'original.java') $target -Force
 Remove-Item $marker -Force
 Write-Host 'Previous test file restored.';exit 0
}
if(!(Test-Path $source)){throw "Missing package test: $source"}
if(!(Test-Path $target)){throw "Expected existing test file missing: $target"}
if(Test-Path $marker){throw 'Package already applied; rollback before applying again'}
$old=[System.IO.File]::ReadAllText($target)
if($old -notmatch 'opposingDismemberThreatensIndestructibleMyr' -or $old -notmatch 'opposingDismemberThreatensFourToughnessAngel'){
 throw 'Expected 16-test baseline missing; refusing overwrite'
}
Write-Host "Source: $source"
Write-Host "Target: $target"
if($Mode -eq 'DRY-RUN'){Write-Host 'Dry run verified expected baseline; no changes.';exit 0}
New-Item -ItemType Directory -Path $backup -Force | Out-Null
Copy-Item $target (Join-Path $backup 'original.java') -Force
try {
 Copy-Item $source $target -Force
 Set-Content $marker 'applied'
 Write-Host 'Applied three exile regressions and targeting legality assertion. ROLLBACK restores prior tests.'
} catch {
 Copy-Item (Join-Path $backup 'original.java') $target -Force
 throw
}
