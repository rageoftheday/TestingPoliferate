# Phase 2C — Multi-blocker deathtouch/trample preview (source only)

## Scope

Fixes the **multi-blocker fallback** in `ComputerUtilCombat.distributeAIDamage`: when an attacker has **both trample and deathtouch**, an ordinary creature blocker needs only 1 assigned damage to count as lethal for trample assignment. The existing fallback could instead allocate the blocker’s full toughness when `getEnoughDamageToKill` exceeds available damage. This patch changes that fallback only, and only for a trampling attacker assigning damage to creature blockers. The earlier single-blocker preview is required and remains intact.

This is **not** a general AI strategy overhaul. The normal lethal calculation, damage ordering, banding branch, and human damage-assignment UI are unchanged. Damage-prevention and other complex cases require dedicated tests and review.

## Run in PowerShell 5.1

```powershell
.\PHASE2C-MULTI.bat DRY-RUN
.\PHASE2C-MULTI.bat APPLY
.\PHASE2C-MULTI.bat TEST
```

Optional second argument is the source root. Example: `.\PHASE2C-MULTI.bat DRY-RUN "D:\other\Proliferate-main"`.

Rollback **this patch only** with `.\PHASE2C-MULTI.bat ROLLBACK`. Backup: `phase2c-multiblocker-backup/ComputerUtilCombat.java`. Do not run rollback if you have subsequently edited the same source file; the script refuses rollback unless the patch marker still exists, but it cannot detect every intervening edit.

`TEST` checks the source guards and runs the existing `BasicBlockTests` Maven suite. **It does not assert Phase 2C allocation behavior.** Please upload the TEST log; do not install into `D:\Proliferate` or treat as production verified.

## Change list

- Multi-blocker fallback: apply deathtouch lethal minimum of 1 for trample assignment to creature blockers.
- Guard source exact match, prerequisite, backup and rollback.
- No GUI or installed game changes.
