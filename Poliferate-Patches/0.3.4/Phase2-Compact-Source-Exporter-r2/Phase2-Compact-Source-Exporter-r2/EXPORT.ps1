param([ValidateSet('DRY-RUN','EXPORT')][string]$Mode='DRY-RUN')
$ErrorActionPreference='Stop'
$workspace='D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5'
$repo=Join-Path $workspace 'Proliferate-main\engine\forge'
if (!(Test-Path -LiteralPath (Join-Path $repo '.git'))) { throw "Forge Git metadata missing: $repo" }
$git=(Get-Command git.exe -ErrorAction Stop).Source
$out=Join-Path $PSScriptRoot 'output'
Write-Host "Mode: $Mode; Forge: $repo"
Write-Host 'Read-only source; installed D:\Proliferate is untouched.'
if ($Mode -eq 'DRY-RUN') {
  $head=(& $git -C $repo rev-parse HEAD 2>$null)
  if ($LASTEXITCODE -ne 0) { throw 'Unable to read Git HEAD' }
  $tracked=@(& $git -C $repo -c core.safecrlf=false diff --name-only HEAD -- 2>$null)
  if ($LASTEXITCODE -ne 0) { throw 'Unable to read tracked changes' }
  Write-Host "Git HEAD: $head"
  Write-Host "Modified tracked files: $($tracked.Count)"
  Write-Host 'DRY-RUN passed. No untracked-file scan or hashing performed. EXPORT will inspect untracked files and create archive.'
  exit 0
}
# Avoid PowerShell 5.1 native stderr warning promotion; use .NET Process with async stderr.
function GitOutput([string]$arguments) {
  $psi=New-Object System.Diagnostics.ProcessStartInfo
  $psi.FileName=$git; $psi.WorkingDirectory=$repo; $psi.Arguments=$arguments
  $psi.UseShellExecute=$false; $psi.RedirectStandardOutput=$true; $psi.RedirectStandardError=$true
  $p=New-Object System.Diagnostics.Process
  $p.StartInfo=$psi
  $null=$p.Start()
  $errTask=$p.StandardError.ReadToEndAsync()
  $raw=$p.StandardOutput.ReadToEnd()
  $p.WaitForExit()
  $err=$errTask.Result
  if ($p.ExitCode -ne 0) { throw "Git exited $($p.ExitCode): $err" }
  if ($err) { Write-Warning $err.Trim() }
  return ,$raw
}
Write-Host 'Step 1/4: Reading tracked changes...'
$tracked=@((GitOutput '-c core.safecrlf=false diff --name-only -z HEAD --').Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries))
Write-Host "Tracked changed paths: $($tracked.Count)"
Write-Host 'Step 2/4: Scanning untracked paths (can take several minutes for large workspaces)...'
$new=@((GitOutput 'ls-files --others --exclude-standard -z --').Split([char]0,[System.StringSplitOptions]::RemoveEmptyEntries))
Write-Host "Untracked paths: $($new.Count)"
$ignored='(^|/)(target|build|out|bin|obj|node_modules|\.gradle|\.idea|\.git|logs?|backups?|cache)(/|$)|^forge-run/|^res/cardsfolder/|^res/editions/'
$allowed='\.(java|kt|groovy|xml|json|yaml|yml|properties|md|txt|bat|cmd|ps1|gradle|toml|csv|sh|py|js|ts|html|css|sql|dck|cod)$|(^|/)(pom\.xml|Dockerfile|Makefile|LICENSE|NOTICE|\.gitignore)$'
$included=New-Object 'System.Collections.Generic.List[object]'
$excluded=New-Object 'System.Collections.Generic.List[object]'
$seen=@{}
Write-Host 'Step 3/4: Selecting source and computing hashes...'
foreach($item in @(@($tracked | ForEach-Object { [pscustomobject]@{Path=$_;Type='Tracked changed'} }) + @($new | ForEach-Object { [pscustomobject]@{Path=$_;Type='Untracked'} }))) {
  $rel=($item.Path -replace '\\','/').TrimStart('/')
  if (!$rel -or $seen.ContainsKey($rel)) { continue }
  $seen[$rel]=$true
  $full=Join-Path $repo ($rel -replace '/','\')
  if (!(Test-Path -LiteralPath $full -PathType Leaf)) { $excluded.Add([pscustomobject]@{Path=$rel;Reason='Deleted or missing';Type=$item.Type}); continue }
  if ($rel -match $ignored) { $excluded.Add([pscustomobject]@{Path=$rel;Reason='Generated/resource directory; review';Type=$item.Type}); continue }
  if ($item.Type -eq 'Untracked' -and $rel -notmatch $allowed) { $excluded.Add([pscustomobject]@{Path=$rel;Reason='Untracked outside allowlist; review';Type=$item.Type}); continue }
  $file=Get-Item -LiteralPath $full
  if ($file.Length -gt 25MB) { $excluded.Add([pscustomobject]@{Path=$rel;Reason='Over 25MB; review';Type=$item.Type}); continue }
  $included.Add([pscustomobject]@{Path=$rel;Type=$item.Type;Bytes=$file.Length;SHA256=(Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash;Full=$full})
}
New-Item -ItemType Directory -Force -Path $out | Out-Null
$included | Select-Object Path,Type,Bytes,SHA256 | Export-Csv -LiteralPath (Join-Path $out 'INCLUDED-FILES.csv') -NoTypeInformation -Encoding UTF8
$excluded | Export-Csv -LiteralPath (Join-Path $out 'EXCLUDED-REVIEW.csv') -NoTypeInformation -Encoding UTF8
Write-Host 'Step 4/4: Creating compact ZIP...'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=Join-Path $out 'Phase2-Changed-Source.zip'
if (Test-Path $zip) { Remove-Item -LiteralPath $zip -Force }
$archive=[System.IO.Compression.ZipFile]::Open($zip,[System.IO.Compression.ZipArchiveMode]::Create)
try { foreach($item in $included) { [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$item.Full,('Proliferate-main/engine/forge/'+$item.Path),[System.IO.Compression.CompressionLevel]::Optimal) } } finally { $archive.Dispose() }
$head=GitOutput 'rev-parse HEAD'
@("Source: $repo","Git HEAD: $($head.Trim())","Tracked changed: $($tracked.Count)","Untracked: $($new.Count)","Included: $($included.Count)","Excluded/review: $($excluded.Count)","ZIP: $zip",'IMPORTANT: This export only covers the nested Forge Git checkout. Review excluded entries and changes outside Forge separately.') | Set-Content -LiteralPath (Join-Path $out 'SUMMARY.txt')
Write-Host "EXPORT complete: $zip"
Write-Host 'Upload ZIP, SUMMARY.txt and EXCLUDED-REVIEW.csv for review.'
