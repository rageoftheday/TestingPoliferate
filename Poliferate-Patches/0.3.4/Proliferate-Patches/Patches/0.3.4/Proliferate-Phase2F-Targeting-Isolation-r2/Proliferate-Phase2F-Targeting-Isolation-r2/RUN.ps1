param([ValidateSet('DRY-RUN','TEST')][string]$Mode='DRY-RUN')
$ErrorActionPreference = 'Stop'
$forge = 'D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$testPath = Join-Path $forge 'forge-gui-desktop\src\test\java\forge\ai'
$tests = @('Phase2DThreatClassifierTest','AiIllegalTargetCastTest')
if (!(Test-Path $forge)) { throw "Missing Forge checkout: $forge" }
foreach ($test in $tests) {
    if (!(Test-Path (Join-Path $testPath ($test + '.java')))) {
        throw "Missing required test: $test"
    }
}
Write-Host 'Source files: unchanged. Installed game: unchanged.'
Write-Host "Forge checkout: $forge"
Write-Host ('Tests: ' + ($tests -join ', '))
if ($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN successful; TEST runs each suite separately.'; exit 0 }
$logdir = Join-Path $PSScriptRoot ('logs\' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Path $logdir -Force | Out-Null
$summary = @()
Push-Location $forge
try {
    foreach ($test in $tests) {
        $log = Join-Path $logdir ($test + '.log')
        Write-Host "Running $test ..."
        # PowerShell 5.1 converts native stderr into error records. With
        # ErrorActionPreference=Stop, harmless Maven warnings abort the runner.
        # Keep Maven's real process exit code as the success/failure signal.
        $previousErrorAction = $ErrorActionPreference
        try {
            $ErrorActionPreference = 'Continue'
            & mvn -pl forge-gui-desktop -am ("-Dtest=" + $test) '-Dsurefire.failIfNoSpecifiedTests=false' test 2>&1 |
                ForEach-Object { $_.ToString() } |
                Out-File -LiteralPath $log -Encoding UTF8
            $exitCode = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = $previousErrorAction
        }
        $lines = @(Get-Content -LiteralPath $log)
        $warnings = @($lines | Where-Object { $_ -match 'Lightning Bolt.*Couldn.t add to stack|failed to target' })
        $result = @($lines | Where-Object { $_ -match 'Tests run:|BUILD SUCCESS|BUILD FAILURE' } | Select-Object -Last 9)
        $summary += "TEST: $test | EXIT: $exitCode | TARGET_WARNINGS: $($warnings.Count) | LOG: $log"
        $summary += $result
        Write-Host "Exit: $exitCode; targeting warning lines: $($warnings.Count)"
    }
} finally { Pop-Location }
$report = Join-Path $logdir 'SUMMARY.txt'
$summary | Set-Content -LiteralPath $report -Encoding UTF8
Get-Content -LiteralPath $report
Write-Host "Send SUMMARY.txt and any log with targeting warnings. Directory: $logdir"
if (@($summary | Where-Object { $_ -match 'EXIT: [1-9]' }).Count -gt 0) { exit 1 }
exit 0
