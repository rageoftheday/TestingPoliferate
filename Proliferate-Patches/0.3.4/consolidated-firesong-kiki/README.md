# Proliferate 0.3.4 — Consolidated Firesong + Kiki source patch

This package consolidates **two exact changes extracted from the user's uploaded working-source backup**, not a complete copy of the 468 MB ZIP.

## Changes

1. **Firesong:** Nine tests requiring private `my-decks/firesong-v6b.txt` are skipped when the file is absent, preserving the assertions when present. Reports SKIP separately.
2. **Kiki-Jiki logging:** Move `Correcting zone for...` logging after the early-return guard in the Forge `GameAction.java` overlay. User previously observed 574 → 0 original spam messages after rebuild. This does **not** establish a gameplay AI fix.

## Windows usage

Download all three files into one folder, then run in PowerShell:

```powershell
.\INSTALL-CONSOLIDATED-034.bat DRY-RUN "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
.\INSTALL-CONSOLIDATED-034.bat APPLY "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
```

To undo an installation **made by this consolidated BAT**, run `ROLLBACK` with the same source path. It saves both original files under `consolidated-034-backup` and refuses incompatible/partially patched sources. If both fixes are already applied, it reports **ALREADY APPLIED** without modifying files.

**Do not run on `D:\Proliferate`.** This is source-only; it does not compile or install game binaries.

## Verification

- The combined patch was checked for clean apply, reverse-check, reverse apply and byte-for-byte original-file restoration in an isolated staging directory.
- The underlying fixes were previously exercised on the user's Windows machine. Latest reported full regression: **9 SKIP, 1 FAIL** (`lethalDoubtCost`).
- **The new consolidated Windows BAT has not yet been executed on Windows.** It is not a clean-suite or compiled-release claim.
- Other modifications in the full working backup are not included.

## Phase changelog

- Phase 1 — Firesong optional fixture handling and test reporting.
- Phase 2 — Kiki-Jiki zone-correction logging guard.

[Central tracker](../../../PATCHES-AND-FIXES.md).
