# Phase 2 Compact Source Exporter r2

PowerShell 5.1 compatible. `RUN.bat DRY-RUN` now performs only a quick Git HEAD and tracked-file status check. It **does not scan untracked files or calculate hashes**. `RUN.bat EXPORT` does the full selection, hashing, and ZIP creation with progress messages.

Run from the extracted folder:

```bat
RUN.bat DRY-RUN
RUN.bat EXPORT
```

No source files or installed game files are modified. Outputs are in `output/`. Upload `Phase2-Changed-Source.zip`, `SUMMARY.txt`, and `EXCLUDED-REVIEW.csv`.

**Scope:** The nested `Proliferate-main/engine/forge` Git repository only. Changes elsewhere in the `ai-survival-*` workspace require a separate review. Exclusions are not automatically safe to discard. This is a source collection step, **not a release or proof of complete integration**.
