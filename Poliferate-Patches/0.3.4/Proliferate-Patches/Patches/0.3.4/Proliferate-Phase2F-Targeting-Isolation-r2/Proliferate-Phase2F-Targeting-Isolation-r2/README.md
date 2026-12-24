# Proliferate AI 0.3.4 — Phase 2F targeting warning isolation

**Read-only diagnostic**: No source changes, no game installation changes, no backups needed because nothing is modified. Compatible with Windows PowerShell 5.1.

From the extracted folder:

```powershell
.\RUN.bat DRY-RUN
.\RUN.bat TEST
```

`TEST` runs `Phase2DThreatClassifierTest` and `AiIllegalTargetCastTest` **separately** using Maven. Each run produces its own log and a combined `SUMMARY.txt` in a timestamped `logs` directory. Upload the summary and the log containing the Lightning Bolt warning.

The prior combined test command executed both suites together, so the warning's origin was not established. It may be an expected rejection in the illegal-target regression test; do not change Forge production targeting logic based on the warning alone.

This diagnostic targets `D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge` and never touches `D:\Proliferate`.

## r2 Windows PowerShell 5.1 fix
Maven stderr warnings no longer terminate the diagnostic runner. Each test still has a separate log, Maven exit status is preserved, and source files are never modified.
