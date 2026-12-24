param([ValidateSet('DRY-RUN','TEST')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$forge='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge'
if (!(Test-Path (Join-Path $forge 'pom.xml'))) { throw "Forge checkout missing: $forge" }
$src=Join-Path $forge 'forge-ai\src\main\java\forge\ai\ability\CounterAi.java'
if (!(Test-Path $src)) { throw "CounterAi.java missing: $src" }
$testRoot=Join-Path $forge 'forge-gui-desktop\src\test\java'
$tests=@('Phase2DThreatClassifierTest','AiIllegalTargetCastTest')
$extra=Get-ChildItem $testRoot -Recurse -Filter '*Counter*Test.java' -ErrorAction SilentlyContinue | Select-Object -ExpandProperty BaseName -Unique
$tests+=@($extra | Where-Object { $_ -notin $tests })
Write-Host "Forge: $forge"
Write-Host "Tests: $($tests -join ', ')"
Write-Host 'No Java source or installed-game files will be changed.'
if ($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN passed'; exit 0 }
$stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$out=Join-Path $PSScriptRoot "logs\$stamp"
New-Item -ItemType Directory -Path $out -Force | Out-Null
$summary=@('Phase 2H baseline: test execution, not defensive-choice validation',"Forge: $forge")
$failed=$false
Push-Location $forge
try {
 foreach($test in $tests) {
  $log=Join-Path $out "$test.log"
  Write-Host "Running $test ..."
  # cmd.exe handles native stderr without PowerShell 5.1 turning warning output into a terminating error.
  $cmd='mvn.cmd -pl forge-gui-desktop -am "-Dtest='+$test+'" "-Dsurefire.failIfNoSpecifiedTests=false" test > "'+$log+'" 2>&1'
  & cmd.exe /d /s /c $cmd
  $code=$LASTEXITCODE
  $result=Select-String -Path $log -Pattern 'Tests run:|BUILD SUCCESS|BUILD FAILURE|Couldn.t add to stack' | Select-Object -Last 12 | ForEach-Object { $_.Line }
  $summary += "TEST $test EXIT=$code LOG=$log"
  $summary += $result
  if ($code -ne 0) { $failed=$true }
  Write-Host "Exit: $code"
 }
} finally { Pop-Location }
$summary | Set-Content -Path (Join-Path $out 'SUMMARY.txt') -Encoding UTF8
$summary | ForEach-Object { Write-Host $_ }
Write-Host "Logs: $out"
if ($failed) { exit 1 }
