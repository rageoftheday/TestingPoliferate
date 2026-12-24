## Phase 2E candidate
- ComputerUtil.predictThreatenedObjects: include battlefield ChangeZoneAll ChangeType matching for non-targeting effects.
- No changes to game rules, test files, or installed game.
- Safe backup, rollback, exact-source baseline check.

## Installer correction (r2)
- Fixed PowerShell 5.1 here-string syntax error that prevented all installer modes from parsing.
- Added exact candidate-source comparison and a guard against running TEST before APPLY.
- Retained backup, hash-checked rollback, and DRY-RUN.
