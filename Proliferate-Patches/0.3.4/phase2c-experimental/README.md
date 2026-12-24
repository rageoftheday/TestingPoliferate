# Phase 2C — deathtouch + trample experimental regression package

**Status: UNVERIFIED; do not promote to a working patch.**

The source-only package `Spellweaver-Phase2C-Regression-Tests.zip` was generated in the ChatGPT workspace on 2026-12-24. It has **not** been run against the user's Windows source. The ZIP is not included in this GitHub commit; this document records the outstanding artifact rather than claiming it was pushed.

## Package contents
- `PHASE2C-TESTS.bat` — Windows launcher
- `PHASE2C-TESTS.ps1` — DRY-RUN, APPLY, VERIFY, TEST, ROLLBACK, backup checks
- `PHASE2C-TESTS.txt` — two source test methods to insert into `forge.ai.blocking.BasicBlockTests`
- `README.md` — instructions

## Test scenarios
1. 6/6 deathtouch + trample vs one 6/4 blocker: assign one damage to blocker, five to defending player.
2. 6/6 deathtouch + trample vs two blockers (2/2 and 6/4): assign one damage to each, four to defending player.

Both test cases call `ComputerUtilCombat.distributeAIDamage`; their source and Forge API compatibility are **not yet verified**. The earlier two Phase 2C AI preview patches were user-reported as Maven build successful with existing 6/6 BasicBlockTests, **not** with these new tests.

## Next steps
- [ ] Commit the exact ZIP contents or source scripts once accessible to GitHub upload; do not represent this README as the ZIP.
- [ ] Run DRY-RUN, APPLY, VERIFY and TEST on the 0.3.4 Windows development source.
- [ ] Fix compile or behavior failures and add first/double strike, indestructible, shields, prevention, and multi-blocker tests.
- [ ] Promote only after test logs establish behavior.
