# Experimental Phase 2 — survival-oriented trample chump blocker choice

**NOT YET BUILT OR TESTED ON WINDOWS. Do not treat as a verified fix.**

## Problem
When the AI is already in its emergency chump-block path, it chooses the least-valued blocker even for a trampling attacker. A tiny blocker may absorb insufficient damage while a larger legal blocker could save the player.

## Change
For a trampling attacker, prefer the legal blocker with the largest projected `ComputerUtilCombat.shieldDamage`, using creature value only as a tie-breaker. Non-trample selection is unchanged. This is a narrow first experiment, not a complete survival-first solver.

## Windows testing
Run `INSTALL-PHASE2-TRAMPLE.bat DRY-RUN "<source root>"` first, then `APPLY` only in your **development source folder**. Build with `java bridge\Launcher.java setup`, then test with `java bridge\Launcher.java test`. To revert, use `ROLLBACK`. Installer preserves a backup.

## Limitations
No new deterministic combat fixture has been run. Trample damage may have complexities (first strike, deathtouch, damage assignment, etc.). The AI still needs full survival-first scoring and tests. Do not push as a working patch until validated. Keep `D:\Proliferate` untouched.
