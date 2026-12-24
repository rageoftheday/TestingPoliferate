# Phase 2 Outer Source Auditor

Scans **only outside** `Proliferate-main\engine\forge`, which was already exported. It does not delete, move, or edit the source or installed `D:\Proliferate`.

## Run in Windows PowerShell 5.1

```powershell
.\RUN.bat DRY-RUN
.\RUN.bat EXPORT
```

If `Proliferate-main` has its own Git repository, EXPORT collects changed tracked files and new untracked source/config files. If **no outer Git baseline exists**, EXPORT collects *candidate* source/config files and clearly marks them as **not confirmed modifications**. That distinction is essential: a source file merely existing does not prove we changed it.

Results appear under `output`: `Phase2-Outer-Source-Review.zip`, `OUTER-SUMMARY.txt`, `OUTER-INCLUDED.csv`, `OUTER-EXCLUDED-REVIEW.csv`, `OUTER-DELETED-PATHS.txt`. Upload the ZIP and reports for reconciliation against the Forge snapshot and original upstream. The script skips generated/build/cache directories and limits individual included files to 25 MB. Review exclusions before publishing.

DRY-RUN intentionally does not recursively scan files; EXPORT does. Runtime behavior on your Windows machine has not yet been tested.
