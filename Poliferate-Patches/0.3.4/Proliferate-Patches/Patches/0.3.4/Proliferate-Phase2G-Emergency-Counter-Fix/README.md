# Proliferate AI — Consolidated Phase 2G emergency counterspell patch

## What changes

The existing CounterAi.worth() scores lethal damage aimed at the AI as emergency priority (>=10), but low-CMC chance/minimum-CMC filters can reject that spell before the worth threshold matters. This narrowly bypasses those **ordinary conservation filters** when the existing valuation identifies an emergency. Legal targeting, mana affordability, unless-cost, AILogic, and other constraints remain in force. This is **not** a general promise that the AI will cast the counterspell; that requires gameplay tests.

Adds two tests in Phase2GEmergencyCounterTest for lethal vs nonlethal Bolt and Bolt targeting a different player. Existing regression classes are also run when present.

## Usage (Windows PowerShell 5.1)

Extract into D:\Poliferate-Patches\0.3.4, then from the extracted folder:

```
.\RUN.bat DRY-RUN
.\RUN.bat APPLY
.\RUN.bat TEST
.\RUN.bat ROLLBACK
```

Exact baseline validation rejects unknown local CounterAi modifications. APPLY backs up the original; ROLLBACK refuses to overwrite files modified since APPLY. Test logs go into logs/. Never touches installed D:\Proliferate. **Package was statically reviewed but not run with Windows Maven; user must validate.**

## Limitations

- Emergency detection currently uses existing worth >=10 scoring. Does not cover every lethal state (e.g., uncounterable spells, all alternate damage/poison/combo wins).
- Counterspell casting in live games is not asserted by this test; the test verifies the override predicate, not the full decision pathway.
- GitHub source promotion is withheld until Windows regression succeeds.
