# Proliferate AI 0.3.4 — Phase 2E ChangeZoneAll fix (candidate)

**Status: UNTESTED on Windows.** The diagnostic confirms Final Judgment is `ChangeZoneAll`, `Origin=Battlefield`, `Destination=Exile`, and lacks `Defined`/`ValidCards`. The existing early return prevents the already-present exile branch from running.

This patch adds a narrow `ChangeType` selection path for non-targeting battlefield `ChangeZoneAll` abilities, preserving Forge validity filtering and the existing exile/protection decisions. It does not alter the installed `D:\Proliferate` game.

Run `INSTALL.bat DRY-RUN`, `INSTALL.bat APPLY`, `INSTALL.bat TEST`; if failures occur run `INSTALL.bat ROLLBACK`.

**Prerequisite:** previous Phase2DE Batch1 production source is present and the 19-test diagnostic has been installed. If the original production source has changed, installer refuses overwrite.

Expected: Final Judgment tests turn green; still investigate Lightning Bolt targeting warning. Do not publish as a validated source fix until actual tests pass.

## r2 installer correction
The original ZIP's `INSTALL.ps1` contained a malformed here-string. This revision corrects it. DRY-RUN and APPLY previously failed at parse time, so no source changes were made by those attempts. This revision additionally checks that the only proposed change matches the bundled candidate source exactly. **Not yet tested under Windows PowerShell 5.1 or Maven; run DRY-RUN first.**
