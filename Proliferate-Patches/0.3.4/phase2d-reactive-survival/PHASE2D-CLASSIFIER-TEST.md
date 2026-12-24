# Phase 2D — classifier precedence correction (experimental)

**Source:** user-supplied `ai.zip`, `ai/ComputerUtil.java`, method `predictThreatenedObjects`.

Change one predicate only:

```diff
- else if ((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll && topStack.isCurse())
+ else if (((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll) && topStack.isCurse())
```

The original operator precedence lets `ApiType.Pump` through regardless of `isCurse()`. This change requires a curse for either Pump or PumpAll. It is deliberately **not** a complete protection/blink/wipe fix.

## Test status

- Source-level validation: one occurrence in supplied source; replacement prepared locally.
- Forge Maven compile and gameplay tests: **not run** (full source tree and build dependencies are on the user's machine).
- Promotion: **blocked** until a build and regression tests pass.

## Regression requirements

1. A friendly positive-toughness Pump is not treated as a negative-toughness threat.
2. A hostile negative-toughness Pump still triggers threat prediction.
3. Hostile PumpAll negative-toughness still triggers threat prediction.
4. Toxic Deluge does not become 'solvable' with indestructible alone.
5. Blink and counterspell behavior remains unchanged outside the corrected classification.

Patch ZIP must include a BAT launcher with DRY-RUN/APPLY/TEST/ROLLBACK and original-file backup; installer should refuse unexpected source content rather than overwrite it.
