param([Parameter(Mandatory=$true)][string]$SourceRoot)
$ErrorActionPreference = 'Stop'
$source = Join-Path $SourceRoot 'engine\patches\forge-ai\src\main\java\forge\ai\AiBlockController.java'
if (!(Test-Path -LiteralPath $source)) { throw "Missing source: $source" }
$text = [IO.File]::ReadAllText($source)
$required = @('if (attacker.hasKeyword(Keyword.TRAMPLE)) {', 'ComputerUtilCombat.shieldDamage(initialAttacker, c)', '.thenComparingInt(ComputerUtilCard::evaluateCreature)', 'blocker = chumpBlockers.get(0);')
foreach ($fragment in $required) { if (!$text.Contains($fragment)) { throw "Missing patch fragment: $fragment" } }
$pattern = '(?s)if \(attacker\.hasKeyword\(Keyword\.TRAMPLE\)\) \{\s*chumpBlockers\.sort\(Comparator\s*\.comparingInt\(\(Card c\) -> ComputerUtilCombat\.shieldDamage\(initialAttacker, c\)\)\.reversed\(\)\s*\.thenComparingInt\(ComputerUtilCard::evaluateCreature\)\);\s*blocker = chumpBlockers\.get\(0\);'
if ($text -notmatch $pattern) { throw 'Trample selection algorithm does not match the reviewed patch.' }
Write-Host 'PASS: Patched trample selection found in development source.'
Write-Host 'PASS: Primary sort is descending shieldDamage; tie-break is ascending creature value.'
Write-Host 'NOTE: Source inspection only. This does NOT verify in-game blocking, legality, or lethal detection.'
Write-Host 'NEXT: Run the existing combat-damage tests and a real AI-vs-AI trample fixture.'
