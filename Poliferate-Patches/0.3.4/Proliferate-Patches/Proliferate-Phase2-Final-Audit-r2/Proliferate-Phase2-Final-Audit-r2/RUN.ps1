param([ValidateSet('DRY-RUN','AUDIT','TEST')][string]$Mode='DRY-RUN')
$ErrorActionPreference = 'Stop'
$root = 'D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5'
$forge = Join-Path $root 'Proliferate-main\engine\forge'
$outRoot = Join-Path $PSScriptRoot 'reports'
if (!(Test-Path -LiteralPath $root -PathType Container)) { throw "Workspace missing: $root" }
if (!(Test-Path -LiteralPath (Join-Path $forge 'pom.xml'))) { throw "Forge pom.xml missing: $forge" }
Write-Host "Mode: $Mode"
Write-Host "Workspace: $root"
Write-Host 'Read-only: no source edits, no changes to D:\Proliferate, no GitHub pushes.'
if ($Mode -eq 'DRY-RUN') {
  foreach ($tool in @('git.exe','mvn.cmd','java.exe')) {
    $found = Get-Command $tool -ErrorAction SilentlyContinue
    Write-Host ($tool + ': ' + $(if ($found) {$found.Source} else {'NOT FOUND'}))
  }
  Write-Host 'DRY-RUN successful; run AUDIT, then TEST.'
  exit 0
}
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $outRoot $stamp
New-Item -ItemType Directory -Path $out -Force | Out-Null
$exclude = '\\(target|build|\.gradle|\.idea|\.mvn\\wrapper|node_modules|\.git|logs|backups|backup|__pycache__)\\'
$files = @(Get-ChildItem -LiteralPath $root -File -Recurse -Force -ErrorAction Stop | Where-Object { $_.FullName.Substring($root.Length) -notmatch $exclude })
$manifest = Join-Path $out 'ALL-FILES-SHA256.csv'
$files | ForEach-Object {
  $rel = $_.FullName.Substring($root.Length).TrimStart('\')
  [pscustomobject]@{ Path=$rel; Bytes=$_.Length; SHA256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash }
} | Export-Csv -LiteralPath $manifest -NoTypeInformation -Encoding UTF8
$git = Get-Command git.exe -ErrorAction SilentlyContinue
$repos = @()
if ($git) {
  $dirs = @($root) + @(Get-ChildItem -LiteralPath $root -Directory -Recurse -Force -ErrorAction SilentlyContinue | Where-Object { $_.FullName.Substring($root.Length) -notmatch $exclude } | Select-Object -ExpandProperty FullName)
  foreach ($d in $dirs) {
    if (Test-Path -LiteralPath (Join-Path $d '.git')) { $repos += $d }
  }
}
$repoLines = @()
foreach ($repo in ($repos | Select-Object -Unique)) {
  $prefix = $repo.Substring($root.Length).TrimStart('\')
  $repoLines += "REPOSITORY: $prefix"
  # Git may emit line-ending warnings to stderr; PowerShell 5.1 can turn
  # native stderr into terminating NativeCommandError with Stop preference.
  # Capture both streams via cmd.exe into a temporary file and retain exit codes.
  foreach ($spec in @(
    @{ Label='HEAD'; Args='rev-parse HEAD' },
    @{ Label='STATUS (tracked/untracked)'; Args='-c core.safecrlf=false status --porcelain=v1 --untracked-files=all' },
    @{ Label='CHANGED TRACKED PATHS'; Args='-c core.safecrlf=false diff --name-status HEAD --' }
  )) {
    $repoLines += $spec.Label + ':'
    $gitCapture = Join-Path $out ('git-' + [guid]::NewGuid().ToString('N') + '.txt')
    $gitCmd = '"' + $git.Source + '" -C "' + $repo + '" ' + $spec.Args + ' > "' + $gitCapture + '" 2>&1'
    & cmd.exe /d /s /c $gitCmd
    $gitExit = $LASTEXITCODE
    if (Test-Path -LiteralPath $gitCapture) {
      $repoLines += @(Get-Content -LiteralPath $gitCapture)
      Remove-Item -LiteralPath $gitCapture -Force
    }
    if ($gitExit -ne 0) { $repoLines += 'GIT COMMAND FAILED, exit=' + $gitExit; Write-Warning ('Git audit command failed: ' + $spec.Args + ' exit ' + $gitExit) }
  }
  $repoLines += ''
}
if ($repos.Count -eq 0) { $repoLines = @('NO GIT METADATA FOUND: SHA256 inventory alone cannot identify modified files. Provide original baseline or matching Git checkout before final release.') }
$repoLines | Set-Content -LiteralPath (Join-Path $out 'GIT-CHANGES.txt') -Encoding UTF8
$notes = @(
  "Workspace: $root",
  "Files inventoried (excluding generated directories): $($files.Count)",
  "Git repositories detected: $($repos.Count)",
  'ALL-FILES-SHA256.csv inventories files, not just changes.',
  'GIT-CHANGES.txt identifies changes only where original Git metadata exists.',
  'If there is no baseline, DO NOT claim the modified-file inventory is complete.',
  'Do not upload third-party Forge source wholesale without checking upstream provenance, licensing and repository structure.',
  'No GitHub upload was performed.'
)
$notes | Set-Content -LiteralPath (Join-Path $out 'SUMMARY.txt') -Encoding UTF8
Write-Host "AUDIT reports: $out"
if ($Mode -eq 'AUDIT') { exit 0 }
$testNames = @('Phase2DThreatClassifierTest','AiIllegalTargetCastTest','Phase2ILethalCounterProbeTest','Phase2GEmergencyCounterTest','FlatMonteCarloCounterWallTest','CountersProliferateAiTest','CountersPutAiTest')
$testNames = @($testNames | Where-Object { @(Get-ChildItem -LiteralPath $forge -Filter ($_.ToString()+'.java') -File -Recurse -ErrorAction SilentlyContinue).Count -gt 0 })
if ($testNames.Count -eq 0) { throw 'No expected regression tests found. Audit generated; refusing to claim test success.' }
$log = Join-Path $out 'MAVEN-TEST.log'
$argLine = '-pl forge-gui-desktop -am -Dtest=' + ($testNames -join ',') + ' -Dsurefire.failIfNoSpecifiedTests=false test'
Push-Location $forge
try {
  $cmd = 'mvn.cmd ' + $argLine + ' > "' + $log + '" 2>&1'
  & cmd.exe /d /s /c $cmd
  $rc = $LASTEXITCODE
} finally { Pop-Location }
"Maven exit: $rc" | Add-Content -LiteralPath (Join-Path $out 'SUMMARY.txt')
"Test classes: $($testNames -join ', ')" | Add-Content -LiteralPath (Join-Path $out 'SUMMARY.txt')
Select-String -LiteralPath $log -Pattern 'Tests run:|BUILD SUCCESS|BUILD FAILURE|ERROR' | Select-Object -Last 20 | ForEach-Object { Write-Host $_.Line }
Write-Host "Maven exit: $rc; log: $log"
if ($rc -ne 0) { exit $rc }
