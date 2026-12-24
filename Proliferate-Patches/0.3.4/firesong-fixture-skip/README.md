# Firesong private-fixture regression patch — Proliferate 0.3.4

**Status:** Original full-file Windows BAT patch was applied by the user; subsequent full regression reported **9 SKIP, 1 FAIL** (`lethalDoubtCost`). The portable diff and installer in this directory were assembled from that tested change; **this GitHub-distributed installer itself has not yet been re-tested on Windows**.

## Files
- `LiveTests.patch`: minimal unified diff for `bridge/test/mtgar/bridge/LiveTests.java`.
- `INSTALL-FIRESONG-TEST-SKIP.bat`: DRY-RUN / APPLY / ROLLBACK with a preserved original-file backup.

## Windows PowerShell
Extract or download **both files into the same directory**. Then:

```powershell
.\INSTALL-FIRESONG-TEST-SKIP.bat DRY-RUN "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
.\INSTALL-FIRESONG-TEST-SKIP.bat APPLY "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
cd "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
java bridge\Launcher.java test
```

To undo, run the BAT with `ROLLBACK` and the same source directory. The installer refuses to overwrite an existing backup and refuses rollback if source changed after patching. If already applied, APPLY reports ALREADY APPLIED.

## Scope / changes
- Nine tests that require unbundled `my-decks/firesong-v6b.txt` report SKIP only when the file is absent.
- Existing assertions are retained and run if fixture is restored.
- Summary distinguishes skipped from failed tests.
- No gameplay engine, installed game binaries, or player decks are modified.

## Known limitation
- The original user's regression still had one unrelated `lethalDoubtCost` timing failure.
- The portable BAT needs independent Windows validation; don't treat it as a compiled game release.
- The package is source-only; `D:\Proliferate` is not changed.

See [central tracker](../../../PATCHES-AND-FIXES.md).
