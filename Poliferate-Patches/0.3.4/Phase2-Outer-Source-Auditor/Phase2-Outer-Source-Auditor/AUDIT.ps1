param([ValidateSet('DRY-RUN','EXPORT')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$base='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main'
$forge=Join-Path $base 'engine\forge'
$out=Join-Path $PSScriptRoot 'output'
if (!(Test-Path -LiteralPath $base -PathType Container)) { throw "Project not found: $base" }
if (!(Test-Path -LiteralPath $forge -PathType Container)) { throw "Forge directory not found: $forge" }
Write-Host "Mode: $Mode; Project: $base"
Write-Host 'Only files OUTSIDE engine\forge are considered. Original project is read-only.'
# Detect a usable outer repository. A .git directory/file must exist at the project root;
# don't accidentally treat the nested Forge repo as the baseline.
$hasGit=Test-Path -LiteralPath (Join-Path $base '.git')
$git=$null
if ($hasGit) { $cmd=Get-Command git.exe -ErrorAction SilentlyContinue; if ($cmd) { $git=$cmd.Source } }
function GitOutput([string]$arguments) {
  $psi=New-Object System.Diagnostics.ProcessStartInfo
  $psi.FileName=$git; $psi.WorkingDirectory=$base; $psi.Arguments=$arguments
  $psi.UseShellExecute=$false; $psi.RedirectStandardOutput=$true; $psi.RedirectStandardError=$true
  $p=New-Object System.Diagnostics.Process; $p.StartInfo=$psi; [void]$p.Start()
  $errTask=$p.StandardError.ReadToEndAsync(); $raw=$p.StandardOutput.ReadToEnd(); $p.WaitForExit()
  if ($p.ExitCode -ne 0) { throw "Git failed: $($errTask.Result)" }
  return ,$raw
}
if ($Mode -eq 'DRY-RUN') {
  Write-Host "Outer Git repository detected: $([bool]$git)"
  if ($git) {
    $changed=@((GitOutput '-c core.safecrlf=false diff --name-only -z HEAD -- . :(exclude)engine/forge').Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries))
    Write-Host "Outer tracked changed paths: $($changed.Count)"
  } else {
    Write-Warning 'No outer Git baseline found. EXPORT will collect candidate source/config files, but cannot prove they were modified.'
  }
  Write-Host 'DRY-RUN complete. EXPORT performs the outer-tree inventory and creates a review ZIP.'
  exit 0
}
New-Item -ItemType Directory -Force -Path $out | Out-Null
Write-Host 'Step 1/4: Discovering outer project files...'
$skipDirs=@('target','build','dist','out','bin','obj','node_modules','.gradle','.idea','.git','.mvn-cache','logs','log','backups','backup','cache','__pycache__','.venv','venv','forge-run')
$allowed='\.(java|kt|groovy|xml|json|yaml|yml|properties|md|txt|bat|cmd|ps1|gradle|toml|csv|sh|py|js|jsx|ts|tsx|html|css|sql|dck|cod|ini|cfg|conf|gitignore|gitattributes)$|(^|/)(pom\.xml|Dockerfile|Makefile|LICENSE|NOTICE|gradlew|mvnw)$'
$included=New-Object 'System.Collections.Generic.List[object]'
$excluded=New-Object 'System.Collections.Generic.List[object]'
$changed=@{}; $untracked=@{}; $deleted=New-Object 'System.Collections.Generic.List[string]'
if ($git) {
  Write-Host 'Git baseline available: selecting tracked changes and untracked additions.'
  foreach($p in (GitOutput '-c core.safecrlf=false diff --name-only -z HEAD -- . :(exclude)engine/forge').Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries)) { $changed[$p -replace '\','/']='Tracked changed' }
  foreach($p in (GitOutput 'ls-files --others --exclude-standard -z -- . :(exclude)engine/forge').Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries)) { $untracked[$p -replace '\','/']='Untracked' }
} else { Write-Warning 'No Git baseline: all selected files will be labeled CANDIDATE, not confirmed modifications.' }
# Enumerate only outer tree. No recursion into nested Forge or generated directories.
$pending=New-Object 'System.Collections.Generic.Stack[string]'; $pending.Push($base)
$visited=0
while($pending.Count -gt 0) {
  $dir=$pending.Pop()
  foreach($sub in [System.IO.Directory]::EnumerateDirectories($dir)) {
    if ($sub.TrimEnd('\') -ieq $forge.TrimEnd('\')) { continue }
    $name=[System.IO.Path]::GetFileName($sub)
    if ($skipDirs -contains $name -or ($name -match '^\.git$')) { continue }
    if (([System.IO.File]::GetAttributes($sub) -band [System.IO.FileAttributes]::ReparsePoint) -ne 0) { continue }
    $pending.Push($sub)
  }
  foreach($file in [System.IO.Directory]::EnumerateFiles($dir)) {
    $visited++
    $rel=$file.Substring($base.Length+1).Replace('\','/')
    if ($git -and !$changed.ContainsKey($rel) -and !$untracked.ContainsKey($rel)) { continue }
    $kind='Candidate (no baseline)'
    if ($changed.ContainsKey($rel)) { $kind=$changed[$rel] }
    if ($untracked.ContainsKey($rel)) { $kind=$untracked[$rel] }
    $size=(Get-Item -LiteralPath $file).Length
    if ($rel -notmatch $allowed) { $excluded.Add([pscustomobject]@{Path=$rel;Reason='Outside source/config allowlist';Bytes=$size}); continue }
    if ($size -gt 25MB) { $excluded.Add([pscustomobject]@{Path=$rel;Reason='Over 25 MB; manual review';Bytes=$size}); continue }
    $included.Add([pscustomobject]@{Path=$rel;Type=$kind;Bytes=$size;SHA256=(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash;Full=$file})
  }
}
foreach($p in $changed.Keys) { if (!(Test-Path -LiteralPath (Join-Path $base ($p.Replace('/','\'))) -PathType Leaf)) { $deleted.Add($p) } }
Write-Host "Discovered $visited outer files; selected $($included.Count) source/config files."
Write-Host 'Step 2/4: Writing manifests...'
$included | Select-Object Path,Type,Bytes,SHA256 | Export-Csv -LiteralPath (Join-Path $out 'OUTER-INCLUDED.csv') -NoTypeInformation -Encoding UTF8
$excluded | Export-Csv -LiteralPath (Join-Path $out 'OUTER-EXCLUDED-REVIEW.csv') -NoTypeInformation -Encoding UTF8
$deleted | Set-Content -LiteralPath (Join-Path $out 'OUTER-DELETED-PATHS.txt')
Write-Host 'Step 3/4: Building ZIP...'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=Join-Path $out 'Phase2-Outer-Source-Review.zip'
if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
$archive=[System.IO.Compression.ZipFile]::Open($zip,[System.IO.Compression.ZipArchiveMode]::Create)
try { foreach($item in $included) { [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$item.Full,('Proliferate-main/'+$item.Path),[System.IO.Compression.CompressionLevel]::Optimal) } } finally { $archive.Dispose() }
Write-Host 'Step 4/4: Writing summary...'
@("Source: $base", "Outer Git baseline present: $([bool]$git)", "Outer files visited (excluding Forge and generated directories): $visited", "Included: $($included.Count)", "Excluded for review: $($excluded.Count)", "Deleted tracked paths: $($deleted.Count)", "ZIP: $zip", 'IMPORTANT: Without an outer Git baseline, included files are candidates, NOT verified modifications.', 'IMPORTANT: Skipped generated folders are not exhaustively inventoried. Review app dependencies before final release.', 'IMPORTANT: This tool never modifies the project or installed D:\Proliferate.') | Set-Content -LiteralPath (Join-Path $out 'OUTER-SUMMARY.txt')
Write-Host "EXPORT complete: $zip"
Write-Host 'Upload Phase2-Outer-Source-Review.zip, OUTER-SUMMARY.txt, OUTER-INCLUDED.csv, and OUTER-EXCLUDED-REVIEW.csv.'
