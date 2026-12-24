param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$rel='forge-gui-desktop\src\test\java\forge\ai\Phase2ILethalCounterProbeTest.java'
$target=Join-Path $forge $rel
$source=Join-Path $PSScriptRoot 'Phase2ILethalCounterProbeTest.java'
$state=Join-Path $PSScriptRoot 'backup'
$marker=Join-Path $state 'installed.txt'
if (!(Test-Path $forge)) { throw "Forge checkout missing: $forge" }
if ($Mode -eq 'ROLLBACK') {
    if (!(Test-Path $marker)) { throw 'No installed marker: refusing to remove unowned files' }
    if (!(Test-Path $target)) { throw 'Installed test missing; manual review required' }
    if ((Get-FileHash $target -Algorithm SHA256).Hash -ne (Get-Content $marker -Raw).Trim()) { throw 'Test was modified after installation; refusing removal' }
    Remove-Item $target -Force
    Remove-Item $marker -Force
    Write-Host 'Removed only this package test file; source and game unchanged.'
    exit 0
}
if ($Mode -eq 'TEST') {
    if (!(Test-Path $target)) { throw 'Run APPLY first' }
    $logdir=Join-Path $PSScriptRoot 'logs'; New-Item -ItemType Directory -Force $logdir | Out-Null
    $log=Join-Path $logdir ('phase2i-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'.log')
    Push-Location $forge
    try {
        $cmd='mvn.cmd -pl forge-gui-desktop -am -Dtest=Phase2ILethalCounterProbeTest -Dsurefire.failIfNoSpecifiedTests=false test > "'+$log+'" 2>&1'
        & cmd.exe /d /s /c $cmd
        $rc=$LASTEXITCODE
    } finally { Pop-Location }
    Select-String -Path $log -Pattern 'Tests run:|BUILD SUCCESS|BUILD FAILURE|ERROR' | Select-Object -Last 15 | ForEach-Object { Write-Host $_.Line }
    Write-Host "Maven exit: $rc; log: $log"
    if ($rc -ne 0) { exit $rc }
    exit 0
}
if (!(Test-Path $source)) { throw 'Package test missing' }
if (Test-Path $target) { throw "Test file already exists; refusing overwrite: $target" }
Write-Host "Forge: $forge"
Write-Host 'Test-only package; no production code and no installed-game changes.'
if ($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN passed'; exit 0 }
New-Item -ItemType Directory -Force $state | Out-Null
Copy-Item $source $target -ErrorAction Stop
try { Set-Content -Path $marker -Value (Get-FileHash $target -Algorithm SHA256).Hash -Encoding ASCII }
catch { Remove-Item $target -Force; throw }
Write-Host 'APPLY complete; run RUN.bat TEST. ROLLBACK removes only this test.'
