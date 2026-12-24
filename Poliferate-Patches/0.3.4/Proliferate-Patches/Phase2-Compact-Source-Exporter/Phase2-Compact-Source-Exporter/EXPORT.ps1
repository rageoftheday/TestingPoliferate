param([ValidateSet('DRY-RUN','EXPORT')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$workspace='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5'
$repo=Join-Path $workspace 'Proliferate-main\engine\forge'
if (!(Test-Path (Join-Path $repo '.git'))) { throw "Forge Git metadata missing: $repo" }
$git=(Get-Command git.exe -ErrorAction Stop).Source
$out=Join-Path $PSScriptRoot 'output'
$ignored='(^|/)(target|build|out|bin|obj|node_modules|\.gradle|\.idea|\.git|logs?|backups?|cache|\.mvn/wrapper)(/|$)|^forge-run/res/|^forge-run/decks/|^forge-run/user/|^forge-run/|^res/cardsfolder/|^res/editions/'
$allowed='\.(java|kt|groovy|xml|json|yaml|yml|properties|md|txt|bat|cmd|ps1|gradle|toml|csv|sh|py|js|ts|html|css|sql|dck|cod)$|(^|/)(pom\.xml|Dockerfile|Makefile|LICENSE|NOTICE|\.gitignore)$'
function GitPaths([string[]]$ArgsList) {
  $psi=New-Object System.Diagnostics.ProcessStartInfo
  $psi.FileName=$git; $psi.WorkingDirectory=$repo; $psi.UseShellExecute=$false
  $psi.RedirectStandardOutput=$true; $psi.RedirectStandardError=$true
  foreach($arg in $ArgsList) { [void]$psi.ArgumentList.Add($arg) }
  $p=[System.Diagnostics.Process]::Start($psi)
  $raw=$p.StandardOutput.ReadToEnd(); $err=$p.StandardError.ReadToEnd(); $p.WaitForExit()
  if($p.ExitCode -ne 0) { throw "git failed ($($p.ExitCode)): $err" }
  return @($raw.Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries))
}
# PowerShell 5.1 does not support ProcessStartInfo.ArgumentList. Use fixed, safe git arguments instead.
function GitPaths51([string]$command) {
  $psi=New-Object System.Diagnostics.ProcessStartInfo
  $psi.FileName=$git; $psi.WorkingDirectory=$repo; $psi.Arguments=$command
  $psi.UseShellExecute=$false; $psi.RedirectStandardOutput=$true; $psi.RedirectStandardError=$true
  $p=[System.Diagnostics.Process]::Start($psi)
  $raw=$p.StandardOutput.ReadToEnd(); $err=$p.StandardError.ReadToEnd(); $p.WaitForExit()
  if($p.ExitCode -ne 0) { throw "git failed ($($p.ExitCode)): $err" }
  return @($raw.Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries))
}
$tracked=@(GitPaths51 'diff --name-only -z HEAD --')
$new=@(GitPaths51 'ls-files --others --exclude-standard -z --')
$entries=New-Object 'System.Collections.Generic.List[object]'
$skipped=New-Object 'System.Collections.Generic.List[object]'
$seen=@{}
foreach($entry in @(@($tracked | ForEach-Object { [pscustomobject]@{Path=$_;Type='Modified tracked'} }) + @($new | ForEach-Object { [pscustomobject]@{Path=$_;Type='New untracked'} }))) {
  $rel=($entry.Path -replace '\\','/').TrimStart('/')
  if(!$rel -or $seen.ContainsKey($rel)) { continue }; $seen[$rel]=$true
  $full=Join-Path $repo ($rel -replace '/','\')
  if (!(Test-Path -LiteralPath $full -PathType Leaf)) { $skipped.Add([pscustomobject]@{Path=$rel;Reason='Deleted/missing';Type=$entry.Type}); continue }
  if ($rel -match $ignored) { $skipped.Add([pscustomobject]@{Path=$rel;Reason='Generated/resource directory';Type=$entry.Type}); continue }
  if ($entry.Type -eq 'New untracked' -and $rel -notmatch $allowed) { $skipped.Add([pscustomobject]@{Path=$rel;Reason='New file outside source/doc allowlist';Type=$entry.Type}); continue }
  $file=Get-Item -LiteralPath $full
  if($file.Length -gt 25MB) { $skipped.Add([pscustomobject]@{Path=$rel;Reason='Over 25MB; manual review';Type=$entry.Type}); continue }
  $entries.Add([pscustomobject]@{Path=$rel;Type=$entry.Type;Bytes=$file.Length;SHA256=(Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash;Full=$full})
}
Write-Host "Tracked modified paths: $($tracked.Count); untracked paths: $($new.Count)"
Write-Host "Selected files: $($entries.Count); excluded/review: $($skipped.Count)"
Write-Host "Mode: $Mode; installed D:\Proliferate will not be touched."
if($Mode -eq 'DRY-RUN') { Write-Host 'DRY-RUN complete; run EXPORT to write the compact archive.'; exit 0 }
New-Item -ItemType Directory -Force -Path $out | Out-Null
$entries | Select-Object Path,Type,Bytes,SHA256 | Export-Csv -LiteralPath (Join-Path $out 'INCLUDED-FILES.csv') -NoTypeInformation -Encoding UTF8
$skipped | Export-Csv -LiteralPath (Join-Path $out 'EXCLUDED-REVIEW.csv') -NoTypeInformation -Encoding UTF8
$zip=Join-Path $out 'Phase2-Changed-Source.zip'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
if(Test-Path $zip) { Remove-Item -LiteralPath $zip -Force }
$archive=[System.IO.Compression.ZipFile]::Open($zip,[System.IO.Compression.ZipArchiveMode]::Create)
try {
 foreach($item in $entries) {
   $dest='Proliferate-main/engine/forge/'+$item.Path
   [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$item.Full,$dest,[System.IO.Compression.CompressionLevel]::Optimal)
 }
} finally { $archive.Dispose() }
@("Source: $repo","Git HEAD: $(& $git -C $repo rev-parse HEAD)","Modified tracked: $($tracked.Count)","Untracked: $($new.Count)","Included: $($entries.Count)","Excluded/review: $($skipped.Count)","Archive: $zip",'Do not publish before reviewing EXCLUDED-REVIEW.csv and verifying source baseline.') | Set-Content -LiteralPath (Join-Path $out 'SUMMARY.txt')
Write-Host "EXPORT complete: $zip"
Write-Host "Review excluded paths: $(Join-Path $out 'EXCLUDED-REVIEW.csv')"
