# Proliferate 0.3.4 — Consolidated source patch (Firesong + Kiki logging)

**Source:** extracted directly from the user's uploaded 2026-12-24 working-source ZIP. This is a **source-only** patch, not a compiled game or complete backup.

## Included
1. `LiveTests.java`: skip nine optional Firesong tests when `my-decks/firesong-v6b.txt` is absent, preserving tests when the fixture exists. Report SKIP count separately.
2. `GameAction.java` (forge-game overlay): print `Correcting zone for ...` only when the controller-change zone correction actually needs to move the card. Prior user testing showed Kiki-Jiki-related log spam drop from 574 to 0. **Not a gameplay AI fix.**

## Usage (PowerShell 5.1)

Extract the ZIP. From the extracted directory:

```powershell
.\INSTALL-CONSOLIDATED-034.bat DRY-RUN "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
.\INSTALL-CONSOLIDATED-034.bat APPLY "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
```

To revert **after this installer applied the patch**, use `ROLLBACK` and the same source directory. The BAT creates backups before applying; refuses partial/mismatched source; and preserves backups. **Do not apply this on top of the already-patched source**: it will report `ALREADY APPLIED`, not create new backups. Never run on `D:\Proliferate`.

## Validation and known issues
- `git apply --check`, actual apply, reverse-check, reverse apply, and byte-for-byte restoration were verified against original files included in the uploaded backup in an isolated Linux staging directory.
- The original two changes were previously run by the user on Windows. Last reported full suite: **9 SKIP, 1 FAIL (`lethalDoubtCost`)**.
- **This newly consolidated Windows BAT has not yet been executed on Windows.** No claim of a clean full regression or compiled installer.
- Only two targeted source files are included. Other uncommitted source changes in the 468 MB working backup are **not** covered by this patch.

## Phase change list
- Phase 1: Firesong optional private-fixture skip and summary reporting.
- Phase 2: Kiki-Jiki zone-correction log guard.

## Rollback caveat
Rollback is supported only for an APPLY performed by this package, with its backup directory intact. Existing independently applied patches should be rolled back using their own original backups, not this BAT.
