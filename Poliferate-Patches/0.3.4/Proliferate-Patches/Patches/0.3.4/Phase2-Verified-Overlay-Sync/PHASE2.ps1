param(
  [ValidateSet('DRY-RUN','APPLY','ROLLBACK','TEST')][string]$Mode = 'DRY-RUN',
  [string]$Root = 'D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main'
)
$ErrorActionPreference = 'Stop'
$rel = 'src\main\java\forge\ai\AiBlockController.java'
$main = Join-Path $Root ('engine\forge\forge-ai\' + $rel)
$overlay = Join-Path $Root ('engine\patches\forge-ai\' + $rel)
$test = Join-Path $Root 'engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java'
$backupDir = Join-Path $Root 'phase2-sync-backup'
$backup = Join-Path $backupDir 'AiBlockController.java'
$original = 'final Card blocker = ComputerUtilCard.getWorstCreatureAI(chumpBlockers);'
$modified = 'chumpBlockers.sort(Comparator'
function ReadText([string]$p) { if (!(Test-Path -LiteralPath $p)) { throw "Missing: $p" }; return [System.IO.File]::ReadAllText($p) }
function ValidateTests {
  $t = ReadText $test
  foreach ($name in @('lethalTramplePrefersEnoughToughnessToSurvive','lethalMultipleAttackersMustAssignBothBlockers')) {
    if (!$t.Contains($name)) { throw "Required Phase 2 test missing: $name" }
  }
}
try {
  if ($Mode -eq 'ROLLBACK') {
    if (!(Test-Path -LiteralPath $backup)) { throw "No recorded backup: $backup" }
    $now = ReadText $main
    if (!$now.Contains($modified)) { throw 'Refusing rollback: main source no longer contains expected Phase 2 change. Restore manually after review.' }
    Copy-Item -LiteralPath $backup -Destination $main -Force
    Write-Host 'ROLLBACK OK: main Forge source restored from backup.' -ForegroundColor Green
    exit 0
  }
  ValidateTests
  $m = ReadText $main
  $o = ReadText $overlay
  if (!$o.Contains($modified)) { throw 'Overlay is missing Phase 2 trample sorting; no changes made.' }
  if ($Mode -eq 'TEST') {
    if (!$m.Contains($modified)) { throw 'Main Forge source does not contain Phase 2 trample sorting. Run DRY-RUN and APPLY first.' }
    Push-Location (Join-Path $Root 'engine\forge')
    try {
      & mvn -pl forge-gui-desktop -am test '-Dtest=BasicBlockTests' '-Dsurefire.failIfNoSpecifiedTests=false'
      if ($LASTEXITCODE -ne 0) { throw "Maven tests failed with exit code $LASTEXITCODE" }
    } finally { Pop-Location }
    Write-Host 'TEST OK: Maven BasicBlockTests completed successfully.' -ForegroundColor Green
    exit 0
  }
  if ($m.Contains($modified)) {
    Write-Host 'Main Forge source already contains Phase 2 trample sorting. No changes required.' -ForegroundColor Green
    exit 0
  }
  if (!$m.Contains($original)) { throw 'Expected original blocker-selection line not found; no changes made.' }
  if (([regex]::Matches($m,[regex]::Escape($original))).Count -ne 1) { throw 'Original blocker-selection line is not unique; no changes made.' }
  $start = $o.IndexOf('            // When a trampler threatens lethal damage,')
  $end = $o.IndexOf('            // check if it', $start)
  if ($start -lt 0 -or $end -lt 0 -or $end -le $start) { throw 'Overlay modification boundaries not recognized; no changes made.' }
  $block = $o.Substring($start,$end-$start).TrimEnd("`r","`n")
  if (!$block.Contains($modified) -or !$block.Contains('final Card blocker;')) { throw 'Overlay modification does not match expected pattern; no changes made.' }
  $replacement = $m.Replace('            ' + $original, $block)
  if ($replacement -eq $m) { throw 'Original line indentation did not match; no changes made.' }
  if ($Mode -eq 'DRY-RUN') {
    Write-Host 'DRY-RUN OK: both tests present; overlay modification found; main source can be updated.' -ForegroundColor Green
    Write-Host "Source: $main"
    Write-Host "Backup on APPLY: $backup"
    exit 0
  }
  if (Test-Path -LiteralPath $backup) { throw "Backup already exists: $backup. Refusing overwrite; resolve prior run before applying." }
  New-Item -ItemType Directory -Path $backupDir -Force | Out-Null
  Copy-Item -LiteralPath $main -Destination $backup -ErrorAction Stop
  $utf8 = New-Object System.Text.UTF8Encoding($false)
  [System.IO.File]::WriteAllText($main,$replacement,$utf8)
  Write-Host 'APPLY OK: main Forge AI source synchronized with existing Phase 2 overlay.' -ForegroundColor Green
  Write-Host "Backup: $backup"
  Write-Host 'Next: PHASE2.bat TEST'
  exit 0
} catch {
  Write-Host "ERROR: $($_.Exception.Message)" -ForegroundColor Red
  exit 1
}
