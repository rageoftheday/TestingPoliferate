# Phase 2D + 2E combined batch 1 — threat / board wipe regression

This is a **source-only experimental regression package**, not a gameplay fix. It extends the previously passing 12-test suite with two Wrath of God scenarios: an ordinary creature should be threatened, an indestructible Darksteel Myr should not. It also asserts spells are present on the stack, addressing the previous `Lightning Bolt ... failed to target` console warning. The expected focused total is **14 tests** (9 Phase 2D+2E and 5 illegal-target tests).

## Commands (Windows PowerShell)

```powershell
.\INSTALL-TEST.bat DRY-RUN
.\INSTALL-TEST.bat APPLY
.\INSTALL-TEST.bat TEST
# If necessary:
.\INSTALL-TEST.bat ROLLBACK
```

Installer targets the known 0.3.4 Forge source workspace; it does not touch `D:\Proliferate`. Backup is stored under the package's `backup` directory. Run `ROLLBACK` before applying another package that replaces this same test file.

**Not yet compiled/tested on Windows.** Failure of a new test is diagnostic and must not be marked as an AI gameplay regression without checking the fixture and stack behavior. If the suite fails, provide the full Surefire output and stack trace. Next work after this baseline: production fixes for 2D/2E and then combined 2F/2G response-selection and multiplayer behavior.

## Changes
- Preserve seven existing Phase 2D cases.
- Assert stack growth and retained targets for every targeted test spell.
- Add Wrath of God / ordinary Grizzly Bears test.
- Add Wrath of God / indestructible Darksteel Myr test.
- Preserve 5 existing illegal-target tests in focused Maven invocation.


## Hotfix 1
Fixed Java compilation error: getTargetEntities() returns Iterable<GameEntity>, which does not have contains(). The test now checks target membership by iterating. No AI production code changes. Expected 14 tests (9 classifier + 5 targeting). Windows compilation and execution pending.
