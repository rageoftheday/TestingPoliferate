param([ValidateSet('DRY-RUN','APPLY','VERIFY','ROLLBACK')][string]$Mode='DRY-RUN',[Parameter(Mandatory=$true)][string]$Target,[Parameter(Mandatory=$true)][string]$Backup)
$ErrorActionPreference='Stop'
$old='int dmg = Math.min(b.getLethalDamage(), dmgCanDeal);'
$new='int dmg = Math.min(hasTrample && isAttacking && combatant.hasKeyword(Keyword.DEATHTOUCH) && b.isCreature() ? 1 : b.getLethalDamage(), dmgCanDeal);'
$single='dmgToBlocker = Math.min(combatant.hasKeyword(Keyword.DEATHTOUCH) && blocker.isCreature() ? 1 : blocker.getLethalDamage(), dmgCanDeal);'
try {
 if (!(Test-Path -LiteralPath $Target)) { throw "Source not found: $Target" }
 if ($Mode -eq 'ROLLBACK') {
   if (!(Test-Path -LiteralPath $Backup)) { throw 'No multi-blocker backup found; refusing rollback.' }
   $current=[IO.File]::ReadAllText($Target)
   if (!$current.Contains($new)) { throw 'Source no longer contains this patch. Refusing to overwrite other edits.' }
   Copy-Item -LiteralPath $Backup -Destination $Target -Force
   Write-Host 'ROLLBACK OK: multi-blocker source restored to pre-patch version.'; exit 0
 }
 $content=[IO.File]::ReadAllText($Target)
 if (!$content.Contains($single)) { throw 'Phase 2C single-blocker preview missing. Apply/test that patch first.' }
 if ($Mode -eq 'VERIFY') {
   if (!$content.Contains($new)) { throw 'Multi-blocker patch not applied.' }
   Write-Host 'VERIFY OK: both single- and multi-blocker source guards present.'; exit 0
 }
 if ($content.Contains($new)) { Write-Host 'ALREADY APPLIED: no change.'; exit 0 }
 $count=([regex]::Matches($content,[regex]::Escape($old))).Count
 if ($count -ne 1) { throw "Expected one exact multi-blocker statement; found $count. No change made." }
 if ($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN OK: Phase 2C single-blocker prerequisite and multi-blocker source match; no changes.'; exit 0 }
 if (Test-Path -LiteralPath $Backup) { throw 'Backup already exists; refusing overwrite.' }
 New-Item -ItemType Directory -Path (Split-Path -Parent $Backup) -Force | Out-Null
 Copy-Item -LiteralPath $Target -Destination $Backup
 [IO.File]::WriteAllText($Target,$content.Replace($old,$new),(New-Object System.Text.UTF8Encoding($false)))
 Write-Host "APPLY OK: $Target"; Write-Host "Backup: $Backup"
} catch { Write-Error $_; exit 2 }
