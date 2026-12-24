param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$rel='forge-ai\src\main\java\forge\ai\ability\CounterAi.java'
$testRel='forge-gui-desktop\src\test\java\forge\ai\Phase2GEmergencyCounterTest.java'
$target=Join-Path $forge $rel
$testTarget=Join-Path $forge $testRel
$candidate=Join-Path $PSScriptRoot 'CounterAi.java'
$testSource=Join-Path $PSScriptRoot 'Phase2GEmergencyCounterTest.java'
$state=Join-Path $PSScriptRoot 'backup'
$original=Join-Path $state 'CounterAi.original.java'
$marker=Join-Path $state 'state.json'
if (!(Test-Path $forge) -or !(Test-Path $target)) { throw "Missing Forge source: $target" }
if ($Mode -eq 'TEST') {
    if (!(Test-Path $marker)) { throw 'Run APPLY first' }
    $logDir=Join-Path $PSScriptRoot 'logs'; New-Item -ItemType Directory -Force $logDir | Out-Null
    $log=Join-Path $logDir ('phase2g-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'.log')
    Push-Location $forge
    try {
        $cmd='mvn.cmd -pl forge-gui-desktop -am -Dtest=Phase2GEmergencyCounterTest,Phase2ILethalCounterProbeTest,Phase2DThreatClassifierTest,AiIllegalTargetCastTest -Dsurefire.failIfNoSpecifiedTests=false test > "'+$log+'" 2>&1'
        & cmd.exe /d /s /c $cmd
        $rc=$LASTEXITCODE
    } finally { Pop-Location }
    Select-String -Path $log -Pattern 'Tests run:|BUILD SUCCESS|BUILD FAILURE|ERROR' | Select-Object -Last 18 | ForEach-Object { Write-Host $_.Line }
    Write-Host "Maven exit: $rc; log: $log"
    if ($rc -ne 0) { exit $rc }
    exit 0
}
if ($Mode -eq 'ROLLBACK') {
    if (!(Test-Path $marker) -or !(Test-Path $original)) { throw 'Missing backup state; refusing rollback' }
    $s=Get-Content $marker -Raw | ConvertFrom-Json
    if ((Get-FileHash $target -Algorithm SHA256).Hash -ne $s.patched) { throw 'CounterAi modified since APPLY; refusing overwrite' }
    if ((Get-FileHash $testTarget -Algorithm SHA256).Hash -ne $s.test) { throw 'Test modified since APPLY; refusing deletion' }
    Copy-Item $original $target -Force
    Remove-Item $testTarget -Force
    Remove-Item $marker -Force
    Write-Host 'ROLLBACK complete: original CounterAi restored, package test removed.'
    exit 0
}
if (!(Test-Path $candidate) -or !(Test-Path $testSource)) { throw 'Missing package source files' }
if (Test-Path $marker) { throw 'Package already applied; use TEST or ROLLBACK' }
if (Test-Path $testTarget) { throw 'Test already exists; refusing overwrite' }
$actual=Get-Content $target -Raw
$expected='        if (tgtCMC == 1 && !MyRandom.percentTrue(ctrChanceCMC1)) {'
$expected2='        if (tgtSA != null && tgtCMC < AiProfileUtil.getIntProperty(ai, AiProps.MIN_SPELL_CMC_TO_COUNTER)) {'
if (!$actual.Contains($expected) -or !$actual.Contains($expected2) -or $actual.Contains('emergencyCounterRequired')) { throw 'Unexpected CounterAi baseline; refusing patch. Upload current CounterAi.java for review.' }
# Confirm patch changes ONLY the intended source segments and inserts one helper.
$rebuilt=$actual.Replace($expected, '        final boolean emergency = tgtSA != null && emergencyCounterRequired(ai, tgtSA);' + "`n" + '        if (!emergency && tgtCMC == 1 && !MyRandom.percentTrue(ctrChanceCMC1)) {')
$rebuilt=$rebuilt.Replace('        } else if (tgtCMC == 2 && !MyRandom.percentTrue(ctrChanceCMC2)) {','        } else if (!emergency && tgtCMC == 2 && !MyRandom.percentTrue(ctrChanceCMC2)) {')
$rebuilt=$rebuilt.Replace('        } else if (tgtCMC == 3 && !MyRandom.percentTrue(ctrChanceCMC3)) {','        } else if (!emergency && tgtCMC == 3 && !MyRandom.percentTrue(ctrChanceCMC3)) {')
$rebuilt=$rebuilt.Replace($expected2,'        if (tgtSA != null && !emergency && tgtCMC < AiProfileUtil.getIntProperty(ai, AiProps.MIN_SPELL_CMC_TO_COUNTER)) {')
$helper='    /** Emergency override applies only to threats already valued as immediately lethal to this AI. */' + "`n" + '    private static boolean emergencyCounterRequired(final Player ai, final SpellAbility spell) {' + "`n" + '        return worth(ai, spell) >= 10;' + "`n" + '    }' + "`n`n"
$rebuilt=$rebuilt.Replace('    private static int worth(final Player ai, final SpellAbility spell) {',$helper+'    private static int worth(final Player ai, final SpellAbility spell) {')
# Newline normalization only; compare full candidate to reject any unplanned source delta.
$normalize={ param($x) ($x -replace "`r`n", "`n").TrimEnd("`n") }
if ((& $normalize $rebuilt) -cne (& $normalize (Get-Content $candidate -Raw))) { throw 'Local source differs from reviewed candidate; refusing patch' }
Write-Host "Forge: $forge"
Write-Host 'Scope: CounterAi.java + one test only. Installed D:\Proliferate is never touched.'
if ($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN passed: exact source baseline matches reviewed patch.'; exit 0 }
New-Item -ItemType Directory -Force $state | Out-Null
Copy-Item $target $original -Force
try {
    Copy-Item $candidate $target -Force
    Copy-Item $testSource $testTarget -Force
    @{patched=(Get-FileHash $target -Algorithm SHA256).Hash;test=(Get-FileHash $testTarget -Algorithm SHA256).Hash} | ConvertTo-Json | Set-Content $marker -Encoding ASCII
} catch {
    Copy-Item $original $target -Force
    if (Test-Path $testTarget) { Remove-Item $testTarget -Force }
    throw
}
Write-Host 'APPLY complete. Run RUN.bat TEST. ROLLBACK restores original source.'
