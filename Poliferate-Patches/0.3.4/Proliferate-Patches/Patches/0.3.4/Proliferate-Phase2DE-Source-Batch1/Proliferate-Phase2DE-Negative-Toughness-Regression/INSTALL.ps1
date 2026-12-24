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
 if(Test-Path (Join-Path $backup 'original.java')){Copy-Item (Join-Path $backup 'original.java') $target -Force}
 elseif(Test-Path (Join-Path $backup 'absent.marker')){Remove-Item $target -ErrorAction SilentlyContinue}
 else{throw 'Backup state incomplete'}
 Remove-Item $marker -Force
 Write-Host 'Original test file restored.';exit 0
}
if(!(Test-Path $source)){throw "Missing package test: $source"}
if(!(Test-Path (Split-Path $target))){throw "Missing checkout: $target"}
if(Test-Path $marker){throw 'Package already applied; rollback before applying again'}
if(Test-Path $target){
 $old=[System.IO.File]::ReadAllText($target)
 if($old -notmatch 'class Phase2DThreatClassifierTest' -or $old -notmatch 'opposingWrathDoesNotThreatenIndestructibleCreature'){
  throw 'Expected Phase 2D+2E test baseline missing; refusing overwrite'
 }
}
Write-Host "Source: $source"
Write-Host "Target: $target"
if($Mode -eq 'DRY-RUN'){Write-Host 'Dry run only; no changes.';exit 0}
New-Item -ItemType Directory -Path $backup -Force | Out-Null
if(Test-Path $target){Copy-Item $target (Join-Path $backup 'original.java') -Force}
else{Set-Content (Join-Path $backup 'absent.marker') 'absent'}
try {
 Copy-Item $source $target -Force
 Set-Content $marker 'applied'
 Write-Host 'Applied two new regression tests. Original saved for rollback.'
} catch {
 if(Test-Path (Join-Path $backup 'original.java')){Copy-Item (Join-Path $backup 'original.java') $target -Force}
 throw
}
