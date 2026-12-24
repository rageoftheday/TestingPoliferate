# Proliferate 0.3.4 — Phase 2A/2B source synchronization

**Source-only, non-production package.** This package does not install playable binaries or modify `D:\Proliferate`.

## Evidence
The user confirmed both `BasicBlockTests` methods exist in main Forge test source. Their main `AiBlockController.java` still uses `getWorstCreatureAI(chumpBlockers)` at the chump-block selection point, while the existing overlay has the Phase 2 trample shield-damage sorting code. Previous user-reported test results: Phase 2A 5/5 and Phase 2B 6/6. The package has not been executed on the user's Windows machine.

## Usage (PowerShell 5.1)
From the extracted folder:

```powershell
.\PHASE2.bat DRY-RUN
.\PHASE2.bat APPLY
.\PHASE2.bat TEST
```

If needed, `\.\PHASE2.bat ROLLBACK` restores the backup from `phase2-sync-backup\AiBlockController.java` under the source root. Supply a different source root as second argument: `\.\PHASE2.bat DRY-RUN "D:\path\to\Proliferate-main"`.

## Safety
- Verifies both test names exist and the overlay contains the expected trample modification.
- Makes a backup of the **main** Forge AI file before APPLY; refuses to overwrite an existing backup.
- Changes only the main Forge AI source, leaving the overlay and test sources unchanged.
- Does not use `git` (works with extracted source ZIPs).
- TEST invokes the existing Maven `BasicBlockTests` suite and reports failure without masking it.
- ROLLBACK requires the known Phase 2 code to remain in main source, preventing accidental overwriting of unrelated future edits.
- Requires separate full build/regression validation before declaring a release.

## Change list
- Phase 2A: preserve previously installed trample survival test.
- Phase 2B: preserve previously installed multi-attacker test.
- Source sync: copy the existing experimental blocker-selection logic from the overlay into main Forge source using a narrow, validated replacement.
- Phase 2C: deathtouch+trample manual damage allocation remains a separate, unimplemented phase.
