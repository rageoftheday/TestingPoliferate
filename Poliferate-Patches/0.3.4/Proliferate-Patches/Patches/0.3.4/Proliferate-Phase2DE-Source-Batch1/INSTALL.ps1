param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$source=Join-Path $forge 'forge-ai\src\main\java\forge\ai\ComputerUtil.java'
$test=Join-Path $forge 'forge-gui-desktop\src\test\java\forge\ai\Phase2DThreatClassifierTest.java'
$backup=Join-Path $PSScriptRoot 'backup'
$marker=Join-Path $backup 'manifest.txt'
$old='else if (((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll) && topStack.isCurse())'
$new='else if ((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll)' + "`n" + '                && topStack.hasParam("NumDef")' + "`n" + '                && AbilityUtils.calculateAmount(source, topStack.getParam("NumDef"), topStack) < 0'
function ReadUtf8($path) { [System.IO.File]::ReadAllText($path,[System.Text.Encoding]::UTF8) }
function WriteUtf8($path,$content) { [System.IO.File]::WriteAllText($path,$content,(New-Object System.Text.UTF8Encoding($false))) }
if($Mode -eq 'ROLLBACK') {
 if(!(Test-Path $marker)){throw 'No rollback state in this package. Do not rollback a different package.'}
 $state=ReadUtf8 $marker
 if($state -notmatch 'applied'){throw 'Invalid rollback marker'}
 if(Test-Path (Join-Path $backup 'ComputerUtil.java')){Copy-Item (Join-Path $backup 'ComputerUtil.java') $source -Force}
 if(Test-Path (Join-Path $backup 'test.original')){Copy-Item (Join-Path $backup 'test.original') $test -Force}
 elseif(Test-Path (Join-Path $backup 'test.absent')){Remove-Item $test -ErrorAction SilentlyContinue}
 Remove-Item $marker -Force
 Write-Host 'Rollback complete.';exit 0
}
if($Mode -eq 'TEST') {
 if(!(Test-Path $forge)){throw 'Forge source not found'}
 Push-Location $forge
 try {
   & mvn -pl forge-gui-desktop -am '-Dtest=Phase2DThreatClassifierTest,AiIllegalTargetCastTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
   if($LASTEXITCODE -ne 0){throw "Maven tests failed: $LASTEXITCODE"}
 } finally {Pop-Location}
 exit 0
}
if(!(Test-Path $source)){throw "Missing source: $source"}
$content=ReadUtf8 $source
$normalized=$content -replace "`r`n","`n"
if($normalized.Contains($new)){throw 'Patch already present; refusing duplicate APPLY.'}
if(!$normalized.Contains($old)){throw 'Expected exact original source marker absent. Source version differs; refusing modification.'}
if((([regex]::Matches($normalized,[regex]::Escape($old))).Count) -ne 1){throw 'Unexpected multiple matches; refusing modification.'}
Write-Host "AI source: $source"
Write-Host "Test source: $test"
if($Mode -eq 'DRY-RUN'){Write-Host 'DRY-RUN verified exact source marker; no files changed.';exit 0}
if(Test-Path $marker){throw 'This package already has an active rollback state; rollback first.'}
New-Item -ItemType Directory -Path $backup -Force | Out-Null
Copy-Item $source (Join-Path $backup 'ComputerUtil.java') -Force
if(Test-Path $test){Copy-Item $test (Join-Path $backup 'test.original') -Force}
else{Set-Content -Path (Join-Path $backup 'test.absent') -Value 'absent'}
try {
 $patched=$normalized.Replace($old,$new)
 if($content.Contains("`r`n")){$patched=$patched.Replace("`n","`r`n")}
 WriteUtf8 $source $patched
 Copy-Item (Join-Path $PSScriptRoot 'Phase2DThreatClassifierTest.java') $test -Force
 WriteUtf8 $marker 'applied'
 Write-Host 'Source and tests applied. Run TEST. ROLLBACK restores both files.'
} catch {
 Copy-Item (Join-Path $backup 'ComputerUtil.java') $source -Force
 if(Test-Path (Join-Path $backup 'test.original')){Copy-Item (Join-Path $backup 'test.original') $test -Force}
 elseif(Test-Path (Join-Path $backup 'test.absent')){Remove-Item $test -ErrorAction SilentlyContinue}
 throw
}
