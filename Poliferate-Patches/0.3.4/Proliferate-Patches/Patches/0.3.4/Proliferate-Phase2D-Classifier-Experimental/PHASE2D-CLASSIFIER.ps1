param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN',[string]$Workspace='D:\Poliferate-Patches\0.3.4')
$ErrorActionPreference='Stop'
$old='(threatApi == ApiType.Pump || threatApi == ApiType.PumpAll && topStack.isCurse())'
$new='((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll) && topStack.isCurse())'
$relative='engine\forge\forge-ai\src\main\java\forge\ai\ComputerUtil.java'
$source=Join-Path $Workspace $relative
if (-not (Test-Path -LiteralPath $source)) {
  $matches=@(Get-ChildItem -LiteralPath $Workspace -Filter ComputerUtil.java -File -Recurse -ErrorAction SilentlyContinue | Where-Object { $_.FullName -match '[\\/]forge-ai[\\/]src[\\/]main[\\/]java[\\/]forge[\\/]ai[\\/]ComputerUtil\.java$' })
  if ($matches.Count -ne 1) { throw "Expected one forge-ai ComputerUtil.java under workspace, found $($matches.Count). Pass -Workspace pointing to the source root or parent." }
  $source=$matches[0].FullName
}
$backupRoot=Join-Path $Workspace '.proliferate-backups\phase2d-classifier'
$backup=Join-Path $backupRoot 'ComputerUtil.java'
$text=[IO.File]::ReadAllText($source)
$oldCount=([regex]::Matches($text,[regex]::Escape($old))).Count
$newCount=([regex]::Matches($text,[regex]::Escape($new))).Count
Write-Host "Mode=$Mode`nSource=$source`nOld occurrences=$oldCount New occurrences=$newCount"
switch($Mode) {
 'DRY-RUN' { if ($oldCount -ne 1 -or $newCount -ne 0) {throw 'Source differs from expected original or already patched.'}; Write-Host 'PASS: exact single replacement available. No changes made.' }
 'APPLY' {
   if ($oldCount -ne 1 -or $newCount -ne 0) {throw 'Refusing to overwrite unexpected or already-patched source.'}
   if (Test-Path -LiteralPath $backup) {throw "Backup already exists: $backup. Refusing to overwrite."}
   New-Item -ItemType Directory -Force -Path $backupRoot | Out-Null
   Copy-Item -LiteralPath $source -Destination $backup -ErrorAction Stop
   $updated=$text.Replace($old,$new)
   $encoding=New-Object System.Text.UTF8Encoding($false)
   [IO.File]::WriteAllText($source,$updated,$encoding)
   Write-Host "APPLIED. Original backup: $backup"
 }
 'ROLLBACK' {
   if (-not (Test-Path -LiteralPath $backup)) {throw "No backup found at $backup"}
   if ($newCount -ne 1 -or $oldCount -ne 0) {throw 'Refusing rollback: target is not the expected patched version.'}
   $saved=[IO.File]::ReadAllText($backup)
   if (([regex]::Matches($saved,[regex]::Escape($old))).Count -ne 1) {throw 'Backup validation failed.'}
   Copy-Item -LiteralPath $backup -Destination $source -Force
   Write-Host 'ROLLED BACK from verified backup.'
 }
 'TEST' {
   if ($newCount -ne 1 -or $oldCount -ne 0) {throw 'Source-level check failed: APPLY first.'}
   Write-Host 'PASS: source predicate check.'
   $forgeAiRoot=Split-Path (Split-Path (Split-Path (Split-Path (Split-Path $source -Parent) -Parent) -Parent) -Parent) -Parent
   $forgeRoot=Split-Path $forgeAiRoot -Parent
   $pom=Join-Path $forgeRoot 'pom.xml'
   if (-not (Test-Path $pom)) {throw 'Cannot locate Forge pom.xml. Source check passed, Maven NOT RUN.'}
   Push-Location (Split-Path $pom -Parent)
   try { & mvn -pl forge-ai -am -DskipTests compile; if ($LASTEXITCODE -ne 0) {throw "Maven compile failed with exit $LASTEXITCODE"} } finally {Pop-Location}
   Write-Host 'PASS: Maven compile. Behavioral regression tests still required.'
 }
}
