# Proliferate 0.3.4 Phase 2D — Experimental threat classifier correction

This patch changes exactly one condition in `forge-ai/src/main/java/forge/ai/ComputerUtil.java` so `Pump` and `PumpAll` enter the negative-toughness curse branch only when `topStack.isCurse()` is true.

**NOT A VERIFIED GAMEPLAY PATCH.** No Forge build or behavioral regression tests have been run here. This does not solve Toxic Deluge, all wipes, or defensive timing by itself.

Run in Windows Command Prompt or PowerShell from the extracted package directory:

```
.\PHASE2D-CLASSIFIER.bat DRY-RUN
.\PHASE2D-CLASSIFIER.bat APPLY
.\PHASE2D-CLASSIFIER.bat TEST
.\PHASE2D-CLASSIFIER.bat ROLLBACK
```

Pass the workspace root as second argument if different, e.g. `PHASE2D-CLASSIFIER.bat DRY-RUN "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"`.

DRY-RUN validates the exact old condition. APPLY backs up the original to `.proliferate-backups\phase2d-classifier\ComputerUtil.java` and replaces only that condition. TEST checks the replacement and attempts `mvn -pl forge-ai -am -DskipTests compile` from the Forge Maven root. ROLLBACK restores the original backup only if the patched predicate still matches. Installer refuses ambiguous source paths, existing backups, and unexpected content. It does not touch `D:\Proliferate`.

## Changes
- `ComputerUtil.java`: parentheses around `Pump || PumpAll` so both require `isCurse()`.
- No other AI behavior deliberately changed.

## Remaining tests
Friendly pump should not be classified as -toughness threat; negative toughness Pump/PumpAll still should; counterspell, blink, indestructible and exile responses need separate integration tests.
