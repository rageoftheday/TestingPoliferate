param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$target=Join-Path $forge 'forge-gui-desktop\src\test\java\forge\ai\Phase2DThreatClassifierTest.java'
$source=Join-Path $PSScriptRoot 'Phase2DThreatClassifierTest.java'
$backup=Join-Path $PSScriptRoot 'backup'
$marker=Join-Path $backup 'applied.marker'
if($Mode -eq 'TEST') {
 if(!(Test-Path $forge)){throw 'Forge checkout missing'}
 Push-Location $forge
 try {
  & cmd.exe /d /s /c 'mvn.cmd -pl forge-gui-desktop -am -Dtest=Phase2DThreatClassifierTest -Dsurefire.failIfNoSpecifiedTests=false test 2>&1'
  if($LASTEXITCODE -ne 0){throw "Maven failed: $LASTEXITCODE"}
 } finally {Pop-Location}
 exit 0
}
if($Mode -eq 'ROLLBACK') {
 if(!(Test-Path $marker)){throw 'No backup marker for this package'}
 if(!(Test-Path (Join-Path $backup 'original.java'))){throw 'Backup file missing'}
 Copy-Item (Join-Path $backup 'original.java') $target -Force
 Remove-Item $marker -Force
 Write-Host 'Original test file restored.'
 exit 0
}
if(!(Test-Path $target)){throw "Target missing: $target"}
if(!(Test-Path $source)){throw "Source missing: $source"}
if(Test-Path $marker){throw 'Already applied. ROLLBACK before applying again.'}
$existing=[IO.File]::ReadAllText($target)
if(!$existing.Contains('opposingFinalJudgmentThreatensOrdinaryCreature') -or !$existing.Contains('opposingPathToExileThreatensIndestructibleMyr')){throw 'Required Phase2E baseline missing'}
if($existing.Contains('opposingFinalJudgmentDoesNotThreatenNonCreatureArtifact')){throw 'New tests already present; refusing overwrite'}
Write-Host "Target: $target"
Write-Host 'Phase 2G test-only change: add two noncreature safety regression tests.'
if($Mode -eq 'DRY-RUN'){Write-Host 'DRY-RUN passed. No changes.';exit 0}
New-Item -ItemType Directory -Path $backup -Force | Out-Null
Copy-Item $target (Join-Path $backup 'original.java') -Force
try {
 Copy-Item $source $target -Force
 Set-Content $marker 'applied'
 Write-Host 'Tests installed; original backed up. Run INSTALL.bat TEST.'
} catch {
 Copy-Item (Join-Path $backup 'original.java') $target -Force
 throw
}
