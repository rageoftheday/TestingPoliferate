# Proliferate 0.3.4 — Missing private Firesong fixture test handling

Source-only patch. Modifies ONLY `bridge/test/mtgar/bridge/LiveTests.java`.

Nine specific tests that depend on the missing `my-decks/firesong-v6b.txt` now print `SKIP` when that fixture is absent. If it exists, tests run normally. No assertions removed, no production code modified. Test summary reports skip count; skips are NOT passes. The unrelated `lethalDoubtCost` failure remains to be investigated.

## Use
Extract ZIP anywhere. From CMD or PowerShell invoke `INSTALL-FIRESONG-TEST-SKIP.bat DRY-RUN "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"`, then `APPLY` with the same path. `ROLLBACK` restores backup. Installer validates the exact original file hash and refuses changed files. No changes to D:\Proliferate.

Run `java bridge\Launcher.java test` from the source root after APPLY and share the results. This patch has been statically inspected, but has NOT been compiled or regression-tested in the Windows/Forge environment; do not push it as verified.
