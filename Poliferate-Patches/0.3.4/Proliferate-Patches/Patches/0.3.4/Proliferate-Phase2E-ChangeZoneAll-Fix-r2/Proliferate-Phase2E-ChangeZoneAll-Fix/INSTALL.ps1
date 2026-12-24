param([ValidateSet('DRY-RUN','APPLY','TEST','ROLLBACK')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
$target=Join-Path $forge 'forge-ai\src\main\java\forge\ai\ComputerUtil.java'
$source=Join-Path $PSScriptRoot 'ComputerUtil.java'
$backup=Join-Path $PSScriptRoot 'backup'
$marker=Join-Path $backup 'applied.marker'
$oldSignature=@'
            } else if (topStack.hasParam("ValidCards")) {
                CardCollectionView battleField = aiPlayer.getCardsIn(ZoneType.Battlefield);
                objects = CardLists.getValidCards(battleField, topStack.getParam("ValidCards"), source.getController(), source, topStack);
            } else {
                return threatened;
            }
'@
$newSignature=@'
            } else if (topStack.hasParam("ValidCards")) {
                CardCollectionView battleField = aiPlayer.getCardsIn(ZoneType.Battlefield);
                objects = CardLists.getValidCards(battleField, topStack.getParam("ValidCards"), source.getController(), source, topStack);
            } else if (threatApi == ApiType.ChangeZoneAll
                    && topStack.hasParam("ChangeType")
                    && "Battlefield".equals(topStack.getParam("Origin"))) {
                // Mass exile spells such as Final Judgment specify ChangeType rather
                // than Defined/ValidCards. Only inspect our battlefield permanents;
                // the existing exile branch below checks the actual destination.
                objects = CardLists.getValidCards(aiPlayer.getCardsIn(ZoneType.Battlefield),
                        topStack.getParam("ChangeType"), source.getController(), source, topStack);
            } else {
                return threatened;
            }
'@
function ReadText($path) { return [System.IO.File]::ReadAllText($path) }
function HashText($path) { return (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash }
if($Mode -eq 'TEST') {
 if(!(Test-Path $marker)){throw 'Package not applied; run APPLY first.'}
 if(!(Test-Path $forge)){throw 'Forge checkout missing'}
 Push-Location $forge
 try {
  & mvn -pl forge-gui-desktop -am '-Dtest=Phase2DThreatClassifierTest,AiIllegalTargetCastTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
  if($LASTEXITCODE -ne 0){throw "Maven failed: $LASTEXITCODE"}
 } finally {Pop-Location}
 exit 0
}
if($Mode -eq 'ROLLBACK') {
 if(!(Test-Path $marker)){throw 'No rollback state for this package'}
 $original=Join-Path $backup 'original.java'
 if(!(Test-Path $original)){throw 'Backup missing'}
 $expected=(Get-Content (Join-Path $backup 'applied.sha256') -Raw).Trim()
 if((HashText $target) -ne $expected){throw 'Target changed since APPLY; refusing to overwrite newer edits'}
 Copy-Item $original $target -Force
 Remove-Item $marker -Force
 Write-Host 'Original ComputerUtil.java restored.'
 exit 0
}
if(!(Test-Path $target) -or !(Test-Path $source)){throw 'Missing target or patch source'}
if(Test-Path $marker){throw 'Already applied; use TEST or ROLLBACK.'}
$existing=ReadText $target
$normalized=$existing.Replace("`r`n","`n")
$old=$oldSignature.Replace("`r`n","`n")
$new=$newSignature.Replace("`r`n","`n")
if($normalized.Split([string[]]@($old),[System.StringSplitOptions]::None).Count -ne 2){throw 'Expected unique original source block missing; refusing overwrite'}
if(!$existing.Contains('AbilityUtils.calculateAmount(source, topStack.getParam("NumDef"), topStack) < 0')){throw 'Phase2DE Batch1 source baseline not found; refusing overwrite'}
$patched=$normalized.Replace($old,$new)
$expectedPatched=(ReadText $source).Replace("`r`n","`n")
if($patched -cne $expectedPatched){throw 'Source differs from candidate patch beyond the intended block; refusing overwrite'}
Write-Host "Target: $target"
Write-Host 'Verified exact source baseline and candidate patch.'
if($Mode -eq 'DRY-RUN'){Write-Host 'DRY-RUN only; no changes.';exit 0}
New-Item -ItemType Directory -Path $backup -Force | Out-Null
Copy-Item $target (Join-Path $backup 'original.java') -Force
try {
 $newline=if($existing.Contains("`r`n")){"`r`n"}else{"`n"}
 $output=$patched.Replace("`n",$newline)
 $encoding=New-Object System.Text.UTF8Encoding($false)
 [System.IO.File]::WriteAllText($target,$output,$encoding)
 (HashText $target) | Set-Content (Join-Path $backup 'applied.sha256')
 'applied' | Set-Content $marker
 Write-Host 'Applied candidate fix with backup. Run INSTALL.bat TEST.'
} catch {
 Copy-Item (Join-Path $backup 'original.java') $target -Force
 throw
}
