# Proliferate 0.3.4 — Kiki-Jiki correction-log diagnostic patch

This **source-only** patch moves the `Correcting zone for` diagnostic from the entry of `GameAction.controllerChangeZoneCorrection` to after the guards confirming that an actual cross-controller zone correction is needed. No gameplay decisions, card movement, or trigger handling are modified.

## Use

From PowerShell 5.1, in the extracted package folder:

```powershell
& ".\INSTALL-KIKI-LOG-FIX.bat" DRY-RUN "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
& ".\INSTALL-KIKI-LOG-FIX.bat" APPLY "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
```

The installer checks for the exact original source pattern, backs up the original file, and does not touch the installed game at `D:\Proliferate`. Use `ROLLBACK` with the same source-root path to restore the backup. A successful APPLY is **not** a compiled or regression-tested fix: rebuild and rerun the relevant Kiki tests separately.

## Regression notes

- Existing full regression: 896 PASS, 9 FAIL (missing `my-decks/firesong-v6b.txt` fixture).
- 574 `Correcting zone for Kiki-Jiki` messages do **not** prove 574 actual corrections because the original print precedes guard clauses.
- Kiki scenarios include `boards-kiki.state` and `combo-kiki.state`; `boardsKiki` defaults to 300 copies.
- This patch does not fix or skip the missing deck tests.
