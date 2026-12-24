# Phase 2 compact source exporter

Designed for Windows PowerShell 5.1. Extract anywhere outside the Forge checkout and run:

```powershell
.\RUN.bat DRY-RUN
.\RUN.bat EXPORT
```

Output: `output/Phase2-Changed-Source.zip`, `output/INCLUDED-FILES.csv`, `output/EXCLUDED-REVIEW.csv`, and `output/SUMMARY.txt`.

The script reads `git diff HEAD` for modified tracked files and `git ls-files --others --exclude-standard` for new files. It keeps tracked source/config changes and source/documentation extensions from untracked files, excluding build outputs, `forge-run` resources, caches, and files over 25 MB. Review `EXCLUDED-REVIEW.csv` before treating the archive as complete. Files outside the nested Forge repository may need separate collection. No changes to the source, installed game, or GitHub.

**Important:** This is a review package, not a final release. No automatic deletion or cleanup of the 1.48 GB workspace occurs.
