# Proliferate AI 0.3.4 — Phase 2 final source audit and regression runner

This is a **read-only checkpoint tool**, not a claim that Phase 2 is complete.

Run in Windows PowerShell 5.1:

```powershell
.\RUN.bat DRY-RUN
.\RUN.bat AUDIT
.\RUN.bat TEST
```

Reports appear under `reports\<timestamp>\`:
- `ALL-FILES-SHA256.csv`: recursive file inventory with SHA-256 hashes (generated/build/cache folders excluded).
- `GIT-CHANGES.txt`: Git HEAD, modified tracked files, and untracked files for Git repositories found inside the workspace.
- `SUMMARY.txt`: inventory counts, warnings and test status.
- `MAVEN-TEST.log`: focused Maven test output (TEST mode only).

**Important:** If the extracted source lacks `.git` metadata, the inventory cannot distinguish upstream files from changes. Compare with the exact original source checkout before publishing an integration release. A complete build and actual defensive gameplay testing are still required. Do not claim a stable Phase 2 release until source, docs, and integration verification are finished.

No source edits, GitHub pushes, rollback needs, or changes to `D:\Proliferate` occur. Compatible with PowerShell 5.1. Use only on trusted development workspaces.

## r2 correction
Git output is captured through cmd.exe to avoid Windows PowerShell 5.1 treating Git LF/CRLF warnings as terminating errors. Git exit codes and warnings are preserved in GIT-CHANGES.txt. No source files are edited.
