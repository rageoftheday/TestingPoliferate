# Proliferate AI 0.3.4 — Phase 2G board-wipe discrimination

**Status: untested candidate regression tests**. This package only changes the development test file; it does not change production AI code or D:\Proliferate.

Adds two assertions: (1) Final Judgment should not classify Sol Ring as threatened; (2) Wrath of God should not classify Sol Ring as threatened. This guards against over-broad defensive reactions when only creatures are affected. The prior 14 threat tests remain intact, yielding 16 tests in this isolated class.

Run from extracted folder: `INSTALL.bat DRY-RUN`, `INSTALL.bat APPLY`, `INSTALL.bat TEST`. On failure use `INSTALL.bat ROLLBACK`. The original test file is copied to the package backup directory before changes. Never claim these tests pass until the Windows Maven result is reviewed.

Note: Existing Phase2E Final Judgment diagnostics may be replaced in the test file by this clean test version. No changes are made to `ComputerUtil.java`.
