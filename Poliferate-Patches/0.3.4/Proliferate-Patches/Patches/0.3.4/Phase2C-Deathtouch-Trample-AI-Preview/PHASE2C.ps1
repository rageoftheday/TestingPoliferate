param([ValidateSet('DRY-RUN','APPLY','ROLLBACK')][string]$Mode='DRY-RUN',[Parameter(Mandatory=$true)][string]$Target,[Parameter(Mandatory=$true)][string]$Backup)
$ErrorActionPreference='Stop'
$old='dmgToBlocker = Math.min(blocker.getLethalDamage(), dmgCanDeal);'
$new='dmgToBlocker = Math.min(combatant.hasKeyword(Keyword.DEATHTOUCH) && blocker.isCreature() ? 1 : blocker.getLethalDamage(), dmgCanDeal);'
try {
 if ($Mode -eq 'ROLLBACK') {
   if (!(Test-Path -LiteralPath $Backup)) { throw 'No backup found. Refusing rollback.' }
   Copy-Item -LiteralPath $Backup -Destination $Target -Force
   Write-Host 'ROLLBACK OK: restored original source.'; exit 0
 }
 $content=[IO.File]::ReadAllText($Target)
 $count=([regex]::Matches($content,[regex]::Escape($old))).Count
 if ($content.Contains($new)) { Write-Host 'ALREADY APPLIED: no change.'; exit 0 }
 if ($count -ne 1) { throw "Expected exactly one matching code statement; found $count. No changes made." }
 if ($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN OK: exact source statement found; no files changed.'; exit 0 }
 if (Test-Path -LiteralPath $Backup) { throw 'Backup already exists. Refusing to overwrite prior rollback state.' }
 New-Item -ItemType Directory -Path (Split-Path -Parent $Backup) -Force | Out-Null
 Copy-Item -LiteralPath $Target -Destination $Backup
 $updated=$content.Replace($old,$new)
 # Preserve original UTF-8 without adding a BOM.
 [IO.File]::WriteAllText($Target,$updated,(New-Object System.Text.UTF8Encoding($false)))
 Write-Host "APPLY OK: patched $Target"
 Write-Host "Backup: $Backup"
} catch { Write-Error $_; exit 2 }
