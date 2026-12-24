$ErrorActionPreference='Stop'
$root='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main'
if (!(Test-Path $root)) { throw "Source missing: $root" }
$dest=Join-Path $PSScriptRoot 'Phase2C-Controllers.zip'
$patterns=@('*.java')
$files=Get-ChildItem (Join-Path $root 'engine\forge') -Filter '*.java' -Recurse -File | Where-Object {
 $_.Name -match 'PlayerControllerHuman|PlayerControllerAi|PlayerController.*|Input.*Damage|AssignCombatDamage|CombatDamage|CMatchUI|MatchController' -or
 ($_.FullName -match 'forge-ai' -and $_.Name -match 'ComputerUtilCombat|AiBlockController')
}
$stage=Join-Path $env:TEMP ('Phase2C-controllers-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $stage | Out-Null
try {
 foreach($f in $files) {
  $relative=$f.FullName.Substring($root.Length).TrimStart('\')
  $target=Join-Path $stage $relative
  New-Item -ItemType Directory -Path (Split-Path $target) -Force | Out-Null
  Copy-Item -LiteralPath $f.FullName -Destination $target
 }
 if ($files.Count -eq 0) {throw 'No matching files found'}
 if (Test-Path $dest) {Remove-Item $dest -Force}
 Compress-Archive -Path (Join-Path $stage '*') -DestinationPath $dest -CompressionLevel Optimal
 Write-Host "Created: $dest ($($files.Count) Java files)" -ForegroundColor Green
 Write-Host 'Read-only source collection; installed game unchanged.'
} finally {Remove-Item $stage -Recurse -Force -ErrorAction SilentlyContinue}
