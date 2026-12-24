# Spellweaver Phase 2C — experimental deathtouch/trample regression tests

**SOURCE-ONLY TEST PATCH — NOT VERIFIED.** No game installation files are modified. The source tests need to be run on the user's Windows Forge workspace with the already-applied Phase 2C previews. No build/test success is claimed.

Run from cmd or PowerShell (in PowerShell prefix `./` or `.\`):

```
PHASE2C-TESTS.bat DRY-RUN
PHASE2C-TESTS.bat APPLY
PHASE2C-TESTS.bat VERIFY
PHASE2C-TESTS.bat TEST
PHASE2C-TESTS.bat ROLLBACK
```

Optionally supply workspace as second quoted argument. APPLY backs up the exact original `BasicBlockTests.java` once and refuses to overwrite backup. ROLLBACK restores only if our marker remains. TEST invokes Maven test and returns a nonzero exit on failure. The 2 new tests cover one and two blockers for a deathtouch/trample attacker and expected 1 damage per blocker, remainder to defending player. These are initial cases, not a complete Phase 2C validation suite. Potential Forge API differences will be revealed by the test build.

## Changes
- Added two test cases to `forge.ai.blocking.BasicBlockTests`.
- No production Java changes; no XML changes; no installed game changes.
