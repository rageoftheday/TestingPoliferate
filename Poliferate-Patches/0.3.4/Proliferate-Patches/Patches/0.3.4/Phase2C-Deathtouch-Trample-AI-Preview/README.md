# Phase 2C — deathtouch + trample AI allocation preview

**Status: candidate patch, NOT validated on Windows or gameplay-tested.** Do not upload to working-patches GitHub or install into the game until testing succeeds.

## Verified source observation
In `ComputerUtilCombat.distributeAIDamage`, the single-blocker trample path calls `getEnoughDamageToKill`. For an indestructible creature or one with a shield counter this can return more than available damage; its fallback uses the blocker’s ordinary lethal damage (`blocker.getLethalDamage()`) even when the attacker has deathtouch. Example: 8/8 deathtouch+trample against indestructible 7/7: the AI can allocate 7/1 instead of 1/7. This is legal but often strategically weak. The candidate changes the fallback to assign 1 to a creature when the attacker has deathtouch, leaving the rest for the defender. This preserves other behavior and does not affect human UI.

This is a narrow optimization, not the full Phase 2C strategic AI, not an assertion that every matchup should always send 7 to face. Damage-prevention and other replacement effects still need game-level validation.

## Windows PowerShell 5.1
Extract ZIP, then in the folder run:

```
.\PHASE2C.bat DRY-RUN
.\PHASE2C.bat APPLY
.\PHASE2C.bat TEST
```

If TEST fails, use `.\PHASE2C.bat ROLLBACK`. The backup is under `phase2c-preview-backup` inside your development source, and the script refuses to overwrite it. Optional source root: `.\PHASE2C.bat DRY-RUN "D:\path\to\Proliferate-main"`.

## Scope
- `DRY-RUN`: read-only exact-match check.
- `APPLY`: backup and update one source line only.
- `TEST`: existing BasicBlockTests Maven suite; does not add new game-level Phase 2C regression tests.
- `ROLLBACK`: restore source from backup.
- No installed game changes; no release status until user shares results.

## Next tests needed
- 8/8 deathtouch+trample blocked by 7/7, with indestructible and shield variants.
- Normal 7/7 blocker and 1/7 vs 7/1 vs 8/0 legal UI assignment.
- Multiple blockers, damage prevention, double strike, and lethal-to-player cases.
