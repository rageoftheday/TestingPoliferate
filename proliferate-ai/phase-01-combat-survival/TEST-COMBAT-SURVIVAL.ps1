param(
    [ValidateSet('DRY-RUN','APPLY')][string]$Mode = 'DRY-RUN',
    [string]$SourceZip
)
$ErrorActionPreference = 'Stop'
$workspace = 'D:\Poliferate-Patches\0.3.4'
$expected = '4fffb63b8426603af8712c82f6829dd0135b28af2fc367bc3d5ad7688b98b22d'
$patch = Join-Path $PSScriptRoot 'combat-survival.patch'
$testPath = 'bridge/test/mtgar/bridge/AiChoiceTests.java'
$enginePath = 'engine/patches/forge-ai/src/main/java/forge/ai/AiBlockController.java'
function Invoke-Logged {
    param([string]$Exe,[string[]]$Argv,[string]$Log)
    Write-Host ('>> ' + $Exe + ' ' + ($Argv -join ' '))
    $oldPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & $Exe @Argv 2>&1 | ForEach-Object { $_.ToString() } | Tee-Object -FilePath $Log | Out-Host
        return $LASTEXITCODE
    } finally { $ErrorActionPreference = $oldPreference }
}
function Require-Zero {
    param([int]$Code,[string]$Step)
    if ($Code -ne 0) { throw "$Step failed (exit $Code)." }
}
try {
    if (!$SourceZip) { throw 'Provide the original Proliferate-main(6).zip as the second argument.' }
    $SourceZip = (Resolve-Path -LiteralPath $SourceZip).Path
    if ((Get-FileHash -LiteralPath $SourceZip -Algorithm SHA256).Hash -ne $expected) {
        throw 'Source ZIP does not match the audited 0.3.4 snapshot. Nothing changed.'
    }
    if (!(Test-Path -LiteralPath $patch -PathType Leaf)) { throw 'Patch missing.' }
    Write-Host 'Verified original source archive. No installed files will be modified.'
    if ($Mode -eq 'DRY-RUN') {
        Write-Host 'APPLY extracts this ZIP into a fresh build-run, builds baseline with new test only, then applies engine change, builds and retests. Internet and free disk space required.'
        exit 0
    }
    foreach ($tool in @('git','java','javac')) { Get-Command $tool -ErrorAction Stop | Out-Null }
    if (!(Test-Path -LiteralPath $workspace -PathType Container)) { throw "Missing workspace $workspace" }
    for ($dir = Get-Item -LiteralPath $workspace; $null -ne $dir; $dir = $dir.Parent) {
        if ($dir.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Reparse point is not allowed: $($dir.FullName)" }
    }
    $run = Join-Path $workspace ('ai-survival-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8))
    New-Item -ItemType Directory -Path $run | Out-Null
    Write-Host "Isolated run: $run"
    $logs = Join-Path $run 'logs'
    $profile = Join-Path $run 'profile'
    $appdata = Join-Path $profile 'AppData'
    $localdata = Join-Path $profile 'LocalAppData'
    foreach ($folder in @($logs,$profile,$appdata,$localdata)) { New-Item -ItemType Directory -Path $folder | Out-Null }
    $env:JAVA_TOOL_OPTIONS = '-Duser.home="' + $profile + '"'
    $env:MAVEN_OPTS = '-Dmaven.repo.local="' + (Join-Path $run 'maven-repo') + '"'
    $env:APPDATA = $appdata
    $env:LOCALAPPDATA = $localdata
    Remove-Item Env:PROLIFERATE_BUILD_DIR, Env:LIVETESTS_LIST -ErrorAction SilentlyContinue
    Expand-Archive -LiteralPath $SourceZip -DestinationPath $run
    $root = Join-Path $run 'Proliferate-main'
    if ((Get-Content -LiteralPath (Join-Path $root 'engine\FORGE_COMMIT') -Raw).Trim() -ne '50b6a8fa93451e515a292cabe90690a4a1dbe299') { throw 'Unexpected Forge pin.' }
    Push-Location -LiteralPath $root
    try {
        Require-Zero (Invoke-Logged git @('apply','--check',$patch) (Join-Path $logs 'patch-check.log')) 'Patch applicability'
        Require-Zero (Invoke-Logged git @('apply',"--include=$testPath",$patch) (Join-Path $logs 'baseline-patch.log')) 'Regression fixture'
        Require-Zero (Invoke-Logged java @('bridge/Launcher.java','setup') (Join-Path $logs 'baseline-setup.log')) 'Baseline build'
        $tests = @('bridge/Launcher.java','test','aiSurvivalChumps','aiBlockTogether','aiBlockTrade40','aiStyleDanger')
        $baseline = Invoke-Logged java $tests (Join-Path $logs 'baseline-tests.log')
        Copy-Item -LiteralPath 'bridge\out\test-live-forge.log' -Destination (Join-Path $logs 'baseline-forge.log') -ErrorAction SilentlyContinue
        Write-Host "Baseline tests exited $baseline (retained for comparison)."
        Require-Zero (Invoke-Logged git @('apply',"--include=$enginePath",$patch) (Join-Path $logs 'candidate-patch.log')) 'Engine patch'
        Require-Zero (Invoke-Logged java @('bridge/Launcher.java','setup') (Join-Path $logs 'candidate-setup.log')) 'Candidate build'
        $candidate = Invoke-Logged java $tests (Join-Path $logs 'candidate-tests.log')
        Copy-Item -LiteralPath 'bridge\out\test-live-forge.log' -Destination (Join-Path $logs 'candidate-forge.log') -ErrorAction SilentlyContinue
        Require-Zero $candidate 'Candidate targeted regression tests'
        foreach ($test in $tests[2..5]) {
            if (!(Select-String -LiteralPath (Join-Path $logs 'candidate-tests.log') -Pattern ("^PASS " + $test + " ") -Quiet)) { throw "Missing PASS for $test" }
        }
        Write-Host "Candidate targeted tests passed. Baseline exit: $baseline. Review both logs in $logs. No installer or full-suite verification."
    } finally { Pop-Location }
    exit 0
} catch {
    Write-Host "STOP: $($_.Exception.Message)" -ForegroundColor Red
    if ($run) { Write-Host "Run retained: $run" }
    exit 1
}
